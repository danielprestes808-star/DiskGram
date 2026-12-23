package com.drdisagree.diskgram.presentation.channels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramUser
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.data.repository.ChannelSyncLog
import com.drdisagree.diskgram.data.repository.TopicImporter
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test

class ChannelSyncScreenTest {
    @get:Rule val rule = createComposeRule()
    private var failWrites = false
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            check(!failWrites) { "Não foi possível salvar a seleção." }
            return transform(data.value).also { data.value = it }
        }
    }
    private val telegram = object : TelegramClient by unused() {
        override suspend fun getCurrentUser() = TelegramUser(7, "A", "", null, "", false)
        override suspend fun backupChannels() = listOf(BackupChannel(30, "Cinema", false))
    }
    private val backups = ChannelBackups(telegram, com.drdisagree.diskgram.data.repository.ChannelCatalog(java.io.File("unused")), unused(), store)

    @Test fun separateLogsTabShowsPersistedEventsAndFiltersProblems() {
        store.data.value = preferencesOf(stringPreferencesKey("channel_backups_7_10_logs") to Json.encodeToString(listOf(
            ChannelSyncLog(time = 1, message = "Sincronização iniciada"),
            ChannelSyncLog(time = 2, level = "ERRO", channel = "Cinema", message = "Canal indisponível")
        )))
        rule.setContent {
            MaterialTheme {
                var logs by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxSize()) {
                    ChannelSyncTabs(logs, { logs = false }, { logs = true })
                    if (logs) ChannelSyncLogsPanel(10, backups) else ChannelSyncPanel(10, backups)
                }
            }
        }
        rule.onNodeWithText("Logs", useUnmergedTree = true).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Canal indisponível").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Canal indisponível").assertIsDisplayed()
        rule.onNodeWithText("Sincronização iniciada").assertExists()
        rule.onNodeWithText("Somente avisos e erros").performClick()
        rule.onNodeWithText("Sincronização iniciada").assertDoesNotExist()
        rule.onNodeWithText("Canal indisponível").assertIsDisplayed()
    }

    @Test fun maintenanceToolsAreOptionalAndSourceFilterIsAccessible() {
        rule.setContent { MaterialTheme { ChannelSyncPanel(10, backups) } }
        rule.onNodeWithText("Reindexar").assertDoesNotExist()
        rule.onNodeWithText("Mais opções").performScrollTo().performClick()
        rule.onNodeWithText("Reindexar").assertExists()
        rule.onNodeWithText("Menos opções").performClick()
        rule.onNodeWithText("Todas as fontes ▾").performScrollTo().performClick()
        rule.onNodeWithText("Supergrupos").performClick()
        rule.onNodeWithText("Supergrupos ▾").assertExists()
    }

    @Test fun failedBulkSelectionDisplaysErrorInsteadOfPretendingItSaved() {
        failWrites = true
        rule.setContent { MaterialTheme { ChannelSyncPanel(10, backups) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Cinema").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Selecionar visíveis").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Não foi possível salvar a seleção.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Não foi possível salvar a seleção.").assertExists()
        rule.onNodeWithText("0 canais selecionados").assertExists()
        rule.onNodeWithText("Sincronizar agora").assertIsNotEnabled()
    }
}
