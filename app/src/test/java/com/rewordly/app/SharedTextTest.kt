package com.rewordly.app

import androidx.lifecycle.SavedStateHandle
import com.rewordly.app.domain.usecase.InitializeAppUseCase
import com.rewordly.app.domain.usecase.StartDestination
import com.rewordly.app.testing.FakeSettingsRepository
import com.rewordly.app.testing.FakeVocabularyRepository
import com.rewordly.app.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class SharedTextTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test fun pendingTextSurvivesOnboardingAndDismissalIsFinal() {
        val settings = FakeSettingsRepository()
        val init = InitializeAppUseCase(FakeVocabularyRepository(emptyList()), settings)
        val state = SavedStateHandle()
        val vm = MainViewModel(settings, init, state)
        vm.receive("help")
        assertEquals(StartDestination.ONBOARDING, (vm.uiState.value as MainUiState.Ready).startDestination)
        assertEquals("help", MainViewModel(settings, init, state).shared.value)
        vm.dismissShared()
        assertNull(MainViewModel(settings, init, state).shared.value)
        vm.receive("help")
        assertEquals("help", vm.shared.value)
    }

    @Test fun acceptsAnEditablePhraseAndRejectsEmptyOrOversizedText() {
        assertEquals("give up", sharedWord("  give up\n"))
        assertNull(sharedWord("  "))
        assertNull(sharedWord("a".repeat(41)))
        assertNull(sharedWord(null))
    }
}
