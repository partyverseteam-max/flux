package org.schabi.newpipe.info_list.intelligence;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class FluxSearchIntentEngine {
    public static final double DEFAULT_HALF_LIFE_DAYS = 7.0;
    private static final double LN2 = Math.log(2.0);
    private static final double MIN_DECAY_FLOOR = 0.05;
    private static final Pattern NON_ALPHANUMERIC_SPACE =
            Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");

    private static final Set<String> DEFAULT_STOP_WORDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "a", "an", "and", "are", "as", "at", "be", "by", "for", "from",
                    "how", "in", "into", "is", "it", "of", "on", "or", "that", "the",
                    "this", "to", "what", "when", "where", "who", "why", "with", "you",
                    "your", "vs", "free", "best", "top", "new", "video", "videos"
            ))
    );

    private final double halfLifeDays;
    private final Set<String> stopWords;

    public FluxSearchIntentEngine() {
        this(DEFAULT_HALF_LIFE_DAYS, DEFAULT_STOP_WORDS);
    }

    public FluxSearchIntentEngine(final double halfLifeDays, final Set<String> stopWords) {
        this.halfLifeDays = (halfLifeDays > 0.0 && Double.isFinite(halfLifeDays))
                ? halfLifeDays : DEFAULT_HALF_LIFE_DAYS;
        this.stopWords = (stopWords == null || stopWords.isEmpty())
                ? DEFAULT_STOP_WORDS : Collections.unmodifiableSet(new HashSet<>(stopWords));
    }

    public static final class SearchSignal {
        private final String query;
        private final Instant timestamp;
        private final double baseWeight;

        public SearchSignal(final String query, final Instant timestamp, final double baseWeight) {
            this.query = query;
            this.timestamp = timestamp;
            this.baseWeight = (Double.isFinite(baseWeight) && baseWeight > 0.0)
                    ? baseWeight : 1.0;
        }

        public String getQuery() {
            return query;
        }

        public Instant getTimestamp() {
            return timestamp;
        }

        public double getBaseWeight() {
            return baseWeight;
        }
    }

    public String normalizeQuery(final String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        final String lower = rawQuery.trim().toLowerCase(Locale.ROOT);
        final String stripped = NON_ALPHANUMERIC_SPACE.matcher(lower).replaceAll(" ");
        return MULTI_WHITESPACE.matcher(stripped).replaceAll(" ").trim();
    }

    public List<String> extractMeaningfulTerms(final String rawQuery) {
        final String normalized = normalizeQuery(rawQuery);
        if (normalized.isEmpty()) {
            return Collections.emptyList();
        }
        final String[] parts = normalized.split(" ");
        final java.util.List<String> terms = new java.util.ArrayList<>(parts.length);
        for (final String part : parts) {
            if (part.length() >= 2 && !stopWords.contains(part)) {
                terms.add(part);
            }
        }
        return Collections.unmodifiableList(terms);
    }

    public double computeRecencyDecay(final Instant timestamp, final Instant referenceTime) {
        if (timestamp == null || referenceTime == null) {
            return 0.25;
        }
        final long elapsedMillis = Math.max(0L, Duration.between(timestamp, referenceTime).toMillis());
        final double elapsedDays = elapsedMillis / 86_400_000.0;
        if (!Double.isFinite(elapsedDays) || elapsedDays <= 0.0) {
            return 1.0;
        }
        final double decay = Math.exp(-LN2 * (elapsedDays / halfLifeDays));
        if (!Double.isFinite(decay)) {
            return MIN_DECAY_FLOOR;
        }
        return Math.max(MIN_DECAY_FLOOR, Math.min(1.0, decay));
    }

    public Map<String, Double> computeWeightedTerms(final boolean searchHistoryEnabled,
                                                    final List<SearchSignal> signals,
                                                    final Instant referenceTime) {
        if (!searchHistoryEnabled || signals == null || signals.isEmpty()) {
            return Collections.emptyMap();
        }

        final Map<String, Double> weights = new LinkedHashMap<>();
        double maxWeight = 0.0;

        for (final SearchSignal signal : signals) {
            if (signal == null) {
                continue;
            }
            final List<String> terms = extractMeaningfulTerms(signal.getQuery());
            if (terms.isEmpty()) {
                continue;
            }
            final double recency = computeRecencyDecay(signal.getTimestamp(), referenceTime);
            final double termContribution = (signal.getBaseWeight() * recency) / terms.size();
            for (final String term : terms) {
                final double updated = weights.getOrDefault(term, 0.0) + termContribution;
                weights.put(term, updated);
                if (updated > maxWeight) {
                    maxWeight = updated;
                }
            }
        }

        if (maxWeight <= 0.0 || !Double.isFinite(maxWeight)) {
            return Collections.emptyMap();
        }

        final Map<String, Double> normalized = new LinkedHashMap<>(weights.size());
        for (final Map.Entry<String, Double> entry : weights.entrySet()) {
            final double score = entry.getValue() / maxWeight;
            normalized.put(entry.getKey(),
                    Double.isFinite(score) ? Math.max(0.0, Math.min(1.0, score)) : 0.0);
        }
        return Collections.unmodifiableMap(normalized);
    }
}
