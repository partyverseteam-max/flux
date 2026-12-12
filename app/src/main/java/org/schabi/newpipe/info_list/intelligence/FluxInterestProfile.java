package org.schabi.newpipe.info_list.intelligence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

public final class FluxInterestProfile {
    private static final int DEFAULT_MAX_TERMS = 20;
    private static final int DEFAULT_MAX_CLUSTERS = 8;
    private static final int DEFAULT_MAX_CHANNELS = 15;
    private static final int DEFAULT_MAX_SEEDS = 10;

    private final Instant generatedAt;
    private final Map<String, Double> topInterestTerms;
    private final List<FluxTopicConnector.TopicCluster> topicClusters;
    private final Map<String, Double> channelAffinity;
    private final List<String> seedVideoIdentifiers;

    public FluxInterestProfile(final Instant generatedAt,
                               final Map<String, Double> topInterestTerms,
                               final List<FluxTopicConnector.TopicCluster> topicClusters,
                               final Map<String, Double> channelAffinity,
                               final List<String> seedVideoIdentifiers) {
        this.generatedAt = generatedAt != null ? generatedAt : Instant.EPOCH;
        this.topInterestTerms = sanitizeScoreMap(topInterestTerms, Integer.MAX_VALUE);

        final List<FluxTopicConnector.TopicCluster> safeClusters = new ArrayList<>();
        if (topicClusters != null) {
            for (final FluxTopicConnector.TopicCluster cluster : topicClusters) {
                if (cluster != null && cluster.getAnchorTerm() != null
                        && !cluster.getAnchorTerm().trim().isEmpty()) {
                    safeClusters.add(cluster);
                }
            }
        }
        this.topicClusters = Collections.unmodifiableList(safeClusters);

        this.channelAffinity = sanitizeScoreMap(channelAffinity, Integer.MAX_VALUE);

        final Set<String> safeSeeds = new LinkedHashSet<>();
        if (seedVideoIdentifiers != null) {
            for (final String seed : seedVideoIdentifiers) {
                if (seed != null) {
                    final String trimmed = seed.trim();
                    if (!trimmed.isEmpty()) {
                        safeSeeds.add(trimmed);
                    }
                }
            }
        }
        this.seedVideoIdentifiers = Collections.unmodifiableList(new ArrayList<>(safeSeeds));
    }

    private static Map<String, Double> sanitizeScoreMap(final Map<String, Double> source,
                                                        final int limit) {
        if (source == null || source.isEmpty() || limit <= 0) {
            return Collections.emptyMap();
        }
        final Map<String, Double> cleaned = new LinkedHashMap<>();
        for (final Entry<String, Double> entry : source.entrySet()) {
            if (cleaned.size() >= limit) {
                break;
            }
            final String key = entry.getKey();
            final Double value = entry.getValue();
            if (key == null || key.trim().isEmpty()) {
                continue;
            }
            if (value == null || !FluxSearchIntentEngine.isValidNonNegativeFinite(value)) {
                continue;
            }
            cleaned.put(key.trim(), Math.min(1.0, value));
        }
        return Collections.unmodifiableMap(cleaned);
    }

    public static FluxInterestProfile empty(final Instant generatedAt) {
        return new FluxInterestProfile(
                generatedAt,
                Collections.emptyMap(),
                Collections.emptyList(),
                Collections.emptyMap(),
                Collections.emptyList()
        );
    }

