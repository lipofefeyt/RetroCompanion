package com.example.retrocompanion.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A checklist of every [GameSystem]. [onDone] gets the choice once, when the sheet closes in any
 * way, so that ticking several systems doesn't start and cancel a request for each.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemPicker(
    selectedIds: Set<Int>,
    onDone: (Set<Int>) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(ArrayList(selectedIds)) }
    ModalBottomSheet(
        onDismissRequest = { onDone(draft.toSet()) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Systems",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = { draft = ArrayList() }, enabled = draft.isNotEmpty()) { Text("Clear") }
            TextButton(onClick = { onDone(draft.toSet()) }) { Text("Done") }
        }
        LazyColumn {
            GameSystem.entries.groupBy { it.maker }.forEach { (maker, systems) ->
                item(key = maker.name) {
                    Text(
                        text = maker.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier =
                            Modifier
                                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
                                .semantics { heading() },
                    )
                }
                items(items = systems, key = { it.id }) { system ->
                    val isSelected = system.id in draft
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .toggleable(value = isSelected, role = Role.Checkbox) { checked ->
                                    draft = ArrayList(if (checked) draft + system.id else draft - system.id)
                                }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The row handles the tap, so the whole width works.
                        Checkbox(checked = isSelected, onCheckedChange = null)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(text = system.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
