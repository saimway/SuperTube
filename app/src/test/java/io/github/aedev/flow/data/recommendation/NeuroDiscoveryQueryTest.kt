/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** What discovery sends to YouTube (#907). */
class NeuroDiscoveryQueryTest {
    private val discovery = NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, NeuroTokenizer())

    @Test
    fun `a domain tag never reaches the search text`() {
        assertThat(discovery.sanitizeQuery("metal:music live set")).isEqualTo("metal live set")
    }

    @Test
    fun `exploration searches a subject, never a verb or a word that needs a qualifier`() {
        val tokenizer = NeuroTokenizer()
        val endgame = tokenizer.keysOf("endgame").single()
        val claudeCode = tokenizer.keysOf("claude code").single()
        val brain =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("ai" to 0.4)),
                topicAffinities =
                    mapOf(
                        "ai|build" to 0.3,
                        "ai|test" to 0.3,
                        NeuroScoring.makeAffinityKey("ai", claudeCode) to 0.3,
                        NeuroScoring.makeAffinityKey("ai", endgame) to 0.3,
                    ),
            )

        val queries = discovery.explorationQueries(brain, 6).map { it.lowercase() }

        assertThat(queries.none { it == "build" || it.startsWith("build ") || it == "test" || it.startsWith("test ") }).isTrue()
        assertThat(queries.any { claudeCode in it }).isTrue()
        assertThat(queries.any { endgame in it }).isTrue()
    }

    @Test
    fun `every confidence falls in a tier`() {
        val tiers = listOf(0.0, 0.39, 0.4, 0.55 + 0.09 + 0.05, 0.69, 0.7, 1.0).map(discovery::confidenceTier)

        assertThat(tiers).containsExactly(2, 2, 1, 1, 1, 0, 0).inOrder()
    }

    @Test
    fun `a word met mostly inside a phrase is searched as the phrase`() {
        val brain =
            UserBrain(
                globalVector =
                    ContentVector(
                        topics =
                            mapOf(
                                "elit" to 0.084,
                                "elit gen" to 0.086,
                                "pixel" to 0.2,
                                "pixel camera" to 0.05,
                            ),
                    ),
            )

        assertThat(discovery.enclosingPhrase("elit", brain)).isEqualTo("elit gen")
        assertThat(discovery.enclosingPhrase("pixel", brain)).isNull()
    }

    @Test
    fun `sanitizeQuery keeps year for trending queries only when allowYear is true`() {
        assertThat(discovery.sanitizeQuery("ai news 2026", allowYear = true)).isEqualTo("ai news 2026")
        assertThat(discovery.sanitizeQuery("ai news 2026", allowYear = false)).isEqualTo("ai news")
    }

    @Test
    fun `shorts discovery omits long-form format queries`() {
        val brain =
            UserBrain(
                totalInteractions = 100,
                globalVector = ContentVector(topics = mapOf("cooking" to 0.8, "guitar" to 0.7)),
                shortsVector = ContentVector(topics = mapOf("origami" to 0.9)),
            )

        val shortsQueries =
            discovery.generateQueries(brain, forShorts = true) {
                FlowPersona.EXPLORER
            }

        assertThat(shortsQueries.none { it.strategy == QueryStrategy.FORMAT_DRIVEN }).isTrue()
    }

    @Test
    fun `shorts discovery emits queries for newly emerging shortsVector topics above 0_05`() {
        val brain =
            UserBrain(
                totalInteractions = 40,
                globalVector = ContentVector(topics = mapOf("cooking" to 0.8)),
                shortsVector = ContentVector(topics = mapOf("woodworking" to 0.06)),
            )

        val shortsQueries =
            discovery.generateQueries(brain, forShorts = true) {
                FlowPersona.EXPLORER
            }

        assertThat(shortsQueries.any { "woodworking" in it.query.lowercase() }).isTrue()
    }

    @Test
    fun `recent interest discovery emits confirmed recentVector topics without leaking unconfirmed traces`() {
        val confirmed = TopicEvidence(positiveSignals = 2, positiveScore = 1.4, watchSignals = 1, firstSeenAt = 1L, lastSeenAt = 1L)
        val unconfirmed = TopicEvidence(positiveSignals = 1, positiveScore = 0.2, watchSignals = 0, firstSeenAt = 1L, lastSeenAt = 1L)
        val brain =
            UserBrain(
                totalInteractions = 80,
                globalVector = ContentVector(topics = mapOf("cooking" to 0.8)),
                recentVector = ContentVector(topics = mapOf("sourdough bread" to 0.35, "randomtrace" to 0.20)),
                topicEvidence = mapOf("sourdough bread" to confirmed, "randomtrace" to unconfirmed),
            )

        val queries =
            discovery.generateQueries(brain, forShorts = false) {
                FlowPersona.INITIATE
            }

        assertThat(queries.any { "sourdough" in it.query.lowercase() }).isTrue()
        assertThat(queries.none { "randomtrace" in it.query.lowercase() }).isTrue()
    }

    @Test
    fun `trending fresh queries include current year and never hardcode stale 2025 when currentYear is 2027 or later`() {
        val currentYear =
            java.time.Year
                .now()
                .value
        val brain =
            UserBrain(
                totalInteractions = 100,
                globalVector = ContentVector(topics = mapOf("robotics" to 0.9, "astronomy" to 0.8)),
                topicEvidence =
                    mapOf(
                        "robotics" to TopicEvidence(positiveSignals = 5, positiveScore = 4.0, watchSignals = 5),
                        "astronomy" to TopicEvidence(positiveSignals = 5, positiveScore = 4.0, watchSignals = 5),
                    ),
            )

        val generated =
            (0 until 10).flatMap {
                discovery.generateQueries(brain, forShorts = false) { FlowPersona.EXPLORER }
            }
        val trending = generated.filter { it.strategy == QueryStrategy.TRENDING }

        assertThat(trending).isNotEmpty()
        assertThat(trending.any { currentYear.toString() in it.query }).isTrue()
        if (currentYear >= 2027) {
            assertThat(trending.none { "2025" in it.query }).isTrue()
        }
    }
}