    public static FluxInterestProfile rebuild(
            final Instant generatedAt,
            final FluxSearchIntentEngine intentEngine,
            final FluxTopicConnector topicConnector,
            final boolean searchHistoryEnabled,
            final List<FluxSearchIntentEngine.SearchSignal> searchSignals,
            final List<FluxTopicConnector.EngagedVideoSignal> engagedVideos,
            final Map<String, Double> rawChannelAffinities,
            final List<String> candidateSeedIds) {
        final FluxSearchIntentEngine safeIntent =
                intentEngine != null ? intentEngine : new FluxSearchIntentEngine();
        final FluxTopicConnector safeConnector =
                topicConnector != null ? topicConnector : new FluxTopicConnector(safeIntent);

        final Map<String, Double> weightedSearch = safeIntent.computeWeightedTerms(
                searchHistoryEnabled, searchSignals, generatedAt);
        final Map<String, Double> allTopics =
                safeConnector.buildTopicWeights(weightedSearch, engagedVideos);

        final List<Entry<String, Double>> sortedTopics = new ArrayList<>(allTopics.entrySet());
        sortedTopics.sort((a, b) -> {
            final int cmp = Double.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });

        final Map<String, Double> boundedTerms = new LinkedHashMap<>();
        for (final Entry<String, Double> entry : sortedTopics) {
            if (boundedTerms.size() >= DEFAULT_MAX_TERMS) {
                break;
            }
            boundedTerms.put(entry.getKey(), entry.getValue());
        }

        final List<FluxTopicConnector.TopicCluster> clusters = safeConnector.buildTopicClusters(
                weightedSearch, engagedVideos, DEFAULT_MAX_CLUSTERS);

        final Map<String, Double> normalizedChannels = new LinkedHashMap<>();
        if (rawChannelAffinities != null && !rawChannelAffinities.isEmpty()) {
            double maxAffinity = 0.0;
            for (final Entry<String, Double> entry : rawChannelAffinities.entrySet()) {
                final String rawKey = entry.getKey();
                final Double rawVal = entry.getValue();
                if (rawKey == null || rawKey.trim().isEmpty()) {
                    continue;
                }
                final String key = safeIntent.normalizeQuery(rawKey);
                if (key.isEmpty()) {
                    continue;
                }
                final double val = (rawVal != null
                        && FluxSearchIntentEngine.isValidNonNegativeFinite(rawVal))
                        ? rawVal : 0.0;
                final double merged = Math.max(normalizedChannels.getOrDefault(key, 0.0), val);
                normalizedChannels.put(key, merged);
                if (merged > maxAffinity) {
                    maxAffinity = merged;
                }
            }
            if (FluxSearchIntentEngine.isValidPositiveFinite(maxAffinity)) {
                for (final Entry<String, Double> entry : normalizedChannels.entrySet()) {
                    final double norm = entry.getValue() / maxAffinity;
                    entry.setValue(FluxSearchIntentEngine.isValidNonNegativeFinite(norm)
                            ? Math.max(0.0, Math.min(1.0, norm)) : 0.0);
                }
            }
        }

        final List<Entry<String, Double>> sortedChannels =
                new ArrayList<>(normalizedChannels.entrySet());
        sortedChannels.sort((a, b) -> {
            final int cmp = Double.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });
        final Map<String, Double> boundedChannels = new LinkedHashMap<>();
        for (final Entry<String, Double> entry : sortedChannels) {
            if (boundedChannels.size() >= DEFAULT_MAX_CHANNELS) {
                break;
            }
            boundedChannels.put(entry.getKey(), entry.getValue());
        }

        final Set<String> uniqueSeeds = new LinkedHashSet<>();
        if (candidateSeedIds != null) {
            for (final String seed : candidateSeedIds) {
                if (uniqueSeeds.size() >= DEFAULT_MAX_SEEDS) {
                    break;
                }
                if (seed != null) {
                    final String trimmed = seed.trim();
                    if (!trimmed.isEmpty()) {
                        uniqueSeeds.add(trimmed);
                    }
                }
            }
        }

        return new FluxInterestProfile(
                generatedAt,
                boundedTerms,
                clusters,
                boundedChannels,
                new ArrayList<>(uniqueSeeds)
        );
    }

    public boolean isEmpty() {
        return topInterestTerms.isEmpty()
                && topicClusters.isEmpty()
                && channelAffinity.isEmpty()
                && seedVideoIdentifiers.isEmpty();
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public Map<String, Double> getTopInterestTerms() {
        return topInterestTerms;
    }

    public List<FluxTopicConnector.TopicCluster> getTopicClusters() {
        return topicClusters;
    }

    public Map<String, Double> getChannelAffinity() {
        return channelAffinity;
    }

    public List<String> getSeedVideoIdentifiers() {
        return seedVideoIdentifiers;
    }
}
