package org.schabi.newpipe.info_list.intelligence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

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

public class FluxIntelligenceEngineTest {
    private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

    @Test
    public void searchIntentNormalizesFiltersStopWordsDecaysAndHandlesOverflow() {
        final FluxSearchIntentEngine engine = new FluxSearchIntentEngine();

        assertEquals("android kotlin recyclerview",
                engine.normalizeQuery("  Android, Kotlin & RecyclerView!!!  "));
        assertEquals(Arrays.asList("build", "recyclerview", "android", "kotlin"),
                engine.extractMeaningfulTerms(
                        "How to build a RecyclerView in Android & Kotlin?"));

        assertEquals("", engine.normalizeQuery(null));
        assertTrue(engine.extractMeaningfulTerms(null).isEmpty());
        assertTrue(engine.extractMeaningfulTerms("   ").isEmpty());

        final double overflowDecay = engine.computeRecencyDecay(Instant.MIN, Instant.MAX);
        assertFalse(Double.isNaN(overflowDecay));
        assertFalse(Double.isInfinite(overflowDecay));
        assertTrue(overflowDecay >= 0.05 && overflowDecay <= 1.0);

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
        assertTrue(engine.computeWeightedTerms(
                true, Collections.emptyList(), NOW).isEmpty());
    }

    @Test
    public void topicConnectorExtractsNgramsClustersAndDampensUploaderLinks() {
        final FluxTopicConnector connector = new FluxTopicConnector();

        assertEquals(Arrays.asList("rust", "async", "tokio", "guide"),
                connector.extractUnigrams("Rust Async & Tokio Guide"));
        assertEquals(Arrays.asList("rust async", "async tokio", "tokio guide"),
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
    public void interestProfileValidatesInputsAndSupportsRebuild() {
        final FluxInterestProfile empty = FluxInterestProfile.empty(NOW);
        assertTrue(empty.isEmpty());
        assertEquals(NOW, empty.getGeneratedAt());

        final Map<String, Double> dirtyScores = new LinkedHashMap<>();
        dirtyScores.put("validterm", 0.75);
        dirtyScores.put("nanterm", Double.NaN);
        dirtyScores.put("infterm", Double.POSITIVE_INFINITY);
        dirtyScores.put("negterm", -0.4);
        dirtyScores.put("", 0.9);
        dirtyScores.put(null, 0.9);

        final FluxInterestProfile direct = new FluxInterestProfile(
                NOW, dirtyScores, null, dirtyScores, Arrays.asList("s1", " ", null, "s1"));
        assertEquals(1, direct.getTopInterestTerms().size());
        assertEquals(0.75, direct.getTopInterestTerms().get("validterm"), 1e-6);
        assertEquals(1, direct.getChannelAffinity().size());
        assertEquals(Collections.singletonList("s1"), direct.getSeedVideoIdentifiers());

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
    public void relevanceScorerHandlesUnknownDurationNormalizedKeysAndBigrams() {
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
                                "Kotlin Guide", "Dev-Hub!", 1.0, null)),
                Collections.singletonMap("https://youtube.com/channel/UC_123", 1.0),
                Collections.singletonList("v0")
        );

        final FluxRelevanceScorer.CandidateSignals knownDuration =
                new FluxRelevanceScorer.CandidateSignals(
                        "Kotlin Guide", "Dev-Hub!", "https://youtube.com/channel/UC_123",
                        600L, NOW, true, 0, 0);
        final FluxRelevanceScorer.CandidateSignals unknownDuration =
                new FluxRelevanceScorer.CandidateSignals(
                        "Kotlin Guide", "Dev-Hub!", "https://youtube.com/channel/UC_123",
                        0L, NOW, true, 0, 0);
        final FluxRelevanceScorer.CandidateSignals abandonedOnce =
                new FluxRelevanceScorer.CandidateSignals(
                        "Kotlin Guide", "Dev-Hub!", "https://youtube.com/channel/UC_123",
                        600L, NOW, true, 0, 1);
        final FluxRelevanceScorer.CandidateSignals missingMeta =
                new FluxRelevanceScorer.CandidateSignals(
                        null, null, null, 0L, null, false, 0, 0);

        assertEquals(1.0, scorer.scoreChannel(knownDuration, profile), 1e-6);

        final double knownScore = scorer.score(knownDuration, profile, NOW);
        final double unknownScore = scorer.score(unknownDuration, profile, NOW);
        final double abandonedScore = scorer.score(abandonedOnce, profile, NOW);
        final double missingScore = scorer.score(missingMeta, profile, NOW);

        assertEquals(knownScore, unknownScore, 1e-6);
        assertTrue(abandonedScore < knownScore);
        assertEquals(FluxRelevanceScorer.ABANDONED_WATCH_WEAK_PENALTY,
                abandonedScore / knownScore, 1e-4);
        assertEquals(0.025, missingScore, 1e-6);
        assertFalse(Double.isNaN(missingScore));
        assertFalse(Double.isInfinite(missingScore));

        final FluxInterestProfile bigramOnlyProfile = new FluxInterestProfile(
                NOW,
                Collections.singletonMap("rust async", 1.0),
                Collections.emptyList(),
                Collections.emptyMap(),
                Collections.emptyList()
        );
        final FluxRelevanceScorer.CandidateSignals bigramCandidate =
                new FluxRelevanceScorer.CandidateSignals(
                        "Rust Async Patterns", "Other", "other", 300L, NOW, false, 0, 0);
        assertTrue(scorer.scoreTopic(bigramCandidate, bigramOnlyProfile) > 0.0);
    }

