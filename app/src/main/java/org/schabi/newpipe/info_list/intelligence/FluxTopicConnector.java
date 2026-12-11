package org.schabi.newpipe.info_list.intelligence;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FluxTopicConnector {
    private final FluxSearchIntentEngine intentEngine;

    public FluxTopicConnector() {
        this(new FluxSearchIntentEngine());
    }

    public FluxTopicConnector(final FluxSearchIntentEngine intentEngine) {
        this.intentEngine = intentEngine != null ? intentEngine : new FluxSearchIntentEngine();
    }

    public static final class EngagedVideoSignal {
        private final String title;
        private final String uploaderName;
        private final double engagementWeight;
        private final List<String> optionalTagsOrCategories;

        public EngagedVideoSignal(final String title,
                                  final String uploaderName,
                                  final double engagementWeight,
                                  final List<String> optionalTagsOrCategories) {
            this.title = title;
            this.uploaderName = uploaderName;
            this.engagementWeight = (Double.isFinite(engagementWeight) && engagementWeight > 0.0)
                    ? engagementWeight : 0.1;
            this.optionalTagsOrCategories = optionalTagsOrCategories == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(optionalTagsOrCategories));
        }

        public String getTitle() {
            return title;
        }

        public String getUploaderName() {
            return uploaderName;
        }

        public double getEngagementWeight() {
            return engagementWeight;
        }

        public List<String> getOptionalTagsOrCategories() {
            return optionalTagsOrCategories;
        }
    }

    public static final class TopicCluster {
        private final String anchorTerm;
        private final List<String> connectedTerms;
        private final double weight;

        public TopicCluster(final String anchorTerm,
                            final List<String> connectedTerms,
                            final double weight) {
            this.anchorTerm = anchorTerm;
            this.connectedTerms = connectedTerms == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(connectedTerms));
            this.weight = (Double.isFinite(weight) && weight > 0.0)
                    ? Math.min(1.0, weight) : 0.0;
        }

        public String getAnchorTerm() {
            return anchorTerm;
        }

        public List<String> getConnectedTerms() {
            return connectedTerms;
        }

        public double getWeight() {
            return weight;
        }
    }

    public List<String> extractUnigrams(final String text) {
        return intentEngine.extractMeaningfulTerms(text);
    }

    public List<String> extractBigrams(final String text) {
        final List<String> unigrams = extractUnigrams(text);
        if (unigrams.size() < 2) {
            return Collections.emptyList();
        }
        final List<String> bigrams = new ArrayList<>(unigrams.size() - 1);
        for (int i = 0; i < unigrams.size() - 1; i++) {
            bigrams.add(unigrams.get(i) + " " + unigrams.get(i + 1));
        }
        return Collections.unmodifiableList(bigrams);
    }

    public Map<String, Double> buildTopicWeights(final Map<String, Double> searchTermWeights,
                                                 final List<EngagedVideoSignal> videos) {
        final Map<String, Double> scores = new LinkedHashMap<>();
        if (searchTermWeights != null) {
            for (final Map.Entry<String, Double> entry : searchTermWeights.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isEmpty()
                        && entry.getValue() != null && Double.isFinite(entry.getValue())) {
                    scores.put(entry.getKey(), Math.max(0.0, entry.getValue()));
                }
            }
        }

        if (videos != null) {
            for (final EngagedVideoSignal video : videos) {
                if (video == null) {
                    continue;
                }
                final double weight = video.getEngagementWeight();
                for (final String uni : extractUnigrams(video.getTitle())) {
                    scores.put(uni, scores.getOrDefault(uni, 0.0) + weight);
                }
                for (final String bi : extractBigrams(video.getTitle())) {
                    scores.put(bi, scores.getOrDefault(bi, 0.0) + (weight * 1.25));
                }
                for (final String extra : video.getOptionalTagsOrCategories()) {
                    for (final String token : extractUnigrams(extra)) {
                        scores.put(token, scores.getOrDefault(token, 0.0) + (weight * 0.6));
                    }
                }
            }
        }

        if (scores.isEmpty()) {
            return Collections.emptyMap();
        }

        double max = 0.0;
        for (final double v : scores.values()) {
            if (v > max && Double.isFinite(v)) {
                max = v;
            }
        }
        if (max <= 0.0) {
            return Collections.emptyMap();
        }

        final Map<String, Double> normalized = new LinkedHashMap<>(scores.size());
        for (final Map.Entry<String, Double> entry : scores.entrySet()) {
            final double val = entry.getValue() / max;
            normalized.put(entry.getKey(),
                    Double.isFinite(val) ? Math.max(0.0, Math.min(1.0, val)) : 0.0);
        }
        return Collections.unmodifiableMap(normalized);
    }

    public List<TopicCluster> buildTopicClusters(final Map<String, Double> searchTermWeights,
                                                 final List<EngagedVideoSignal> videos,
                                                 final int maxClusters) {
        final Map<String, Double> topicWeights = buildTopicWeights(searchTermWeights, videos);
        if (topicWeights.isEmpty() || maxClusters <= 0) {
            return Collections.emptyList();
        }

        final Map<String, Map<String, Double>> coOccurrence = new HashMap<>();
        final Map<String, Set<String>> uploaderTokens = new HashMap<>();

        if (videos != null) {
            for (final EngagedVideoSignal video : videos) {
                if (video == null) {
                    continue;
                }
                final Set<String> uniqueTokens = new HashSet<>(extractUnigrams(video.getTitle()));
                uniqueTokens.addAll(extractBigrams(video.getTitle()));
                for (final String extra : video.getOptionalTagsOrCategories()) {
                    uniqueTokens.addAll(extractUnigrams(extra));
                }
                if (uniqueTokens.isEmpty()) {
                    continue;
                }

                final double w = video.getEngagementWeight();
                final List<String> tokenList = new ArrayList<>(uniqueTokens);
                for (int i = 0; i < tokenList.size(); i++) {
                    final String a = tokenList.get(i);
                    for (int j = 0; j < tokenList.size(); j++) {
                        if (i == j) {
                            continue;
                        }
                        final String b = tokenList.get(j);
                        final Map<String, Double> neighbors =
                                coOccurrence.computeIfAbsent(a, k -> new HashMap<>());
                        neighbors.put(b, neighbors.getOrDefault(b, 0.0) + w);
                    }
                }

                final String uploaderKey = intentEngine.normalizeQuery(video.getUploaderName());
                if (!uploaderKey.isEmpty()) {
                    uploaderTokens.computeIfAbsent(uploaderKey, k -> new HashSet<>())
                            .addAll(uniqueTokens);
                }
            }
        }

        for (final Set<String> shared : uploaderTokens.values()) {
            final List<String> list = new ArrayList<>(shared);
            for (int i = 0; i < list.size(); i++) {
                for (int j = i + 1; j < list.size(); j++) {
                    final String a = list.get(i);
                    final String b = list.get(j);
                    coOccurrence.computeIfAbsent(a, k -> new HashMap<>())
                            .put(b, coOccurrence.get(a).getOrDefault(b, 0.0) + 0.25);
                    coOccurrence.computeIfAbsent(b, k -> new HashMap<>())
                            .put(a, coOccurrence.get(b).getOrDefault(a, 0.0) + 0.25);
                }
            }
        }

        final List> rankedAnchors =
                new ArrayList<>(topicWeights.entrySet());
        rankedAnchors.sort((e1, e2) -> Double.compare(e2.getValue(), e1.getValue()));

        final List<TopicCluster> clusters =
                new ArrayList<>(Math.min(maxClusters, rankedAnchors.size()));
        for (final Map.Entry<String, Double> anchorEntry : rankedAnchors) {
            if (clusters.size() >= maxClusters) {
                break;
            }
            final String anchor = anchorEntry.getKey();
            final Map<String, Double> neighbors =
                    coOccurrence.getOrDefault(anchor, Collections.emptyMap());
            final List> sortedNeighbors = new ArrayList<>(neighbors.entrySet());
            sortedNeighbors.sort((n1, n2) -> Double.compare(n2.getValue(), n1.getValue()));

            final List<String> connected = new ArrayList<>();
            for (final Map.Entry<String, Double> neighbor : sortedNeighbors) {
                if (connected.size() >= 5) {
                    break;
                }
                if (!neighbor.getKey().equals(anchor)) {
                    connected.add(neighbor.getKey());
                }
            }

            clusters.add(new TopicCluster(anchor, connected, anchorEntry.getValue()));
        }

        return Collections.unmodifiableList(clusters);
    }
}
