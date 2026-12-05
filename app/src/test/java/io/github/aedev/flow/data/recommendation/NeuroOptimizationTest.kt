package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.NeuroEval.video
import org.junit.Test

class NeuroOptimizationTest {
    private val now = 1_700_000_000_000L
    private val tokenizer = NeuroTokenizer()
    private val discovery = NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, tokenizer)

    @Test
    fun `blocked short word does not falsely block unrelated longer preferred topic`() {
        val brain =
            UserBrain(
                totalInteractions = 120,
                preferredTopics = setOf("startup", "art"),
                blockedTopics = setOf("art"),
            )

        val queries = discovery.generateQueries(brain, now = now) { FlowPersona.EXPLORER }
        val queryTexts = queries.map { it.query.lowercase() }

        assertThat(queryTexts.any { it.contains("startup") }).isTrue()
        assertThat(queryTexts.none { it == "art" || it.startsWith("art ") }).isTrue()
    }

    @Test
    fun `channel queries strip domain colons instead of emitting literal colons`() {
        val brain =
            UserBrain(
                totalInteractions = 120,
                globalVector = ContentVector(topics = mapOf("rust:programming" to 0.7, "systems" to 0.6)),
                channelScores = mapOf("UC_rust" to 0.9),
                channelTopicProfiles =
                    mapOf(
                        "UC_rust" to mapOf("rust:programming" to 0.8, "systems" to 0.6),
                    ),
                topicEvidence =
                    mapOf(
                        "rust" to TopicEvidence(positiveSignals = 3),
                        "systems" to TopicEvidence(positiveSignals = 3),
                    ),
            )

        val queries = discovery.generateQueries(brain, now = now) { FlowPersona.EXPLORER }
        assertThat(queries.all { ':' !in it.query }).isTrue()
    }

    @Test
    fun `applySmartDiversity separates channels and preserves top valid candidates`() {
        val candidates =
            mutableListOf(
                ScoredVideo(
                    video("a1", title = "Kotlin Coroutines Guide", channelId = "UC_a"),
                    0.95,
                    ContentVector(topics = mapOf("kotlin" to 0.9)),
                ),
                ScoredVideo(
                    video("a2", title = "Kotlin Flow Deep Dive", channelId = "UC_a"),
                    0.92,
                    ContentVector(topics = mapOf("kotlin" to 0.9)),
                ),
                ScoredVideo(
                    video("b1", title = "Rust Ownership Explained", channelId = "UC_b"),
                    0.88,
                    ContentVector(topics = mapOf("rust" to 0.9)),
                ),
                ScoredVideo(
                    video("c1", title = "Linux Kernel Internals", channelId = "UC_c"),
                    0.85,
                    ContentVector(topics = mapOf("linux" to 0.9)),
                ),
            )

        val result = NeuroScoring.applySmartDiversity(candidates, tokenizer)

        assertThat(result.map { it.id }).containsExactly("a1", "b1", "c1", "a2").inOrder()
    }
}
