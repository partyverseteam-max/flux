package org.schabi.newpipe.info_list.intelligence;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class FluxIntelligenceEngineTest {
    private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

    @Test
    public void searchIntentNormalizesFiltersStopWordsAndDecays() {
        final FluxSearchIntentEngine engine = new FluxSearchIntentEngine();

        assertEquals("android kotlin recyclerview",
                engine.normalizeQuery("  Android, Kotlin & RecyclerView!!!  "));
        assertEquals(Arrays.asList("android", "kotlin", "recyclerview"),
                engine.extractMeaningfulTerms("How to build a RecyclerView in Android & Kotlin?"));

        assertEquals("", engine.normalizeQuery(null));
        assertTrue(engine.extractMeaningfulTerms(null).isEmpty());
        assertTrue(engine.extractMeaningfulTerms("   ").isEmpty());

        final List<FluxSearchIntentEngine.SearchSignal> signals = Arrays.asList(
                new FluxSearchIntentEngine.SearchSignal("kotlin coroutines", NOW, 1.0),
                new FluxSearchIntentEngine.SearchSignal("kotlin coroutines",
                        NOW.minus(Duration.ofDays(21)), 1.0),
                new FluxSearchIntentEngine.SearchSignal(null, NOW, 1.0),
                new FluxSearchIntentEngine.SearchSignal("kotlin coroutines", null, 1.0)
        );

        final Map<String, Double> enabledWeights =
                engine.computeWeightedTerms(true, signals, NOW);
        assertFalse(enabledWeights.isEmpty());
        assertTrue(enabledWeights.containsKey("kotlin"));
        assertEquals(1.0, enabledWeights.get("kotlin"), 1e-6);

        assertTrue(engine.computeWeightedTerms(false, signals, NOW).isEmpty());
        assertTrue(engine.computeWeightedTerms(true, Collections.emptyList(), NOW).isEmpty());
    }

    @Test
    public void topicConnectorExtractsNgramsClustersAndHandlesEdgeCases() {
        final FluxTopicConnector connector = new FluxTopicConnector();

        assertEquals(Arrays.asList("rust", "async", "tokio"),
                connector.extractUnigrams("Rust Async & Tokio Guide"));
        assertEquals(Arrays.asList("rust async", "async tokio"),
                connector.extractBigrams("Rust Async & Tokio Guide"));
        assertTrue(connector.extractBigrams("Single").isEmpty());
        assertTrue(connector.extractUnigrams("").isEmpty());
        assertTrue(connector.extractUnigrams(null).isEmpty());

        final List<FluxTopicConnector.EngagedVideoSignal> videos = Arrays.asList(
                new FluxTopicConnector.EngagedVideoSignal(
                        "Rust Async Tokio Tutorial", "SystemsLab", 0.9, null),
                new FluxTopicConnector.EngagedVideoSignal(
                        "Rust Async Tokio Tutorial", "SystemsLab", 0.9, null),
                new FluxTopicConnector.EngagedVideoSignal(
                        "", "SystemsLab", 0.5, null),
                new FluxTopicConnector.EngagedVideoSignal(
                        null, null, 0.5, Collections.singletonList("Programming"))
        );

        final Map<String, Double> topics = connector.buildTopicWeights(
                Collections.singletonMap("rust", 0.8), videos);
        assertTrue(topics.containsKey("rust"));
        assertTrue(topics.containsKey("rust async"));
        assertEquals(1.0, topics.get("rust"), 1e-6);

        final List<FluxTopicConnector.TopicCluster> clusters =
                connector.buildTopicClusters(Collections.singletonMap("rust", 0.8), videos, 4);
        assertFalse(clusters.isEmpty());
        assertEquals("rust", clusters.get(0).getAnchorTerm());
    }

    @Test
    public void interestProfileSupportsEmptyRebuildAffinityAndDeduplication() {
        final FluxInterestProfile empty = FluxInterestProfile.empty(NOW);
        assertTrue(empty.isEmpty());
        assertEquals(NOW, empty.getGeneratedAt());

        final Map<String, Double> rawChannels = new LinkedHashMap<>();
        rawChannels.put("TechChannel", 4.0);
        rawChannels.put("techchannel", 10.0);
        rawChannels.put("OtherChannel", 5.0);

        final FluxInterestProfile rebuilt = FluxInterestProfile.rebuild(
                NOW,
                new FluxSearchIntentEngine(),
                new FluxTopicConnector(),
                true,
                Collections.singletonList(
                        new FluxSearchIntentEngine.SearchSignal("kotlin flow", NOW, 1.0)),
                Collections.singletonList(
                        new FluxTopicConnector.EngagedVideoSignal(
                                "Kotlin Flow Deep Dive", "TechChannel", 0.8, null)),
                rawChannels,
                Arrays.asList("seed-1", "seed-1", "seed-2", "", null)
        );

        assertFalse(rebuilt.isEmpty());
        assertEquals(2, rebuilt.getSeedVideoIdentifiers().size());
        assertEquals(1.0, rebuilt.getChannelAffinity().get("techchannel"), 1e-6);
        assertEquals(0.5, rebuilt.getChannelAffinity().get("otherchannel"), 1e-6);
    }

    @Test
    public void relevanceScorerCalculatesWeightsSafelyAndAppliesWeakAbandonPenalty() {
        final FluxRelevanceScorer scorer = new FluxRelevanceScorer();

        assertEquals(0.35, scorer.getChannelWeight(), 1e-6);
        assertEquals(0.30, scorer.getTopicWeight(), 1e-6);
        assertEquals(0.25, scorer.getRelatedWeight(), 1e-6);
        assertEquals(0.10, scorer.getFreshnessWeight(), 1e-6);

        final FluxInterestProfile profile = FluxInterestProfile.rebuild(
                NOW,
                new FluxSearchIntentEngine(),
                new FluxTopicConnector(),
                true,
                Collections.singletonList(
                        new FluxSearchIntentEngine.SearchSignal("kotlin", NOW, 1.0)),
                Collections.singletonList(
                        new FluxTopicConnector.EngagedVideoSignal(
                                "Kotlin Guide", "DevHub", 1.0, null)),
                Collections.singletonMap("devhub", 1.0),
                Collections.singletonList("v0")
        );

        final FluxRelevanceScorer.CandidateSignals clean = new FluxRelevanceScorer.CandidateSignals(
                "Kotlin Guide", "DevHub", "devhub", 600L, NOW, true, 0, 0);
        final FluxRelevanceScorer.CandidateSignals abandonedOnce =
                new FluxRelevanceScorer.CandidateSignals(
                        "Kotlin Guide", "DevHub", "devhub", 600L, NOW, true, 0, 1);
        final FluxRelevanceScorer.CandidateSignals zeroDurationAndMissingMeta =
                new FluxRelevanceScorer.CandidateSignals(
                        null, null, null, 0L, null, false, 0, 0);

        final double cleanScore = scorer.score(clean, profile, NOW);
        final double abandonedScore = scorer.score(abandonedOnce, profile, NOW);
        final double missingScore = scorer.score(zeroDurationAndMissingMeta, profile, NOW);

        assertTrue(cleanScore > 0.0 && cleanScore <= 1.0);
        assertTrue(abandonedScore < cleanScore);
        assertEquals(FluxRelevanceScorer.ABANDONED_WATCH_WEAK_PENALTY,
                abandonedScore / cleanScore, 1e-4);
        assertEquals(0.0, missingScore, 1e-6);
        assertFalse(Double.isNaN(missingScore));
        assertFalse(Double.isInfinite(missingScore));
    }

    @Test
    public void rankerDeduplicatesExcludesEnforcesDiversityExploresAndFallsBack() {
        final FluxRecommendationRanker ranker = new FluxRecommendationRanker();
        final FluxInterestProfile profile = FluxInterestProfile.rebuild(
                NOW,
                new FluxSearchIntentEngine(),
                new FluxTopicConnector(),
                true,
                Collections.singletonList(
                        new FluxSearchIntentEngine.SearchSignal("android", NOW, 1.0)),
                Collections.singletonList(
                        new FluxTopicConnector.EngagedVideoSignal(
                                "Android Architecture", "ChanA", 1.0, null)),
                Collections.singletonMap("chana", 1.0),
                Collections.singletonList("s1")
        );

        final List<FluxRecommendationRanker.RankedCandidate<String>> candidates = new ArrayList<>();
        // 5 items from ChanA (should cap at 3 per page and max 2 consecutive)
        for (int i = 1; i <= 5; i++) {
            candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                    "ChanA-Vid-" + i,
                    0,
                    "https://example.com/a" + i,
                    "chana",
                    false,
                    new FluxRelevanceScorer.CandidateSignals(
                            "Android Architecture Part " + i,
                            "ChanA", "chana", 300L, NOW, false, 0, 0)
            ));
        }
        // Duplicate of ChanA-Vid-1
        candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                "ChanA-Vid-1-Dup",
                0,
                "https://example.com/a1",
                "chana",
                false,
                new FluxRelevanceScorer.CandidateSignals(
                        "Android Architecture Part 1",
                        "ChanA", "chana", 300L, NOW, false, 0, 0)
        ));
        // Completed video (excluded)
        candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                "Finished-Vid",
                0,
                "https://example.com/finished",
                "chanb",
                true,
                new FluxRelevanceScorer.CandidateSignals(
                        "Android Finished", "ChanB", "chanb", 300L, NOW, false, 0, 0)
        ));
        // Continue Watching video (excluded)
        candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                "CW-Vid",
                0,
                "https://example.com/cw",
                "chanc",
                false,
                new FluxRelevanceScorer.CandidateSignals(
                        "Android CW", "ChanC", "chanc", 300L, NOW, false, 0, 0)
        ));
        // Additional distinct channels for diversity & exploration
        final String[] otherChannels = {"chanb", "chanc", "chand", "chane", "chanf"};
        for (int i = 0; i < otherChannels.length; i++) {
            final String ch = otherChannels[i];
            candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                    ch + "-Vid",
                    0,
                    "https://example.com/" + ch,
                    ch,
                    false,
                    new FluxRelevanceScorer.CandidateSignals(
                            "Topic " + ch, ch, ch, 420L, NOW.minus(Duration.ofDays(i)),
                            i == 0, i, 0)
            ));
        }

        final Set<String> cwKeys = new HashSet<>(Collections.singletonList(
                FluxRecommendationRanker.buildDeduplicationKey(0, "https://example.com/cw")));

        final List<FluxRecommendationRanker.RankedCandidate<String>> rankedA =
                ranker.rankCandidates(candidates, cwKeys, profile, NOW, 8);
        final List<FluxRecommendationRanker.RankedCandidate<String>> rankedB =
                ranker.rankCandidates(candidates, cwKeys, profile, NOW, 8);

        assertNotNull(rankedA);
        assertFalse(rankedA.isEmpty());
        // Deterministic ordering
        assertEquals(rankedA.size(), rankedB.size());
        for (int i = 0; i < rankedA.size(); i++) {
            assertEquals(rankedA.get(i).getItem(), rankedB.get(i).getItem());
        }

        int chanACount = 0;
        int consecutiveChanA = 0;
        for (final FluxRecommendationRanker.RankedCandidate<String> entry : rankedA) {
            assertFalse("Finished-Vid".equals(entry.getItem()));
            assertFalse("CW-Vid".equals(entry.getItem()));
            assertFalse(entry.getItem().endsWith("-Dup"));
            if ("chana".equals(entry.getChannelKey())) {
                chanACount++;
                consecutiveChanA++;
                assertTrue(consecutiveChanA <= FluxRecommendationRanker.MAX_CONSECUTIVE_PER_CHANNEL);
            } else {
                consecutiveChanA = 0;
            }
        }
        assertTrue(chanACount <= FluxRecommendationRanker.MAX_PER_CHANNEL_PER_PAGE);

        // Cold-start / empty candidate fallback to Kiosk list in original order
        final List<String> kioskDefaults = Arrays.asList("Kiosk-1", "Kiosk-2", "Kiosk-3");
        final List<String> fallbackResult = ranker.rankOrFallback(
                Collections.emptyList(), kioskDefaults, cwKeys,
                FluxInterestProfile.empty(NOW), NOW, 10);
        assertEquals(kioskDefaults, fallbackResult);
    }
}
