package org.schabi.newpipe.flux.discovery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import io.reactivex.rxjava3.core.Single;

public class FluxDiscoveryRepositoryTest {
    private static final int SERVICE_ID = 0;

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static final FluxDiscoveryCacheStore.ThumbnailCodec NOOP_CODEC =
            new FluxDiscoveryCacheStore.ThumbnailCodec() {
                @Nullable
                @Override
                public String encode(@Nullable final List<Image> thumbnails) {
                    return null;
                }

                @NonNull
                @Override
                public List<Image> decode(@Nullable final String serialized) {
                    return Collections.emptyList();
                }
            };

    @Test
    public void cacheHitWithinTtlAvoidsSearchNetworkCalls() throws Exception {
        final File cacheFile = new File(temporaryFolder.getRoot(), "discovery.json");
        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(
                cacheFile, FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS, NOOP_CODEC);
        final FakeDataSources sources = new FakeDataSources();
        sources.subscriptionItems = Collections.singletonList(stream("https://yt/sub1", "Sub 1"));
        sources.searchQueries = Collections.singletonList("ambient coding");
        sources.searchResults.put("ambient coding",
                Collections.singletonList(stream("https://yt/search1", "Search 1")));

        final AtomicLong clock = new AtomicLong(1_000_000L);
        final FluxDiscoveryRepository repo =
                new FluxDiscoveryRepository(store, sources, clock::get);

        final FluxDiscoveryRepository.DiscoveryResult first =
                repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();
        assertFalse(first.isFromCache());
        assertEquals(2, first.getCandidates().size());
        assertEquals(1, sources.executedSearchQueries.size());

        // Advance 3 hours (still inside 5-hour TTL)
        clock.addAndGet(3L * 60L * 60L * 1000L);
        final FluxDiscoveryRepository.DiscoveryResult second =
                repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();
        assertTrue(second.isFromCache());
        assertEquals(2, second.getCandidates().size());
        assertEquals(1, sources.executedSearchQueries.size());
    }

    @Test
    public void cacheExpiryAndForceRefreshTriggerFreshFetch() throws Exception {
        final File cacheFile = new File(temporaryFolder.getRoot(), "discovery.json");
        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(
                cacheFile, FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS, NOOP_CODEC);
        final FakeDataSources sources = new FakeDataSources();
        sources.subscriptionItems = Collections.singletonList(stream("https://yt/sub1", "Sub 1"));
        sources.searchQueries = Collections.singletonList("cinematic vlog");
        sources.searchResults.put("cinematic vlog",
                Collections.singletonList(stream("https://yt/search1", "Search 1")));

        final AtomicLong clock = new AtomicLong(1_000_000L);
        final FluxDiscoveryRepository repo =
                new FluxDiscoveryRepository(store, sources, clock::get);

        repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();
        assertEquals(1, sources.executedSearchQueries.size());

        // Force refresh inside TTL bypasses cache
        final FluxDiscoveryRepository.DiscoveryResult forced =
                repo.loadDiscoveryCandidates(SERVICE_ID, true).blockingGet();
        assertFalse(forced.isFromCache());
        assertEquals(2, sources.executedSearchQueries.size());

        // Advance past 5-hour TTL -> cache expires
        clock.addAndGet(FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS + 1000L);
        final FluxDiscoveryRepository.DiscoveryResult expired =
                repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();
        assertFalse(expired.isFromCache());
        assertEquals(3, sources.executedSearchQueries.size());
    }

    @Test
    public void enforcesSearchBudgetDeduplicatesAndExcludesCompleted() throws Exception {
        final File cacheFile = new File(temporaryFolder.getRoot(), "discovery.json");
        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(
                cacheFile, FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS, NOOP_CODEC);
        final FakeDataSources sources = new FakeDataSources();
        sources.subscriptionItems = Arrays.asList(
                stream("https://yt/shared", "Shared Video"),
                stream("https://yt/done", "Completed Video"));
        sources.completedKeys = new HashSet<>(Collections.singletonList(
                FluxDiscoveryRepository.buildStreamKey(SERVICE_ID, "https://yt/done")));
        sources.searchQueries = Arrays.asList("q1", "Q1", " ", "a", "q2", "q3", "q4");
        sources.searchResults.put("q1", Arrays.asList(
                stream("https://yt/shared", "Shared Video Duplicate"),
                stream("https://yt/new1", "New 1")));
        sources.searchResults.put("q2",
                Collections.singletonList(stream("https://yt/new2", "New 2")));
        sources.searchResults.put("q3",
                Collections.singletonList(stream("https://yt/shouldNotFetch", "Skip")));

        final FluxDiscoveryRepository repo =
                new FluxDiscoveryRepository(store, sources, () -> 5_000_000L);

        final FluxDiscoveryRepository.DiscoveryResult result =
                repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();

        assertEquals(Arrays.asList("q1", "q2"), sources.executedSearchQueries);
        assertEquals(3, result.getCandidates().size());
        assertEquals("https://yt/shared", result.getCandidates().get(0).getItem().getUrl());
        assertEquals(FluxDiscoveryCandidate.Source.SUBSCRIPTION_FEED,
                result.getCandidates().get(0).getSource());
        assertEquals("https://yt/new1", result.getCandidates().get(1).getItem().getUrl());
        assertEquals("https://yt/new2", result.getCandidates().get(2).getItem().getUrl());
    }

