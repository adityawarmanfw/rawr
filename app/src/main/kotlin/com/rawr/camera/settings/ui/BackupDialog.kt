package com.rawr.camera.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rawr.camera.i18n.tr
import com.rawr.camera.settings.preferences.BackupSection

/** What the backup dialog shows and what happens with the answer; the same dialog serves export and restore. */
internal class BackupDialogRequest(
    val title: String,
    val action: String,
    val offered: List<BackupSection>,
    /** Facts about the backup, shown above the sections (the first line larger). */
    val summary: List<String> = emptyList(),
    val isOn: (BackupSection) -> Boolean = { it.defaultOn },
    /** Whether to offer "add to mine instead of replacing" for the libraries. */
    val offerAdd: Boolean = false,
    /** True when restoring: the settings notes then say what it does to what is on the phone. */
    val restoring: Boolean = false,
    val onCancel: () -> Unit = {},
    /** The chosen sections, and whether the libraries among them are added to rather than replaced. */
    val onChosen: (Set<BackupSection>, Boolean) -> Unit
)

internal object BackupDialogTags {
    const val DIALOG = "backup_dialog"
    const val ADD_ROW = "backup_dialog_add_row"
    const val ADD_SWITCH = "backup_dialog_add"
    const val CONFIRM = "backup_dialog_confirm"
    const val CANCEL = "backup_dialog_cancel"
    fun section(section: BackupSection) = "backup_dialog_section_${section.id}"
}

/** Pick the parts of a backup. Settings are always replaced; the libraries can be added to instead. */
@Composable
internal fun BackupDialog(request: BackupDialogRequest, onDone: () -> Unit) {
    val checked = remember(request) {
        mutableStateMapOf<BackupSection, Boolean>().apply { request.offered.forEach { put(it, request.isOn(it)) } }
    }
    var add by remember(request) { mutableStateOf(false) }
    val settings = request.offered.filter { !it.isLibrary }
    val libraries = request.offered.filter { it.isLibrary }
    val anyLibrary = libraries.any { checked[it] == true }

    AlertDialog(
        modifier = Modifier.testTag(BackupDialogTags.DIALOG),
        onDismissRequest = { request.onCancel(); onDone() },
        title = { Text(request.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                request.summary.forEachIndexed { index, line ->
                    Text(
                        line,
                        style = if (index == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                        color = if (index == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 2.dp)
                    )
                }
                if (request.summary.isNotEmpty()) Spacer(Modifier.height(12.dp))
                if (settings.isNotEmpty()) {
                    GroupHeading(tr("Settings"), if (request.restoring) tr("Each one replaces what you have.") else null)
                    settings.forEach { SectionRow(it, checked) }
                }
                if (libraries.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    GroupHeading(tr("Your libraries"), tr("Things you made or imported."))
                    libraries.forEach { SectionRow(it, checked) }
                    if (request.offerAdd) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp).alpha(if (anyLibrary) 1f else 0.4f)
                                .clickable(enabled = anyLibrary) { add = !add }
                                .testTag(BackupDialogTags.ADD_ROW),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(tr("Add to mine instead of replacing"), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    tr("Keeps what you have and adds only what is new."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = add && anyLibrary,
                                onCheckedChange = { add = it },
                                enabled = anyLibrary,
                                modifier = Modifier.testTag(BackupDialogTags.ADD_SWITCH)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag(BackupDialogTags.CONFIRM),
                enabled = checked.values.any { it },
                onClick = {
                    val chosen = request.offered.filter { checked[it] == true }.toSet()
                    onDone()
                    request.onChosen(chosen, add && chosen.any { it.isLibrary })
                }
            ) { Text(request.action) }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(BackupDialogTags.CANCEL),
                onClick = { request.onCancel(); onDone() }
            ) { Text(tr("Cancel")) }
        }
    )
}

@Composable
private fun GroupHeading(title: String, note: String?) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SectionRow(section: BackupSection, checked: MutableMap<BackupSection, Boolean>) {
    Row(
        Modifier.fillMaxWidth().clickable { checked[section] = checked[section] != true }
            .testTag(BackupDialogTags.section(section)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Checkbox(checked = checked[section] == true, onCheckedChange = { checked[section] = it })
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(tr(section.label), style = MaterialTheme.typography.bodyMedium)
            Text(
                tr(section.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
