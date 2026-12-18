package com.rewordly.app.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.rewordly.app.R
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.domain.model.AiProvider
import com.rewordly.app.domain.model.AiSettings

/** States where generation will actually go, so the effect of the choice is never a guess. */
@Composable
internal fun AiStatusHint(ai: AiSettings) {
    val provider = ai.provider
    val text = when {
        provider == null -> stringResource(R.string.settings_ai_hint_empty)
        ai.apiKey.isBlank() -> stringResource(R.string.settings_ai_hint_no_key, provider.displayName)
        else -> stringResource(R.string.settings_ai_hint_ready, provider.displayName)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Dimens.screenPadding, vertical = Dimens.spaceSm),
    )
}

/**
 * Model names are typed rather than picked from a fixed list, because every one of these vendors retires models
 * on a schedule and a hard-coded list would rot. The suggestions are a starting point, not a constraint.
 */
@Composable
internal fun AiModelDialog(provider: AiProvider, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_ai_model)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(provider.defaultModel) },
                    supportingText = {
                        Text(stringResource(R.string.settings_ai_model_default, provider.defaultModel))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(Modifier.selectableGroup()) {
                    Text(
                        text = stringResource(R.string.settings_ai_model_suggestions),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Dimens.spaceMd),
                    )
                    provider.suggestedModels.forEach { model ->
                        val isSelected = model == text.trim()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = Dimens.minTouchTarget)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { text = model },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Text(
                                text = model,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = Dimens.spaceMd),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(text)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * The key is masked by default and can be revealed, which is the convention users expect. Nothing about it is
 * logged or sent anywhere except to the provider it belongs to.
 */
@Composable
internal fun AiApiKeyDialog(
    provider: AiProvider,
    current: String,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Deliberately `remember`, not `rememberSaveable`: this holds a plaintext secret, and a saveable String
    // is written into the saved-instance-state bundle, which outlives the process. Losing an unconfirmed
    // edit on rotation is the cheaper price.
    var text by remember { mutableStateOf(current) }
    var visible by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_ai_api_key)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(provider.displayName) },
                    visualTransformation = if (visible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(
                                    if (visible) R.string.a11y_hide_key else R.string.a11y_show_key,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.settings_ai_api_key_where, provider.displayName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Dimens.spaceSm),
                )
                TextButton(onClick = { uriHandler.openUri(provider.keyConsoleUrl) }) {
                    Text(stringResource(R.string.settings_ai_get_key))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(text)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            Row {
                if (current.isNotBlank()) {
                    TextButton(
                        onClick = {
                            onConfirm(null)
                            onDismiss()
                        },
                    ) { Text(stringResource(R.string.settings_ai_api_key_clear)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
