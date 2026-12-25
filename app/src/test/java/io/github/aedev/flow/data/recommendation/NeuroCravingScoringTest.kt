/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.NeuroEval.video
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark.watch
import kotlinx.coroutines.runBlocking
import org.junit.Test

class NeuroCravingScoringTest {
    private val now = 1_700_000_000_000L

    @Test
    fun `calculateCravingBoost is zero when activeCravingTopic is null or cravingIntensity is zero`() {
        val vector = ContentVector(topics = mapOf("science" to 0.8))
        val noTopicIntent = SessionIntent(activeCravingTopic = null, cravingIntensity = 0.8f)
        val zeroIntensityIntent = SessionIntent(activeCravingTopic = "science", cravingIntensity = 0.0f)

        assertThat(NeuroScoring.calculateCravingBoost(vector, noTopicIntent)).isEqualTo(0.0)
        assertThat(NeuroScoring.calculateCravingBoost(vector, zeroIntensityIntent)).isEqualTo(0.0)
    }

    @Test
    fun `calculateCravingBoost scales with candidate topic match and cravingIntensity`() {
        val vector = ContentVector(topics = mapOf("science" to 0.8))
        val midIntent = SessionIntent(activeCravingTopic = "science", cravingIntensity = 0.5f)
        val maxIntent = SessionIntent(activeCravingTopic = "science", cravingIntensity = 1.0f)

        val midBoost = NeuroScoring.calculateCravingBoost(vector, midIntent)
        val maxBoost = NeuroScoring.calculateCravingBoost(vector, maxIntent)

        assertThat(midBoost).isGreaterThan(0.0)
        assertThat(maxBoost).isGreaterThan(midBoost)
        assertThat(maxBoost).isAtMost(NeuroScoring.CRAVING_BOOST_MAX)
    }

    @Test
    fun `calculateCravingBoost is suppressed when video matches active rejectionPatterns`() {
        val vector = ContentVector(topics = mapOf("gaming" to 0.9))
        val intent = SessionIntent(activeCravingTopic = "gaming", cravingIntensity = 1.0f)
        val rejections = mapOf("gaming" to RejectionSignal(count = 5, lastRejectedAt = now))

        val boost = NeuroScoring.calculateCravingBoost(vector, intent, rejections, now)
        assertThat(boost).isEqualTo(0.0)
    }

    @Test
    fun `calculateFreshness applies relaxed decay rate for activeCravingTopic`() {
        val v = video("c1", title = "science video")
        val vector = ContentVector(topics = mapOf("science" to 0.9))
        val sessionTopics = listOf("science", "science", "science", "science") // 4 repeats

        val normalFreshness =
            NeuroScoring.calculateFreshness(
                video = v,
                videoVector = vector,
                personalityScore = 0.5,
                sessionTopics = sessionTopics,
                sessionVideoCount = 4,
                impressionEntry = null,
                now = now,
                sessionIntent = SessionIntent(),
            )

        val cravingFreshness =
            NeuroScoring.calculateFreshness(
                video = v,
                videoVector = vector,
                personalityScore = 0.5,
                sessionTopics = sessionTopics,
                sessionVideoCount = 4,
                impressionEntry = null,
                now = now,
                sessionIntent = SessionIntent(activeCravingTopic = "science", cravingIntensity = 1.0f),
            )

        assertThat(cravingFreshness).isGreaterThan(normalFreshness)
    }

    @Test
    fun `hasActiveTopicRejection correctly detects rejected topics`() {
        val rejections = mapOf("phonk" to RejectionSignal(count = 2, lastRejectedAt = now))

        assertThat(NeuroScoring.hasActiveTopicRejection("phonk", rejections, now)).isTrue()
        assertThat(NeuroScoring.hasActiveTopicRejection("phonk mix", rejections, now)).isTrue()
        assertThat(NeuroScoring.hasActiveTopicRejection("classical music", rejections, now)).isFalse()
    }

    @Test
    fun `craving boost matches whole tokens without substring false positives`() {
        val intent = SessionIntent(activeCravingTopic = "art", cravingIntensity = 1.0f)
        val exactMatch = ContentVector(topics = mapOf("art" to 0.8))
        val multiWordMatch = ContentVector(topics = mapOf("digital art" to 0.8))
        val falseSubstring = ContentVector(topics = mapOf("cartoon" to 0.9, "party" to 0.9, "startup" to 0.9))

        assertThat(NeuroScoring.calculateCravingBoost(exactMatch, intent)).isGreaterThan(0.0)
        assertThat(NeuroScoring.calculateCravingBoost(multiWordMatch, intent)).isGreaterThan(0.0)
        assertThat(NeuroScoring.calculateCravingBoost(falseSubstring, intent)).isEqualTo(0.0)
        assertThat(NeuroScoring.calculateTopicStoppingBoost(falseSubstring, intent)).isEqualTo(0.0)
    }

    @Test
    fun `shortsVector retains topics after watching a Short and increments adaptationVersion`() =
        runBlocking {
            val engine = NeuroLearningBenchmark.engine()
            val beforeVersion = FlowNeuroEngine.adaptationVersion.value
            val shortVideo =
                video(
                    id = "short-origami-1",
                    title = "Origami dragon folding tutorial",
                    channelName = "Paper Craft Studio",
                ).copy(isShort = true, duration = 35)

            engine.watch(shortVideo, 0.9f)
            engine.onVideoInteraction(shortVideo.copy(id = "short-origami-2"), InteractionType.LIKED)

            val shortsTopics = engine.getBrainSnapshot().shortsVector.topics
            assertThat(shortsTopics.keys.any { "origami" in it }).isTrue()
            assertThat(shortsTopics.values.maxOrNull() ?: 0.0).isGreaterThan(0.05)
            assertThat(FlowNeuroEngine.adaptationVersion.value).isGreaterThan(beforeVersion)
            engine.shutdown()
        }

    @Test
    fun `session craving activates on two consecutive watches or like and clears on resetSession`() =
        runBlocking {
            val engine = NeuroLearningBenchmark.engine()
            engine.watch(NeuroLearningBenchmark.cooking(0), 0.9f)
            engine.watch(NeuroLearningBenchmark.comedy(0), 0.9f)
            engine.watch(NeuroLearningBenchmark.guitar(0), 0.9f)
            engine.watch(NeuroLearningBenchmark.guitar(1), 0.9f)

            val consecutiveIntent = engine.getSessionIntent()
            assertThat(consecutiveIntent.activeCravingTopic).isNotNull()
            assertThat(consecutiveIntent.cravingIntensity).isAtLeast(0.55f)

            engine.resetSession()
            val clearedIntent = engine.getSessionIntent()
            assertThat(clearedIntent.activeCravingTopic).isNull()
            assertThat(clearedIntent.cravingIntensity).isEqualTo(0.0f)

            engine.onVideoInteraction(NeuroLearningBenchmark.tech(0), InteractionType.LIKED)
            val likedIntent = engine.getSessionIntent()
            assertThat(likedIntent.activeCravingTopic).isNotNull()
            assertThat(likedIntent.cravingIntensity).isAtLeast(0.8f)

            engine.resetSession()
            assertThat(engine.getSessionIntent().activeCravingTopic).isNull()
            engine.shutdown()
        }
}
