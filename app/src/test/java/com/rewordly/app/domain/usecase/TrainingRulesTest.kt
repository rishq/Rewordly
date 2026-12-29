package com.rewordly.app.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrainingRulesTest {
    @Test fun hidesAllWholeWordsOnly() {
        assertEquals("___, ___ to Goa", mask("Go, go to Goa", "go"))
        assertNull(mask("Goa", "go"))
        assertNull(mask("Empty", " "))
        assertEquals("___ now!", mask("Give up now!", "give up"))
    }

    @Test fun removesHintsAsRecallImproves() {
        assertEquals(listOf("CHOICE", "GAP", "TYPE", "LISTEN", "RECALL", "RECALL"), (0..5).map { modeFor(it).name })
    }

    @Test fun quickQueueKeepsFirstFiveDifferentWords() {
        assertEquals(listOf("a", "b", "c", "d", "e"), quickQueue(listOf("a", "b", "a", "c", "d", "e", "f")))
    }

    @Test fun translationPromptDistinguishesSynonyms() {
        assertEquals("багаж · b______", translationPrompt("багаж", "baggage", listOf("luggage")))
        assertEquals("багаж", translationPrompt("багаж", "baggage", emptyList()))
        assertEquals("багаж · lug____", translationPrompt("багаж", "luggage", listOf("luxury")))
    }
}
