package com.toxa.pureradio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.toxa.pureradio.R
import com.toxa.pureradio.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Confirmation shown after a JSON backup is read, before it replaces local data. */
@Composable
fun BackupRestoreDialog(viewModel: MainViewModel) {
    val pending by viewModel.pendingBackupRestore.collectAsState()
    val backup = pending ?: return
    val unknownDate = stringResource(R.string.backup_unknown_date)
    val favouriteCount = remember(backup) {
        (backup.favorites.orEmpty().map { it.stationUuid } + backup.favoriteUuids.orEmpty())
            .filter { it.isNotBlank() }
            .toSet()
            .size
    }
    val dateText = remember(backup.createdAt, unknownDate) {
        if (backup.createdAt > 0) {
            SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
                .format(Date(backup.createdAt))
        } else {
            unknownDate
        }
    }

    AlertDialog(
        onDismissRequest = { viewModel.cancelBackupRestore() },
        icon = {
            Icon(
                Icons.Default.CloudDownload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                stringResource(R.string.backup_restore_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        R.string.backup_restore_summary,
                        favouriteCount,
                        dateText,
                        backup.appVersion.orEmpty().ifBlank { "?" }
                    )
                )
                if (favouriteCount == 0) {
                    Text(
                        stringResource(R.string.backup_restore_no_favourites),
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    stringResource(R.string.backup_restore_warning),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.confirmBackupRestore() }) {
                Text(
                    stringResource(R.string.backup_restore_confirm),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.cancelBackupRestore() }) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