    @Test
    public void partialSearchFailureDoesNotBreakDiscovery() throws Exception {
        final File cacheFile = new File(temporaryFolder.getRoot(), "discovery.json");
        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(
                cacheFile, FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS, NOOP_CODEC);
        final FakeDataSources sources = new FakeDataSources();
        sources.subscriptionItems = Collections.singletonList(stream("https://yt/sub1", "Sub 1"));
        sources.searchQueries = Arrays.asList("failingQuery", "healthyQuery");
        sources.failingQueries.add("failingQuery");
        sources.searchResults.put("healthyQuery",
                Collections.singletonList(stream("https://yt/ok", "Healthy")));

        final FluxDiscoveryRepository repo =
                new FluxDiscoveryRepository(store, sources, () -> 5_000_000L);

        final FluxDiscoveryRepository.DiscoveryResult result =
                repo.loadDiscoveryCandidates(SERVICE_ID, false).blockingGet();

        assertEquals(2, result.getCandidates().size());
        assertEquals("https://yt/sub1", result.getCandidates().get(0).getItem().getUrl());
        assertEquals("https://yt/ok", result.getCandidates().get(1).getItem().getUrl());
    }

    @Test
    public void cacheClampsTtlAndRecoversFromCorruptedFile() throws Exception {
        assertEquals(FluxDiscoveryCacheStore.MIN_TTL_MILLIS,
                FluxDiscoveryCacheStore.clampTtl(60_000L));
        assertEquals(FluxDiscoveryCacheStore.MAX_TTL_MILLIS,
                FluxDiscoveryCacheStore.clampTtl(24L * 60L * 60L * 1000L));

        final File cacheFile = new File(temporaryFolder.getRoot(), "corrupt.json");
        Files.writeString(cacheFile.toPath(), "{not-valid-json", StandardCharsets.UTF_8);

        final FluxDiscoveryCacheStore store = new FluxDiscoveryCacheStore(
                cacheFile, FluxDiscoveryCacheStore.DEFAULT_TTL_MILLIS, NOOP_CODEC);
        assertNull(store.readValid(SERVICE_ID, 1_000_000L));
        assertFalse(cacheFile.exists());
    }

    private static StreamInfoItem stream(final String url, final String title) {
        final StreamInfoItem item =
                new StreamInfoItem(SERVICE_ID, url, title, StreamType.VIDEO_STREAM);
        item.setDuration(600L);
        item.setUploaderName("Flux Channel");
        item.setViewCount(12_000L);
        return item;
    }

    private static final class FakeDataSources implements FluxDiscoveryRepository.DataSources {
        List<StreamInfoItem> subscriptionItems = Collections.emptyList();
        Set<String> completedKeys = Collections.emptySet();
        List<String> searchQueries = Collections.emptyList();
        final Map<String, List<StreamInfoItem>> searchResults = new HashMap<>();
        final Set<String> failingQueries = new HashSet<>();
        final List<String> executedSearchQueries = new ArrayList<>();

        @NonNull
        @Override
        public Single<List<StreamInfoItem>> loadSubscriptionFeedStreams(final int serviceId) {
            return Single.just(subscriptionItems);
        }

        @NonNull
        @Override
        public Single<Set<String>> loadCompletedStreamKeys(final int serviceId) {
            return Single.just(completedKeys);
        }

        @NonNull
        @Override
        public Single<List<String>> loadRecentSearchQueries(final int limit) {
            return Single.just(searchQueries);
        }

        @NonNull
        @Override
        public Single<List<StreamInfoItem>> searchStreams(final int serviceId,
                                                          @NonNull final String query) {
            executedSearchQueries.add(query);
            if (failingQueries.contains(query)) {
                return Single.error(new RuntimeException("Simulated extractor error"));
            }
            return Single.just(searchResults.getOrDefault(query, Collections.emptyList()));
        }
    }
}
