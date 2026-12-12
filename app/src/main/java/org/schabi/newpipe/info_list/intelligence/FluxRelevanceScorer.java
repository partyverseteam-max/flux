package org.schabi.newpipe.info_list.intelligence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FluxRelevanceScorer {
    public static final double WEIGHT_CHANNEL_AFFINITY = 0.35;
    public static final double WEIGHT_TOPIC_MATCH = 0.30;
    public static final double WEIGHT_RELATED_PROXIMITY = 0.25;
    public static final double WEIGHT_FRESHNESS = 0.10;

    public static final double ABANDONED_WATCH_WEAK_PENALTY = 0.90;
    public static final double REPEATED_ABANDON_PENALTY = 0.78;
    private static final double FRESHNESS_HALF_LIFE_DAYS = 14.0;
    private static final double LN2 = Math.log(2.0);

    private final double channelWeight;
    private final double topicWeight;
    private final double relatedWeight;
    private final double freshnessWeight;
    private final FluxSearchIntentEngine normalizer;

    public FluxRelevanceScorer() {
        this(WEIGHT_CHANNEL_AFFINITY,
                WEIGHT_TOPIC_MATCH,
                WEIGHT_RELATED_PROXIMITY,
                WEIGHT_FRESHNESS,
                new FluxSearchIntentEngine());
    }

    public FluxRelevanceScorer(final double channelWeight,
                               final double topicWeight,
                               final double relatedWeight,
                               final double freshnessWeight,
                               final FluxSearchIntentEngine normalizer) {
        final double rawChannel = sanitizeWeight(channelWeight);
        final double rawTopic = sanitizeWeight(topicWeight);
        final double rawRelated = sanitizeWeight(relatedWeight);
        final double rawFreshness = sanitizeWeight(freshnessWeight);
        final double sum = rawChannel + rawTopic + rawRelated + rawFreshness;

        if (FluxSearchIntentEngine.isValidPositiveFinite(sum)) {
            this.channelWeight = rawChannel / sum;
            this.topicWeight = rawTopic / sum;
            this.relatedWeight = rawRelated / sum;
            this.freshnessWeight = rawFreshness / sum;
        } else {
            this.channelWeight = WEIGHT_CHANNEL_AFFINITY;
            this.topicWeight = WEIGHT_TOPIC_MATCH;
            this.relatedWeight = WEIGHT_RELATED_PROXIMITY;
            this.freshnessWeight = WEIGHT_FRESHNESS;
        }
        this.normalizer = normalizer != null ? normalizer : new FluxSearchIntentEngine();
    }

    public static final class CandidateSignals {
        private final String title;
        private final String uploaderName;
        private final String uploaderKey;
        private final long durationSeconds;
        private final Instant uploadDate;
        private final boolean fromRelatedSeed;
        private final int relatedSeedRank;
        private final int abandonedWatchCount;

        public CandidateSignals(final String title,
                                final String uploaderName,
                                final String uploaderKey,
                                final long durationSeconds,
                                final Instant uploadDate,
                                final boolean fromRelatedSeed,
                                final int relatedSeedRank,
                                final int abandonedWatchCount) {
            this.title = title;
            this.uploaderName = uploaderName;
            this.uploaderKey = uploaderKey;
            this.durationSeconds = durationSeconds;
            this.uploadDate = uploadDate;
            this.fromRelatedSeed = fromRelatedSeed;
            this.relatedSeedRank = relatedSeedRank;
            this.abandonedWatchCount = Math.max(0, abandonedWatchCount);
        }

        public String getTitle() {
            return title;
        }

        public String getUploaderName() {
            return uploaderName;
        }

        public String getUploaderKey() {
            return uploaderKey;
        }

        public long getDurationSeconds() {
            return durationSeconds;
        }

        public Instant getUploadDate() {
            return uploadDate;
        }

        public boolean isFromRelatedSeed() {
            return fromRelatedSeed;
        }

        public int getRelatedSeedRank() {
            return relatedSeedRank;
        }

        public int getAbandonedWatchCount() {
            return abandonedWatchCount;
        }
    }

    public double scoreChannel(final CandidateSignals candidate,
                               final FluxInterestProfile profile) {
        if (candidate == null || profile == null) {
            return 0.0;
        }
        final Map<String, Double> affinities = profile.getChannelAffinity();
        if (affinities.isEmpty()) {
            return 0.0;
        }

        double best = 0.0;
        final String rawUploaderKey = candidate.getUploaderKey();
        if (rawUploaderKey != null) {
            final String trimmedKey = rawUploaderKey.trim();
            if (!trimmedKey.isEmpty()) {
                best = Math.max(best, affinities.getOrDefault(trimmedKey, 0.0));
            }
            final String normalizedKey = normalizer.normalizeQuery(rawUploaderKey);
            if (!normalizedKey.isEmpty()) {
                best = Math.max(best, affinities.getOrDefault(normalizedKey, 0.0));
            }
        }
        final String normUploader = normalizer.normalizeQuery(candidate.getUploaderName());
        if (!normUploader.isEmpty()) {
            best = Math.max(best, affinities.getOrDefault(normUploader, 0.0));
        }
        return clamp01(best);
    }

    public double scoreTopic(final CandidateSignals candidate,
                             final FluxInterestProfile profile) {
        if (candidate == null || profile == null) {
            return 0.0;
        }
        final List<String> unigrams = normalizer.extractMeaningfulTerms(candidate.getTitle());
        if (unigrams.isEmpty()) {
            return 0.0;
        }

        final List<String> tokens = new ArrayList<>(unigrams.size() * 2);
        tokens.addAll(unigrams);
        for (int i = 0; i < unigrams.size() - 1; i++) {
            tokens.add(unigrams.get(i) + " " + unigrams.get(i + 1));
        }

        final Map<String, Double> terms = profile.getTopInterestTerms();
        double rawMatch = 0.0;
        for (final String token : tokens) {
            if (terms.containsKey(token)) {
                rawMatch += terms.get(token);
            }
        }

        for (final FluxTopicConnector.TopicCluster cluster : profile.getTopicClusters()) {
            final Set<String> connectedSet = new HashSet<>(cluster.getConnectedTerms());
            for (final String token : tokens) {
                if (token.equals(cluster.getAnchorTerm())) {
                    rawMatch += cluster.getWeight() * 0.5;
                } else if (connectedSet.contains(token)) {
                    rawMatch += cluster.getWeight() * 0.3;
                }
            }
        }

        if (!FluxSearchIntentEngine.isValidPositiveFinite(rawMatch)) {
            return 0.0;
        }
        final double normalized = rawMatch / (1.0 + rawMatch);
        return clamp01(normalized);
    }

    public double scoreRelated(final CandidateSignals candidate) {
        if (candidate == null || !candidate.isFromRelatedSeed()) {
            return 0.0;
        }
        final int rank = Math.max(0, candidate.getRelatedSeedRank());
        final double score = 1.0 / (1.0 + (rank * 0.25));
        return clamp01(score);
    }

    public double scoreFreshness(final CandidateSignals candidate,
                                 final Instant referenceTime) {
        if (candidate == null || candidate.getUploadDate() == null || referenceTime == null) {
            return 0.25;
        }
        if (!referenceTime.isAfter(candidate.getUploadDate())) {
            return 1.0;
        }
        final double ageDays = FluxSearchIntentEngine.computeElapsedDaysSafe(
                candidate.getUploadDate(), referenceTime);
        if (!FluxSearchIntentEngine.isValidNonNegativeFinite(ageDays)) {
            return 0.0;
        }
        final double exponent = -LN2 * (ageDays / FRESHNESS_HALF_LIFE_DAYS);
        if (Double.isNaN(exponent) || exponent < -50.0) {
            return 0.0;
        }
        return clamp01(Math.exp(exponent));
    }

    public double computePenalty(final CandidateSignals candidate) {
        if (candidate == null) {
            return 1.0;
        }
        final int abandons = candidate.getAbandonedWatchCount();
        if (abandons <= 0) {
            return 1.0;
        }
        if (abandons == 1) {
            return ABANDONED_WATCH_WEAK_PENALTY;
        }
        return REPEATED_ABANDON_PENALTY;
    }

    public double score(final CandidateSignals candidate,
                        final FluxInterestProfile profile,
                        final Instant referenceTime) {
        if (candidate == null) {
            return 0.0;
        }

        final double cScore = scoreChannel(candidate, profile);
        final double tScore = scoreTopic(candidate, profile);
        final double rScore = scoreRelated(candidate);
        final double fScore = scoreFreshness(candidate, referenceTime);
        final double penalty = computePenalty(candidate);

        final double baseWeighted = (channelWeight * cScore)
                + (topicWeight * tScore)
                + (relatedWeight * rScore)
                + (freshnessWeight * fScore);
        final double finalScore = baseWeighted * penalty;

        if (!FluxSearchIntentEngine.isValidNonNegativeFinite(finalScore)) {
            return 0.0;
        }
        return clamp01(finalScore);
    }

    public double getChannelWeight() {
        return channelWeight;
    }

    public double getTopicWeight() {
        return topicWeight;
    }

    public double getRelatedWeight() {
        return relatedWeight;
    }

    public double getFreshnessWeight() {
        return freshnessWeight;
    }

    private static double sanitizeWeight(final double w) {
        return FluxSearchIntentEngine.isValidNonNegativeFinite(w) ? w : 0.0;
    }

    private static double clamp01(final double val) {
        if (!FluxSearchIntentEngine.isValidNonNegativeFinite(val)) {
            return 0.0;
        }
        return Math.min(1.0, val);
    }
}
