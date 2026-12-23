package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.domain.model.*
import com.drdisagree.diskgram.domain.repository.*
import com.drdisagree.diskgram.presentation.common.AppBackHandler
import com.drdisagree.diskgram.presentation.components.FileThumbnail
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import com.drdisagree.diskgram.presentation.preview.PreviewSequence
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import org.koin.compose.koinInject

internal fun backupLabel(state: String) = when (state) {
    "BACKED_UP" -> "Salvo"
    "QUEUED" -> "Pendente"
    "UPLOADING" -> "Enviando"
    "FAILED" -> "Erro"
    else -> "Sem backup"
}

private fun GalleryRecord.source() = when (origin) {
    "COMPUTER" -> "Computador"
    "PHONE" -> "Celular"
    "SYNC_CHANNEL" -> "Canais salvos"
    else -> "Origem desconhecida"
}

internal fun galleryGroups(records: List<GalleryRecord>, mode: String): Map<String, List<GalleryRecord>> {
    val zone = ZoneId.systemDefault()
    return when (mode) {
        "Duplicatas" -> records.filter { !it.contentHash.isNullOrBlank() && it.sizeBytes > 0 }
            .groupBy { it.contentHash to it.sizeBytes }.values.filter { it.size > 1 }
            .associateBy { group -> "Cópias · " + group.first().contentHash!! + " · " + group.first().sizeBytes + " B" }
        "Aparelhos" -> records.filter { it.origin in listOf("PHONE", "COMPUTER") }.groupBy {
            val tag = if (it.id.length == 36 && it.id[14] == '8' && it.id.substring(26,28) == "d6")
                it.id.takeLast(8) else "Aparelho não identificado"
            it.source() + " · " + tag
        }
        "Backup" -> records.groupBy { backupLabel(it.backupState) }
        "Recentes" -> mapOf("Últimos backups" to records.filter { it.backupState == "BACKED_UP" }.take(30))
        else -> {
            val pattern = when (mode) { "Ano" -> "yyyy"; "Mês" -> "MMMM yyyy"; else -> "dd MMM yyyy" }
            val format = DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("pt-BR")).withZone(zone)
            records.sortedByDescending { it.createdAt }.groupBy { format.format(Instant.ofEpochMilli(it.createdAt)) }
        }
    }
}

@Composable
internal fun GalleryHome(select: (GalleryOrigin) -> Unit, arrivals: (() -> Unit)?,
    open: (String, PreviewSequence) -> Unit, drives: () -> Unit,
    files: FileRepository = koinInject(), settings: SettingsRepository = koinInject()) {
    val preferences by settings.preferences.collectAsStateWithLifecycle(UserPreferences())
    val drive = preferences.storageChatId
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = LocalBottomBarInset.current)) {
        if (drive == null) {
            Button(drives, Modifier.padding(20.dp)) { Text("Escolher unidade") }
            return@Column
        }
        key(drive) {
            var mode by rememberSaveable { mutableStateOf("Recentes") }
            var section by rememberSaveable { mutableStateOf<String?>(null) }
            fun back() { if (section != null) section = null else mode = "Recentes" }
            AppBackHandler(enabled = mode != "Recentes") { back() }
            val index = remember(drive, mode) { files.galleryIndex(drive, mode == "Recentes") }
            val groups by key(mode) { remember(index, mode) {
                val current = mode
                index.map { galleryGroups(it, current) }.flowOn(Dispatchers.Default)
            }.collectAsStateWithLifecycle(null) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (mode != "Recentes") TextButton({ back() }) { Text("Voltar") }
                if (mode == "Recentes") {
                    com.drdisagree.diskgram.presentation.BrandMark(Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (mode == "Recentes") "Galeria" else mode, Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall)
                com.drdisagree.diskgram.presentation.settings.SettingsShortcut()
                if (arrivals != null) TextButton(arrivals) { Text("Novidades") }
            }
            key(mode, section) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == "Recentes") {
                        item {
                            var organize by remember { mutableStateOf(false) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Coleções", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Box {
                                    FilledTonalButton({ organize = true }) {
                                        Icon(Icons.Filled.Tune, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Organizar")
                                    }
                                    DropdownMenu(organize, { organize = false }) {
                                        for (label in listOf("Dia","Mês","Ano","Aparelhos","Backup","Duplicatas")) {
                                            if (label == "Aparelhos") HorizontalDivider()
                                            DropdownMenuItem({ Text(label) }, { organize = false; mode = label })
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val columns = if (maxWidth >= 800.dp) 5 else if (maxWidth < 290.dp) 1 else 2
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GalleryOrigin.entries.chunked(columns).forEach { pair ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            pair.forEach { source ->
                                                val channel = source == GalleryOrigin.CHANNELS || source == GalleryOrigin.SAVED_CHANNELS
                                                val icon = when (source) {
                                                    GalleryOrigin.ALL -> Icons.Filled.PhotoLibrary
                                                    GalleryOrigin.PHONE -> Icons.Filled.PhoneAndroid
                                                    GalleryOrigin.COMPUTER -> Icons.Filled.Computer
                                                    GalleryOrigin.SAVED_CHANNELS -> Icons.Filled.CloudDone
                                                    GalleryOrigin.CHANNELS -> Icons.Filled.Collections
                                                }
                                                Surface(onClick = { select(source) }, modifier = Modifier.weight(1f),
                                                    shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Icon(icon, null, tint = if (channel) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
                                                        Text(source.title, style = MaterialTheme.typography.titleSmall)
                                                        if (source == GalleryOrigin.CHANNELS) Text("Disponíveis no Telegram",
                                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    val data = groups
                    val chosen = section
                    when {
                        data == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        data.isEmpty() -> item { Text(if (mode == "Duplicatas") "Nenhuma cópia com hash e tamanho iguais." else "Nenhuma mídia nesta coleção.") }
                        chosen == null && mode != "Recentes" -> {
                            if (mode == "Duplicatas") item { Text("Mesmo conteúdo e tamanho. Arquivos sem hash ficam fora da comparação.") }
                            items(data.entries.toList(), key = { it.key }) { entry ->
                                ElevatedCard({ section = entry.key }, Modifier.fillMaxWidth()) {
                                    ListItem(headlineContent = { Text(if (mode == "Duplicatas") "Cópias · " + entry.value.first().sizeBytes + " bytes · " + entry.value.first().contentHash?.take(8) else entry.key) }, trailingContent = { Text(entry.value.size.toString()) })
                                }
                            }
                        }
                        else -> {
                            val title = chosen ?: "Últimos backups"
                            val rows = data[title].orEmpty()
                            item { Text(if (mode == "Duplicatas") "Arquivos iguais" else title, style = MaterialTheme.typography.titleMedium) }
                            if (rows.isEmpty()) item { Text("Nenhum item disponível.") }
                            items(rows, key = { it.id }) { record ->
                                val file by remember(record.id) { files.observeFile(record.id) }.collectAsStateWithLifecycle(null)
                                val media = file
                                if (media != null && media.chatId == drive && !media.isHidden && !media.isArchived && !media.isTrashed) {
                                    ListItem(modifier = Modifier.clickable {
                                        open(media.id, PreviewSequence(sortField = FileSortField.DATE_ADDED,
                                            sortDirection = SortDirection.DESCENDING, categories = listOf(FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO)))
                                    }, headlineContent = { Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = { Text(record.source() + " · " + backupLabel(record.backupState)) },
                                        leadingContent = { FileThumbnail(file = media, contentDescription = media.name,
                                            modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium)) })
                                } else Spacer(Modifier.height(72.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
