package com.trackgas.app.tracking

import androidx.compose.foundation.layout.Arrangement

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.trackgas.app.R

private data class PurgeConfirmationDraft(val sessionId: String, val dialogId: String, val text: String) {
    companion object {
        val saver = listSaver<PurgeConfirmationDraft, String>(
            save = { listOf(it.sessionId, it.dialogId, it.text) },
            restore = { PurgeConfirmationDraft(it[0], it[1], it[2]) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PurgeTrackingDataDialog(
    sessionId: String,
    dialog: ReadingDialog.ConfirmingPurge,
    loadState: ReadingLoadState,
    onRetryLoad: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    fun newDraft() = PurgeConfirmationDraft(sessionId, dialog.dialogId, "")
    var draft by rememberSaveable(stateSaver = PurgeConfirmationDraft.saver) { mutableStateOf(newDraft()) }
    if (draft.sessionId != sessionId || draft.dialogId != dialog.dialogId) draft = newDraft()
    val pending = dialog.pending
    ResponsiveDialog(
        onDismissRequest = onDismiss,
        dismissEnabled = !pending,
    ) {
        ResponsiveDialogContent {
            Text(stringResource(R.string.purge_tracking_data), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.purge_confirmation))
            OutlinedTextField(
                value = draft.text,
                onValueChange = { draft = draft.copy(text = it) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !pending,
                label = { Text(stringResource(R.string.purge_confirmation_input, PURGE_CONFIRMATION_WORD)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                singleLine = true,
            )
            if (dialog.phase is PurgePhase.Failed) {
                Text(
                    stringResource(R.string.purge_storage_error),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            ReadingLoadContent(loadState, onRetryLoad, inline = true)
            if (pending) Text(stringResource(R.string.purging_data))
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    onClick = onDismiss,
                    enabled = !pending,
                ) { Text(stringResource(R.string.cancel)) }
                Button(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    onClick = { onConfirm(draft.text, sessionId, dialog.dialogId) },
                    enabled = !pending && loadState == ReadingLoadState.READY && draft.text == PURGE_CONFIRMATION_WORD,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.purge_all_data)) }
            }
        }
    }
}
