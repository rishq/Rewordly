package com.rewordly.app.data.repository

import com.rewordly.app.core.common.AppError
import com.rewordly.app.core.common.AppResult
import com.rewordly.app.core.network.ai.AiProviderClient
import com.rewordly.app.domain.repository.AiSettingsRepository
import com.rewordly.app.domain.service.AiPromptBuilder
import com.rewordly.app.domain.service.TutorReply
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class TutorRepository @Inject constructor(
    private val settings: AiSettingsRepository,
    private val client: AiProviderClient,
) {
    suspend fun ask(prompt: AiPromptBuilder.Prompt): AppResult<TutorReply> {
        val ai = settings.settings.first()
        val provider = ai.provider?.takeIf { ai.isReady } ?: return AppResult.Failure(AppError.AiNotConfigured)
        return client.request(provider, ai.effectiveModel, ai.apiKey, prompt, TutorReply.serializer())
    }
}
