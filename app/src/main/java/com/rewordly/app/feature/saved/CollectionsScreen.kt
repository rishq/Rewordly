package com.rewordly.app.feature.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rewordly.app.R
import com.rewordly.app.core.common.AppResult
import com.rewordly.app.core.database.dao.CollectionDao
import com.rewordly.app.core.database.dao.CollectionRow
import com.rewordly.app.core.database.dao.Membership
import com.rewordly.app.core.database.dao.WordCollection
import com.rewordly.app.core.database.safeDbCall
import com.rewordly.app.core.navigation.CollectionsRoute
import com.rewordly.app.core.ui.components.PrimaryButton
import com.rewordly.app.core.ui.components.SecondaryButton
import com.rewordly.app.core.ui.components.SectionCard
import com.rewordly.app.core.ui.components.SectionHeader
import com.rewordly.app.core.ui.theme.Dimens
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@HiltViewModel
class CollectionsViewModel @Inject constructor(state: SavedStateHandle, private val dao: CollectionDao) : ViewModel() {
    val word = state.toRoute<CollectionsRoute>().wordId
    var failed by mutableStateOf(false)
        private set
    val rows = dao.observe(word).catch { failed = true }
    fun words(id: String) = dao.words(id).catch { failed = true }

    fun save(id: String?, name: String) = write {
        val key = id ?: UUID.randomUUID().toString()
        dao.save(WordCollection(key, name.trim()))
        if (id == null && word.isNotEmpty()) dao.add(Membership(key, word))
    }

    fun toggle(row: CollectionRow) = write {
        if (row.selected) dao.remove(row.id, word) else dao.add(Membership(row.id, word))
    }

    fun delete(id: String) = write { dao.delete(id) }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { failed = safeDbCall(block) is AppResult.Failure }
    }
}

@Composable
fun CollectionsScreen(
    onBack: () -> Unit,
    onWord: (String) -> Unit,
    onTrain: (String) -> Unit,
    vm: CollectionsViewModel = hiltViewModel(),
) {
    val groups by vm.rows.collectAsStateWithLifecycle(emptyList())
    var name by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val words by remember(expanded) { vm.words(expanded.orEmpty()) }.collectAsStateWithLifecycle(emptyList())
    Scaffold { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceMd),
        ) {
            item {
                SecondaryButton(stringResource(R.string.action_back), onBack)
                SectionHeader(stringResource(R.string.collections))
                Text(stringResource(if (vm.word.isEmpty()) R.string.collection_hint else R.string.collection_pick))
                if (vm.failed) Text(stringResource(R.string.error_database))
                if (editing == null) {
                    Editor(name, { name = it }) {
                        vm.save(null, name)
                        name = ""
                    }
                }
            }
            groups.forEach { row ->
                item(key = row.id) {
                    SectionCard("${row.name} · ${row.size}") {
                        if (vm.word.isNotEmpty()) {
                            val label = if (row.selected) R.string.collection_remove else R.string.collection_add
                            SecondaryButton(stringResource(label), { vm.toggle(row) })
                        } else {
                            if (row.size > 0) {
                                PrimaryButton(stringResource(R.string.train_title), { onTrain(row.id) })
                            }
                            SecondaryButton(stringResource(R.string.collection_manage), {
                                expanded = if (expanded == row.id) null else row.id
                                editing = null
                                name = ""
                            })
                            if (expanded == row.id) {
                                if (editing == row.id) {
                                    Editor(name, { name = it }) {
                                        vm.save(row.id, name)
                                        editing = null
                                        name = ""
                                    }
                                } else {
                                    TextButton(onClick = {
                                        editing = row.id
                                        name = row.name
                                    }) {
                                        Text(stringResource(R.string.collection_rename))
                                    }
                                }
                                TextButton(onClick = { deleting = row.id }) {
                                    Text(stringResource(R.string.collection_delete))
                                }
                            }
                        }
                    }
                }
                if (expanded == row.id) {
                    items(words) { word ->
                        SecondaryButton(word.text, { onWord(word.id) }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            text = { Text(stringResource(R.string.collection_confirm)) },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(id)
                    deleting = null
                    expanded = null
                    editing = null
                    name = ""
                }) { Text(stringResource(R.string.collection_delete)) }
            },
        )
    }
}

@Composable
private fun Editor(name: String, update: (String) -> Unit, save: () -> Unit) {
    OutlinedTextField(
        name,
        { if (it.length <= 60) update(it) },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.collection_name)) },
        singleLine = true,
    )
    PrimaryButton(stringResource(R.string.action_save), save, enabled = name.isNotBlank())
}
