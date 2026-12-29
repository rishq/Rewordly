package com.rewordly.app.feature.training

import com.rewordly.app.domain.usecase.TrainingMode
import com.rewordly.app.domain.usecase.confusableQuestions
import com.rewordly.app.domain.usecase.matchesSpeech
import com.rewordly.app.domain.usecase.speechResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingTest {
    @Test fun skillFollowsTheExerciseActuallyAnswered() {
        assertEquals(TrainingMode.TYPE, TrainingMode.SPEAK.answerSkill(options = false, fallback = true))
        assertEquals(TrainingMode.TYPE, TrainingMode.LISTEN.answerSkill(options = false, fallback = true))
        assertEquals(TrainingMode.LISTEN, TrainingMode.LISTEN.answerSkill(options = true, fallback = false))
        assertEquals(TrainingMode.CHOICE, TrainingMode.TYPE.answerSkill(options = true, fallback = false))
        assertEquals(TrainingMode.TYPE, TrainingMode.CHOICE.answerSkill(options = false, fallback = false))
    }

    @Test fun speechAcceptsAlternativesWithoutPartialMatches() {
        assertTrue(matchesSpeech("make", listOf("May", " Make ")))
        assertFalse(matchesSpeech("make", listOf("maker")))
        assertFalse(matchesSpeech("make", emptyList()))
        assertNull(speechResult("make", listOf(" ", "")))
        assertEquals("make", speechResult("make", listOf("may", "make")))
    }

    @Test fun bothWordsInEachPairAreTested() {
        val answers = confusableQuestions.map { it.answer }
        assertEquals(listOf("affect", "effect", "borrow", "lend", "say", "tell", "do", "make"), answers)
        assertTrue(confusableQuestions.all { it.answer != it.other && "___" in it.prompt })
    }
}
