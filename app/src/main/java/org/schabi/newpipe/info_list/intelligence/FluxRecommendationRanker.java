package org.schabi.newpipe.info_list.intelligence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class FluxRecommendationRanker {
    public static final int MAX_CONSECUTIVE_PER_CHANNEL = 2;
    public static final int MAX_PER_CHANNEL_PER_PAGE = 3;
    public static final double MIN_EXPLORATION_RATIO = 0.15;
    public static final double MAX_EXPLORATION_RATIO = 0.20;
    private static final int MIN_CANDIDATES_FOR_EXPLORATION = 6;

    private final FluxRelevanceScorer scorer;

    public FluxRecommendationRanker() {
        this(new FluxRelevanceScorer());
    }

    public FluxRecommendationRanker(final FluxRelevanceScorer scorer) {
        this.scorer = scorer != null ? scorer : new FluxRelevanceScorer();
    }

    public static final class RankedCandidate<T> {
        private final T item;
        private final int serviceId;
        private final String url;
        private final String channelKey;
        private final boolean completed;
        private final boolean explorationItem;
        private final double relevanceScore;
        private final FluxRelevanceScorer.CandidateSignals signals;

        public RankedCandidate(final T item,
                               final int serviceId,
                               final String url,
                               final String channelKey,
                               final boolean completed,
                               final FluxRelevanceScorer.CandidateSignals signals) {
            this(item, serviceId, url, channelKey, completed, false, 0.0, signals);
        }

        private RankedCandidate(final T item,
                                final int serviceId,
                                final String url,
                                final String channelKey,
                                final boolean completed,
                                final boolean explorationItem,
                                final double relevanceScore,
                                final FluxRelevanceScorer.CandidateSignals signals) {
            this.item = item;
            this.serviceId = serviceId;
            this.url = url;
            this.channelKey = channelKey;
            this.completed = completed;
            this.explorationItem = explorationItem;
            this.relevanceScore = FluxSearchIntentEngine.isValidNonNegativeFinite(relevanceScore)
                    ? relevanceScore : 0.0;
            this.signals = signals;
        }

        public T getItem() {
            return item;
        }

        public int getServiceId() {
            return serviceId;
        }

        public String getUrl() {
            return url;
        }

        public String getChannelKey() {
            return channelKey;
        }

        public boolean isCompleted() {
            return completed;
        }

        public boolean isExplorationItem() {
            return explorationItem;
        }

        public double getRelevanceScore() {
            return relevanceScore;
        }

        public FluxRelevanceScorer.CandidateSignals getSignals() {
            return signals;
        }

        private RankedCandidate<T> withScoreAndFlag(final double newScore,
                                                    final boolean isExploration) {
            return new RankedCandidate<T>(
                    item, serviceId, url, channelKey, completed, isExploration, newScore, signals);
        }
    }

    public static String buildDeduplicationKey(final int serviceId, final String url) {
        final String safeUrl = url == null ? "" : url.trim();
        return serviceId + "::" + safeUrl;
    }

    public <T> List<T> rankOrFallback(final List<RankedCandidate<T>> candidates,
                                      final List<T> kioskFallbackItems,
                                      final Set<String> continueWatchingKeys,
                                      final FluxInterestProfile profile,
                                      final Instant referenceTime,
                                      final int pageSize) {
        final List<RankedCandidate<T>> ranked = rankCandidates(
                candidates, continueWatchingKeys, profile, referenceTime, pageSize);
        if (ranked.isEmpty()) {
            return kioskFallbackItems != null
                    ? Collections.unmodifiableList(new ArrayList<T>(kioskFallbackItems))
                    : Collections.emptyList();
        }
        final List<T> out = new ArrayList<T>(ranked.size());
        for (final RankedCandidate<T> rc : ranked) {
            out.add(rc.getItem());
        }
        return Collections.unmodifiableList(out);
    }

    public <T> List<RankedCandidate<T>> rankCandidates(
            final List<RankedCandidate<T>> candidates,
            final Collection<String> continueWatchingKeys,
            final FluxInterestProfile profile,
            final Instant referenceTime,
            final int pageSize) {
        if (candidates == null || candidates.isEmpty() || pageSize <= 0) {
            return Collections.emptyList();
        }

        final Set<String> cwSet = continueWatchingKeys == null
                ? Collections.<String>emptySet()
                : new HashSet<String>(continueWatchingKeys);
        final Set<String> seenKeys = new HashSet<String>();
        final List<RankedCandidate<T>> eligible = new ArrayList<RankedCandidate<T>>();

        for (final RankedCandidate<T> raw : candidates) {
            if (raw == null || raw.getItem() == null) {
                continue;
            }
            if (raw.isCompleted()) {
                continue;
            }
            if (raw.getUrl() == null || raw.getUrl().trim().isEmpty()) {
                continue;
            }
            final String dedupKey = buildDeduplicationKey(raw.getServiceId(), raw.getUrl());
            if (cwSet.contains(dedupKey) || !seenKeys.add(dedupKey)) {
                continue;
            }

            final double score = scorer.score(raw.getSignals(), profile, referenceTime);
            eligible.add(raw.withScoreAndFlag(score, false));
        }

        if (eligible.isEmpty()) {
            return Collections.emptyList();
        }

        eligible.sort(Comparator
                .comparingDouble(RankedCandidate<T>::getRelevanceScore)
                .reversed()
                .thenComparingInt(RankedCandidate<T>::getServiceId)
                .thenComparing(rc -> rc.getUrl() == null ? "" : rc.getUrl()));

        final int explorationQuota = computeExplorationQuota(eligible.size(), pageSize);
        final List<RankedCandidate<T>> explorationPool = new ArrayList<RankedCandidate<T>>();
        final List<RankedCandidate<T>> mainPool = new ArrayList<RankedCandidate<T>>();

        if (explorationQuota > 0 && eligible.size() >= MIN_CANDIDATES_FOR_EXPLORATION) {
            final int splitIndex = Math.max(1, eligible.size() - explorationQuota);
            for (int i = 0; i < eligible.size(); i++) {
                if (i >= splitIndex && explorationPool.size() < explorationQuota) {
                    explorationPool.add(eligible.get(i).withScoreAndFlag(
                            eligible.get(i).getRelevanceScore(), true));
                } else {
                    mainPool.add(eligible.get(i));
                }
            }
        } else {
            mainPool.addAll(eligible);
        }

        return assembleWithDiversityAndExploration(
                mainPool, explorationPool, explorationQuota, pageSize);
    }

    /**
     * Computes integer exploration slots for a page. Because counts are discrete integers,
     * small page sizes cannot hit an exact 15-20% share:
     * - pageSize < 4 or eligibleCount < 6 -> 0 slots (0%)
     * - pageSize = 4 -> 1 slot (25.0%)
     * - pageSize = 5 -> 1 slot (20.0%)
     * - pageSize = 6 -> 1 slot (16.7%)
     * - pageSize = 7 -> 1 slot (14.3%)
     * - pageSize = 8 -> 1 slot (12.5%)
     * - pageSize = 9 -> 2 slots (22.2%)
     * - pageSize = 10 -> 2 slots (20.0%)
     * - pageSize = 12 -> 2 slots (16.7%)
     */
    public int computeExplorationQuota(final int eligibleCount, final int pageSize) {
        if (eligibleCount < MIN_CANDIDATES_FOR_EXPLORATION || pageSize < 4) {
            return 0;
        }
        final int targetCount = Math.min(pageSize, eligibleCount);
        final double ratio = (MIN_EXPLORATION_RATIO + MAX_EXPLORATION_RATIO) / 2.0;
        final int quota = (int) Math.round(targetCount * ratio);
        return Math.max(1, quota);
    }

    private List<Integer> computeExplorationSlots(final int targetCount, final int quota) {
        if (quota <= 0 || targetCount < 2) {
            return Collections.emptyList();
        }
        final List<Integer> slots = new ArrayList<Integer>(quota);
        int previousSlot = 0;
        for (int k = 1; k <= quota; k++) {
            int slot = (int) Math.floor((k * (double) targetCount) / quota) - 1;
            if (slot <= previousSlot) {
                slot = previousSlot + 1;
            }
            if (slot >= targetCount) {
                break;
            }
            slots.add(slot);
            previousSlot = slot;
        }
        return slots;
    }

    private <T> List<RankedCandidate<T>> assembleWithDiversityAndExploration(
            final List<RankedCandidate<T>> mainPool,
            final List<RankedCandidate<T>> explorationPool,
            final int explorationQuota,
            final int pageSize) {
        final int targetCount = Math.min(pageSize, mainPool.size() + explorationPool.size());
        final List<RankedCandidate<T>> result = new ArrayList<RankedCandidate<T>>(targetCount);
        final Map<String, Integer> perChannelCounts = new HashMap<String, Integer>();
        final List<String> recentChannels = new ArrayList<String>();

        final List<RankedCandidate<T>> remainingMain = new ArrayList<RankedCandidate<T>>(mainPool);
        final List<RankedCandidate<T>> remainingExp =
                new ArrayList<RankedCandidate<T>>(explorationPool);

        final int desiredExplorations = Math.min(explorationQuota, remainingExp.size());
        final List<Integer> explorationSlots =
                computeExplorationSlots(targetCount, desiredExplorations);
        int placedExplorations = 0;

        while (result.size() < targetCount) {
            final int currentPos = result.size();
            int slotsDue = 0;
            for (final Integer slot : explorationSlots) {
                if (slot <= currentPos) {
                    slotsDue++;
                }
            }

            boolean placed = false;
            if (placedExplorations < slotsDue && !remainingExp.isEmpty()) {
                placed = tryPlaceFirstCompatible(
                        remainingExp, result, perChannelCounts, recentChannels);
                if (placed) {
                    placedExplorations++;
                    continue;
                }
            }

            if (!remainingMain.isEmpty()) {
                placed = tryPlaceFirstCompatible(
                        remainingMain, result, perChannelCounts, recentChannels);
                if (placed) {
                    continue;
                }
            }

            if (!remainingExp.isEmpty()) {
                placed = tryPlaceFirstCompatible(
                        remainingExp, result, perChannelCounts, recentChannels);
                if (placed) {
                    placedExplorations++;
                    continue;
                }
            }

            break;
        }

        return Collections.unmodifiableList(result);
    }

    private <T> boolean tryPlaceFirstCompatible(
            final List<RankedCandidate<T>> pool,
            final List<RankedCandidate<T>> result,
            final Map<String, Integer> perChannelCounts,
            final List<String> recentChannels) {
        for (int i = 0; i < pool.size(); i++) {
            final RankedCandidate<T> candidate = pool.get(i);
            if (canPlaceCandidate(candidate, perChannelCounts, recentChannels)) {
                pool.remove(i);
                placeCandidate(candidate, result, perChannelCounts, recentChannels);
                return true;
            }
        }
        return false;
    }

    private <T> boolean canPlaceCandidate(final RankedCandidate<T> candidate,
                                          final Map<String, Integer> perChannelCounts,
                                          final List<String> recentChannels) {
        final String ch = normalizeChannel(candidate.getChannelKey());
        if (ch.isEmpty()) {
            return true;
        }
        final int totalForChannel = perChannelCounts.getOrDefault(ch, 0);
        if (totalForChannel >= MAX_PER_CHANNEL_PER_PAGE) {
            return false;
        }
        int consecutiveSame = 0;
        for (int i = recentChannels.size() - 1; i >= 0; i--) {
            if (recentChannels.get(i).equals(ch)) {
                consecutiveSame++;
            } else {
                break;
            }
        }
        return consecutiveSame < MAX_CONSECUTIVE_PER_CHANNEL;
    }

    private <T> void placeCandidate(final RankedCandidate<T> candidate,
                                    final List<RankedCandidate<T>> result,
                                    final Map<String, Integer> perChannelCounts,
                                    final List<String> recentChannels) {
        result.add(candidate);
        final String ch = normalizeChannel(candidate.getChannelKey());
        if (!ch.isEmpty()) {
            perChannelCounts.put(ch, perChannelCounts.getOrDefault(ch, 0) + 1);
        }
        recentChannels.add(ch);
    }

    private static String normalizeChannel(final String channelKey) {
        return channelKey == null ? "" : channelKey.trim().toLowerCase(Locale.ROOT);
    }
}
