package org.schabi.newpipe.info_list.intelligence;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
    private static final double SECONDS_PER_DAY = 86_400.0;
    private static final double NANOS_PER_DAY = 86_400_000_000_000.0;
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
        this.halfLifeDays = isValidPositiveFinite(halfLifeDays)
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
            this.baseWeight = isValidPositiveFinite(baseWeight) ? baseWeight : 1.0;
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
        if (rawQuery == null) {
            return "";
        }
        final String trimmed = rawQuery.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        final String stripped = NON_ALPHANUMERIC_SPACE.matcher(lower).replaceAll(" ");
        return MULTI_WHITESPACE.matcher(stripped).replaceAll(" ").trim();
    }

    public List<String> extractMeaningfulTerms(final String rawQuery) {
        final String normalized = normalizeQuery(rawQuery);
        if (normalized.isEmpty()) {
            return Collections.emptyList();
        }
        final String[] parts = normalized.split(" ");
        final List<String> terms = new ArrayList<>(parts.length);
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
        if (!referenceTime.isAfter(timestamp)) {
            return 1.0;
        }

        final double elapsedDays = computeElapsedDaysSafe(timestamp, referenceTime);
        if (!isValidNonNegativeFinite(elapsedDays)) {
            return MIN_DECAY_FLOOR;
        }
        if (elapsedDays <= 0.0) {
            return 1.0;
        }

        final double exponent = -LN2 * (elapsedDays / halfLifeDays);
        if (Double.isNaN(exponent) || exponent < -50.0) {
            return MIN_DECAY_FLOOR;
        }
        final double decay = Math.exp(exponent);
        if (!isValidNonNegativeFinite(decay)) {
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
            if (!isValidNonNegativeFinite(termContribution)) {
                continue;
            }
            for (final String term : terms) {
                final double updated = weights.getOrDefault(term, 0.0) + termContribution;
                if (!isValidNonNegativeFinite(updated)) {
                    continue;
                }
                weights.put(term, updated);
                if (updated > maxWeight) {
                    maxWeight = updated;
                }
            }
        }

        if (!isValidPositiveFinite(maxWeight)) {
            return Collections.emptyMap();
        }

        final Map<String, Double> normalized = new LinkedHashMap<>(weights.size());
        for (final Map.Entry<String, Double> entry : weights.entrySet()) {
            final double score = entry.getValue() / maxWeight;
            normalized.put(entry.getKey(),
                    isValidNonNegativeFinite(score) ? Math.max(0.0, Math.min(1.0, score)) : 0.0);
        }
        return Collections.unmodifiableMap(normalized);
    }

    static double computeElapsedDaysSafe(final Instant earlier, final Instant later) {
        try {
            final Duration diff = Duration.between(earlier, later);
            if (diff.isNegative()) {
                return 0.0;
            }
            final long seconds = diff.getSeconds();
            final int nanos = diff.getNano();
            return seconds / SECONDS_PER_DAY + nanos / NANOS_PER_DAY;
        } catch (final ArithmeticException ex) {
            final double secDelta =
                    (double) later.getEpochSecond() - (double) earlier.getEpochSecond();
            if (!isValidPositiveFinite(secDelta)) {
                return 0.0;
            }
            return secDelta / SECONDS_PER_DAY;
        }
    }

    static boolean isValidPositiveFinite(final double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value) && value > 0.0;
    }

    static boolean isValidNonNegativeFinite(final double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value) && value >= 0.0;
    }
}
