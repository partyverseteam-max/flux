package org.schabi.newpipe.info_list.intelligence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
        this.topInterestTerms = topInterestTerms == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(topInterestTerms));
        this.topicClusters = topicClusters == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(topicClusters));
        this.channelAffinity = channelAffinity == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(channelAffinity));
        this.seedVideoIdentifiers = seedVideoIdentifiers == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(seedVideoIdentifiers));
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

        final List> sortedTopics = new ArrayList<>(allTopics.entrySet());
        sortedTopics.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        final Map<String, Double> boundedTerms = new LinkedHashMap<>();
        for (final Map.Entry<String, Double> entry : sortedTopics) {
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
            for (final Map.Entry<String, Double> entry : rawChannelAffinities.entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank()) {
                    continue;
                }
                final String key = safeIntent.normalizeQuery(entry.getKey());
                final double val = entry.getValue() != null && Double.isFinite(entry.getValue())
                        ? Math.max(0.0, entry.getValue()) : 0.0;
                final double merged = Math.max(normalizedChannels.getOrDefault(key, 0.0), val);
                normalizedChannels.put(key, merged);
                if (merged > maxAffinity) {
                    maxAffinity = merged;
                }
            }
            if (maxAffinity > 0.0) {
                for (final Map.Entry<String, Double> entry : normalizedChannels.entrySet()) {
                    final double norm = entry.getValue() / maxAffinity;
                    entry.setValue(Double.isFinite(norm)
                            ? Math.max(0.0, Math.min(1.0, norm)) : 0.0);
                }
            }
        }

        final List> sortedChannels =
                new ArrayList<>(normalizedChannels.entrySet());
        sortedChannels.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        final Map<String, Double> boundedChannels = new LinkedHashMap<>();
        for (final Map.Entry<String, Double> entry : sortedChannels) {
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
                if (seed != null && !seed.isBlank()) {
                    uniqueSeeds.add(seed.trim());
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
