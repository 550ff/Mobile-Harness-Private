package com.jarves.mh.training

import com.jarves.mh.model.AiPersonaChat
import com.jarves.mh.model.LearnedRule
import com.jarves.mh.model.RuleCategory
import com.jarves.mh.model.StyleProfile
import com.jarves.mh.model.TrainingExample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfTrainingEngineTest {

    @Test
    fun startsAtBlankSlateLevelOne() {
        val evo = SelfTrainingEngine.computeEvolution(StyleProfile(), ruleCount = 0, exampleCount = 0)
        assertEquals(1, evo.level)
        assertEquals("Blank Slate", evo.title)
        assertEquals(0, evo.xp)
    }

    @Test
    fun autoExtractsRoutineAndStyleFromNaturalChat() {
        val outcome = SelfTrainingEngine.observeUserMessage(
            message = "Bro remember that my routine is wake up at 6 AM and study Physics first",
            chatId = "chat-1",
            currentStyle = StyleProfile(),
            existingRules = emptyList(),
        )

        assertTrue(outcome.updatedStyle.casualScore > 0.5f)
        assertTrue(outcome.newRules.isNotEmpty())
        assertNotNull(outcome.summaryBadge)
    }

    @Test
    fun deduplicatesRepeatedRulesAndReinforcesConfidence() {
        val existing = listOf(
            LearnedRule(
                id = "r1",
                chatId = "chat-1",
                category = RuleCategory.PROCEDURE,
                content = "Routine: wake up at 6 AM and study Physics",
            ),
        )
        val outcome = SelfTrainingEngine.observeUserMessage(
            message = "My routine is wake up at 6 AM and study Physics",
            chatId = "chat-1",
            currentStyle = StyleProfile(totalUserTurns = 3),
            existingRules = existing,
        )

        assertTrue(outcome.newRules.isEmpty())
        assertTrue("r1" in outcome.reinforcedRuleIds)
    }

    @Test
    fun selectsMostRelevantTrainedExamples() {
        val examples = listOf(
            TrainingExample(id = "e1", chatId = "c1", userPrompt = "plan my gym workout", idealResponse = "Push/Pull 2 days"),
            TrainingExample(id = "e2", chatId = "c1", userPrompt = "summarize physics thermal chapter", idealResponse = "3 crisp bullets"),
            TrainingExample(id = "e3", chatId = "other", userPrompt = "physics thermal laws", idealResponse = "Other chat"),
        )
        val picked = SelfTrainingEngine.selectRelevantExamples(
            prompt = "help me summarize physics thermal laws",
            chatId = "c1",
            allExamples = examples,
            limit = 2,
        )

        assertEquals(2, picked.size)
        assertEquals("e2", picked.first().id)
    }

    @Test
    fun compilesSystemPromptWithLearnedRulesAndStyle() {
        val chat = AiPersonaChat(id = "c1", title = "Routine Coach", purpose = "Track my daily schedule")
        val style = StyleProfile(totalUserTurns = 6, conciseScore = 0.85f, casualScore = 0.75f, structuredScore = 0.8f)
        val rules = listOf(
            LearnedRule(chatId = "c1", category = RuleCategory.PROCEDURE, content = "Morning block starts at 7 AM", pinned = true),
            LearnedRule(chatId = null, category = RuleCategory.FACT, content = "User prefers to be called: Rahul"),
        )
        val prompt = SelfTrainingEngine.buildSystemPrompt(chat, style, rules)

        assertTrue(prompt.contains("Routine Coach"))
        assertTrue(prompt.contains("Morning block starts at 7 AM"))
        assertTrue(prompt.contains("User prefers to be called: Rahul"))
        assertTrue(prompt.contains("concise and direct"))
    }
}