    @Test
    public void rankerDeduplicatesExcludesEnforcesDiversityExploresAndFallsBack() {
        final FluxRecommendationRanker ranker = new FluxRecommendationRanker();
        assertEquals(0, ranker.computeExplorationQuota(10, 3));
        assertEquals(1, ranker.computeExplorationQuota(6, 6));
        assertEquals(2, ranker.computeExplorationQuota(10, 10));
        assertEquals(2, ranker.computeExplorationQuota(12, 12));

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

        final List<FluxRecommendationRanker.RankedCandidate<String>> candidates =
                new ArrayList<>();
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
        candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                "Finished-Vid",
                0,
                "https://example.com/finished",
                "chanb",
                true,
                new FluxRelevanceScorer.CandidateSignals(
                        "Android Finished", "ChanB", "chanb", 300L, NOW, false, 0, 0)
        ));
        candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                "CW-Vid",
                0,
                "https://example.com/cw",
                "chanc",
                false,
                new FluxRelevanceScorer.CandidateSignals(
                        "Android CW", "ChanC", "chanc", 300L, NOW, false, 0, 0)
        ));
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
                assertTrue(consecutiveChanA
                        <= FluxRecommendationRanker.MAX_CONSECUTIVE_PER_CHANNEL);
            } else {
                consecutiveChanA = 0;
            }
        }
        assertTrue(chanACount <= FluxRecommendationRanker.MAX_PER_CHANNEL_PER_PAGE);

        final List<String> kioskDefaults = Arrays.asList("Kiosk-1", "Kiosk-2", "Kiosk-3");
        final List<String> fallbackResult = ranker.rankOrFallback(
                Collections.emptyList(),
                kioskDefaults, cwKeys, FluxInterestProfile.empty(NOW), NOW, 10);
        assertEquals(kioskDefaults, fallbackResult);
    }

    @Test
    public void rankerIncludesExplorationCandidatesForPageSizesFourThroughNine() {
        final FluxRecommendationRanker ranker = new FluxRecommendationRanker();
        final FluxInterestProfile profile = FluxInterestProfile.rebuild(
                NOW,
                new FluxSearchIntentEngine(),
                new FluxTopicConnector(),
                true,
                Collections.singletonList(
                        new FluxSearchIntentEngine.SearchSignal("kotlin", NOW, 1.0)),
                Collections.singletonList(
                        new FluxTopicConnector.EngagedVideoSignal(
                                "Kotlin Guide", "Chan0", 1.0, null)),
                Collections.singletonMap("chan0", 1.0),
                Collections.singletonList("seed0")
        );

        final List<FluxRecommendationRanker.RankedCandidate<String>> candidates =
                new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            final String ch = "chan" + i;
            candidates.add(new FluxRecommendationRanker.RankedCandidate<>(
                    "Vid-" + i,
                    0,
                    "https://example.com/v" + i,
                    ch,
                    false,
                    new FluxRelevanceScorer.CandidateSignals(
                            i < 4 ? "Kotlin Guide " + i : "Other Topic " + i,
                            ch, ch, 300L, NOW.minus(Duration.ofDays(i)), i == 0, i, 0)
            ));
        }

        for (int pageSize = 4; pageSize <= 9; pageSize++) {
            final int expectedQuota = ranker.computeExplorationQuota(candidates.size(), pageSize);
            final List<FluxRecommendationRanker.RankedCandidate<String>> ranked =
                    ranker.rankCandidates(
                            candidates, Collections.emptySet(), profile, NOW, pageSize);

            assertEquals(pageSize, ranked.size());
            assertFalse(ranked.get(0).isExplorationItem());

            int explorationCount = 0;
            for (final FluxRecommendationRanker.RankedCandidate<String> entry : ranked) {
                if (entry.isExplorationItem()) {
                    explorationCount++;
                }
            }
            assertEquals(expectedQuota, explorationCount);
        }
    }
}
