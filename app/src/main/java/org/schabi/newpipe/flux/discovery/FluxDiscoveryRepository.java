package org.schabi.newpipe.flux.discovery;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.database.feed.model.FeedGroupEntity;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.StreamWithState;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.feed.FeedDatabaseManager;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.ExtractorHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public final class FluxDiscoveryRepository {
    public static final String CACHE_FILE_NAME = "flux_discovery_cache_v1.json";
    public static final int MAX_SUBSCRIPTION_CANDIDATES = 40;
    public static final int MAX_SEARCH_QUERIES_PER_REFRESH = 2;
    public static final int MAX_SEARCH_HISTORY_LOOKBACK = 10;
    public static final int MAX_ITEMS_PER_SEARCH_QUERY = 15;
    private static final double COMPLETED_WATCH_RATIO = 0.90;
    private static final long MILLIS_PER_SECOND = 1000L;

    public interface Clock {
        long nowMillis();
    }

    public interface DataSources {
        @NonNull
        Single<List<StreamInfoItem>> loadSubscriptionFeedStreams(int serviceId);

        @NonNull
        Single<Set<String>> loadCompletedStreamKeys(int serviceId);

        @NonNull
        Single<List<String>> loadRecentSearchQueries(int limit);

        @NonNull
        Single<List<StreamInfoItem>> searchStreams(int serviceId, @NonNull String query);
    }

    public static final class DiscoveryResult {
        @NonNull
        private final List<FluxDiscoveryCandidate> candidates;
        private final boolean fromCache;
        private final long fetchedAtMillis;

        public DiscoveryResult(@NonNull final List<FluxDiscoveryCandidate> candidates,
                               final boolean fromCache,
                               final long fetchedAtMillis) {
            this.candidates = Collections.unmodifiableList(new ArrayList<>(candidates));
            this.fromCache = fromCache;
            this.fetchedAtMillis = fetchedAtMillis;
        }

        @NonNull
        public List<FluxDiscoveryCandidate> getCandidates() {
            return candidates;
        }

        public boolean isFromCache() {
            return fromCache;
        }

        public long getFetchedAtMillis() {
            return fetchedAtMillis;
        }
    }

    @NonNull
    private final FluxDiscoveryCacheStore cacheStore;
    @NonNull
    private final DataSources dataSources;
    @NonNull
    private final Clock clock;

    public FluxDiscoveryRepository(@NonNull final FluxDiscoveryCacheStore cacheStore,
                                   @NonNull final DataSources dataSources,
                                   @NonNull final Clock clock) {
        this.cacheStore = cacheStore;
        this.dataSources = dataSources;
        this.clock = clock;
    }

    @NonNull
    public static FluxDiscoveryRepository create(@NonNull final Context context) {
        final Context appContext = context.getApplicationContext();
        final File cacheFile = new File(appContext.getCacheDir(), CACHE_FILE_NAME);
        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(cacheFile);
        final FeedDatabaseManager feedDatabaseManager = new FeedDatabaseManager(appContext);
        final HistoryRecordManager historyRecordManager = new HistoryRecordManager(appContext);
        return new FluxDiscoveryRepository(
                store,
                new AndroidDataSources(feedDatabaseManager, historyRecordManager),
                System::currentTimeMillis);
    }

    @NonNull
    public Single<DiscoveryResult> loadDiscoveryCandidates(final int serviceId,
                                                           final boolean forceRefresh) {
        return Single.defer(() -> {
            final long nowMillis = clock.nowMillis();
            if (!forceRefresh) {
                final FluxDiscoveryCacheStore.CacheSnapshot cached =
                        cacheStore.readValid(serviceId, nowMillis);
                if (cached != null && !cached.getCandidates().isEmpty()) {
                    return Single.just(new DiscoveryResult(
                            cached.getCandidates(), true, cached.getSavedAtMillis()));
                }
            }
            return fetchAndCache(serviceId, nowMillis);
        }).subscribeOn(Schedulers.io());
    }

    public void invalidateCache() {
        cacheStore.clear();
    }

    @NonNull
    private Single<DiscoveryResult> fetchAndCache(final int serviceId, final long nowMillis) {
        final Single<List<StreamInfoItem>> subscriptionSingle =
                dataSources.loadSubscriptionFeedStreams(serviceId)
                        .onErrorReturnItem(Collections.emptyList());

        final Single<Set<String>> completedSingle =
                dataSources.loadCompletedStreamKeys(serviceId)
                        .onErrorReturnItem(Collections.emptySet());

        final Single<List<StreamInfoItem>> searchSingle =
                dataSources.loadRecentSearchQueries(MAX_SEARCH_HISTORY_LOOKBACK)
                        .onErrorReturnItem(Collections.emptyList())
                        .flatMap(queries -> runBudgetedSearches(serviceId, queries));

        return Single.zip(
                subscriptionSingle,
                searchSingle,
                completedSingle,
                (subscriptionItems, searchItems, completedKeys) -> {
                    final List<FluxDiscoveryCandidate> merged = mergeCandidates(
                            serviceId, subscriptionItems, searchItems, completedKeys, nowMillis);
                    if (!merged.isEmpty()) {
                        cacheStore.write(serviceId, nowMillis, merged);
                    }
                    return new DiscoveryResult(merged, false, nowMillis);
                });
    }

    @NonNull
    private Single<List<StreamInfoItem>> runBudgetedSearches(
            final int serviceId,
            @NonNull final List<String> rawQueries) {
        final List<String> budgetedQueries = selectBudgetedQueries(rawQueries);
        if (budgetedQueries.isEmpty()) {
            return Single.just(Collections.emptyList());
        }
        return Observable.fromIterable(budgetedQueries)
                .concatMapSingle(query -> dataSources.searchStreams(serviceId, query)
                        .map(FluxDiscoveryRepository::capSearchItems)
                        .onErrorReturnItem(Collections.emptyList()))
                .collect(ArrayList::new, List::addAll);
    }

    @NonNull
    static List<String> selectBudgetedQueries(@NonNull final List<String> rawQueries) {
        final List<String> selected = new ArrayList<>();
        final Set<String> seenNormalized = new HashSet<>();
        for (final String raw : rawQueries) {
            if (raw == null) {
                continue;
            }
            final String trimmed = raw.trim();
            if (trimmed.length() < 2) {
                continue;
            }
            final String normalized = trimmed.toLowerCase(Locale.ROOT);
            if (seenNormalized.add(normalized)) {
                selected.add(trimmed);
                if (selected.size() >= MAX_SEARCH_QUERIES_PER_REFRESH) {
                    break;
                }
            }
        }
        return selected;
    }

    @NonNull
    private static List<StreamInfoItem> capSearchItems(
            @Nullable final List<StreamInfoItem> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        if (items.size() <= MAX_ITEMS_PER_SEARCH_QUERY) {
            return items;
        }
        return new ArrayList<>(items.subList(0, MAX_ITEMS_PER_SEARCH_QUERY));
    }

    @NonNull
    private static List<FluxDiscoveryCandidate> mergeCandidates(
            final int serviceId,
            @NonNull final List<StreamInfoItem> subscriptionItems,
            @NonNull final List<StreamInfoItem> searchItems,
            @NonNull final Set<String> completedKeys,
            final long nowMillis) {
        final Map<String, FluxDiscoveryCandidate> unique = new LinkedHashMap<>();

        int subCount = 0;
        for (final StreamInfoItem item : subscriptionItems) {
            if (subCount >= MAX_SUBSCRIPTION_CANDIDATES) {
                break;
            }
            if (addCandidateIfEligible(unique, serviceId, item, completedKeys,
                    FluxDiscoveryCandidate.Source.SUBSCRIPTION_FEED, nowMillis)) {
                subCount++;
            }
        }

        for (final StreamInfoItem item : searchItems) {
            addCandidateIfEligible(unique, serviceId, item, completedKeys,
                    FluxDiscoveryCandidate.Source.SEARCH_DISCOVERY, nowMillis);
        }

        return new ArrayList<>(unique.values());
    }

    private static boolean addCandidateIfEligible(
            @NonNull final Map<String, FluxDiscoveryCandidate> unique,
            final int expectedServiceId,
            @Nullable final StreamInfoItem item,
            @NonNull final Set<String> completedKeys,
            @NonNull final FluxDiscoveryCandidate.Source source,
            final long nowMillis) {
        if (item == null || item.getServiceId() != expectedServiceId) {
            return false;
        }
        final String key = buildStreamKey(item.getServiceId(), item.getUrl());
        if (key == null || completedKeys.contains(key) || unique.containsKey(key)) {
            return false;
        }
        unique.put(key, new FluxDiscoveryCandidate(item, source, nowMillis));
        return true;
    }

    @Nullable
    public static String buildStreamKey(final int serviceId, @Nullable final String url) {
        if (url == null) {
            return null;
        }
        final String trimmed = url.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return serviceId + "::" + trimmed;
    }

    static boolean isCompleted(final long durationSeconds, final long progressMillis) {
        if (durationSeconds <= 0L || progressMillis <= 0L) {
            return false;
        }
        final double durationMillis = (double) durationSeconds * MILLIS_PER_SECOND;
        return ((double) progressMillis / durationMillis) >= COMPLETED_WATCH_RATIO;
    }

    private static final class AndroidDataSources implements DataSources {
        @NonNull
        private final FeedDatabaseManager feedDatabaseManager;
        @NonNull
        private final HistoryRecordManager historyRecordManager;

        AndroidDataSources(@NonNull final FeedDatabaseManager feedDatabaseManager,
                           @NonNull final HistoryRecordManager historyRecordManager) {
            this.feedDatabaseManager = feedDatabaseManager;
            this.historyRecordManager = historyRecordManager;
        }

        @NonNull
        @Override
        public Single<List<StreamInfoItem>> loadSubscriptionFeedStreams(final int serviceId) {
            return feedDatabaseManager.getStreams(
                            FeedGroupEntity.GROUP_ALL_ID, false, true, false)
                    .defaultIfEmpty(Collections.emptyList())
                    .map(entries -> {
                        final List<StreamInfoItem> result = new ArrayList<>();
                        for (final StreamWithState entry : entries) {
                            if (entry.getStream().getServiceId() == serviceId) {
                                result.add(entry.getStream().toStreamInfoItem());
                            }
                        }
                        return result;
                    });
        }

        @NonNull
        @Override
        public Single<Set<String>> loadCompletedStreamKeys(final int serviceId) {
            return historyRecordManager.getStreamStatistics()
                    .first(Collections.emptyList())
                    .map(entries -> {
                        final Set<String> completed = new HashSet<>();
                        for (final StreamStatisticsEntry entry : entries) {
                            if (entry.getStreamEntity().getServiceId() != serviceId) {
                                continue;
                            }
                            if (isCompleted(entry.getStreamEntity().getDuration(),
                                    entry.getProgressMillis())) {
                                final String key = buildStreamKey(
                                        serviceId, entry.getStreamEntity().getUrl());
                                if (key != null) {
                                    completed.add(key);
                                }
                            }
                        }
                        return completed;
                    });
        }

        @NonNull
        @Override
        public Single<List<String>> loadRecentSearchQueries(final int limit) {
            return historyRecordManager.getRelatedSearches("", 0, limit)
                    .first(Collections.emptyList());
        }

        @NonNull
        @Override
        public Single<List<StreamInfoItem>> searchStreams(final int serviceId,
                                                          @NonNull final String query) {
            return ExtractorHelper.searchFor(serviceId, query, Collections.emptyList(), "")
                    .map(searchInfo -> {
                        final List<StreamInfoItem> streams = new ArrayList<>();
                        final List<InfoItem> related = searchInfo.getRelatedItems();
                        if (related != null) {
                            for (final InfoItem item : related) {
                                if (item instanceof StreamInfoItem) {
                                    streams.add((StreamInfoItem) item);
                                }
                            }
                        }
                        return streams;
                    });
        }
    }
}
