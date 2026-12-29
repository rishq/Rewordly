package com.rewordly.app.core.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.rewordly.app.core.ui.components.PronunciationButton
import com.rewordly.app.testing.FakePronunciationEngine
import com.rewordly.app.testing.setRewordlyContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PronunciationButtonTest {
    @get:Rule
    val compose = createComposeRule()

    @Test fun unavailableVoiceOffersTextFallback() {
        var fallback = false
        val engine = FakePronunciationEngine(available = false)
        compose.setRewordlyContent {
            PronunciationButton("word", label = "Listen", engine = engine, onUnavailable = { fallback = true })
        }
        compose.onNodeWithText("Listen").performClick()
        compose.runOnIdle { assertTrue(fallback) }
    }
}
