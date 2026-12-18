package com.rewordly.app.feature.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.rewordly.app.R
import com.rewordly.app.core.ui.messageRes
import com.rewordly.app.core.ui.theme.Dimens

@Composable
internal fun OutcomeBanner(outcome: DataOutcome, onDismiss: () -> Unit) {
    val isFailure = outcome is DataOutcome.Failed || outcome is DataOutcome.BackupRejected
    val scheme = MaterialTheme.colorScheme
    val container = if (isFailure) scheme.errorContainer else scheme.primaryContainer
    val content = if (isFailure) scheme.onErrorContainer else scheme.onPrimaryContainer
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("data_outcome"),
        shape = MaterialTheme.shapes.large,
        color = container,
    ) {
        Column(
            modifier = Modifier.padding(Dimens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
        ) {
            Text(text = outcomeText(outcome), style = MaterialTheme.typography.bodyMedium, color = content)
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        }
    }
}

@Composable
private fun outcomeText(outcome: DataOutcome): String = when (outcome) {
    is DataOutcome.Imported -> stringResource(
        R.string.data_import_summary,
        outcome.summary.added,
        outcome.summary.replaced,
        outcome.summary.skipped,
    )
    is DataOutcome.Exported -> stringResource(
        R.string.data_export_done_kind,
        stringResource(outcome.kind.titleRes),
    )
    is DataOutcome.Restored -> stringResource(
        R.string.data_restore_summary,
        outcome.summary.wordsAdded,
        outcome.summary.wordsUpdated,
        outcome.summary.progressRestored,
        outcome.summary.historyRestored,
    ) + if (outcome.summary.settingsFailed) "\n" + stringResource(R.string.data_settings_failed) else ""
    is DataOutcome.Failed -> stringResource(outcome.error.messageRes)
    is DataOutcome.BackupRejected -> stringResource(outcome.issue.messageRes)
}
