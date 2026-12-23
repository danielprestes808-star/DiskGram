package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.media_origin_all
import com.drdisagree.diskgram.resources.media_origin_channels
import com.drdisagree.diskgram.resources.files_origin_phone
import com.drdisagree.diskgram.resources.files_origin_computer
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.junit.Test

class MediaOriginSelectorTest {
    @get:Rule val rule = createComposeRule()

    @Test fun sourcesCanBeSelectedIndependentlyAndReturnedToAll() = runBlocking {
        val labels = listOf("Pessoais · todas as origens", "Celular", "Computador",
            "Canais · cópias na unidade", "Canais · catálogo do Telegram")
        rule.setContent {
            MaterialTheme {
                var selected by remember { mutableStateOf(GalleryOrigin.ALL) }
                MediaOriginSelector(selected) { selected = it }
            }
        }
        var current = GalleryOrigin.ALL
        for (next in GalleryOrigin.entries.drop(1) + GalleryOrigin.ALL) {
            rule.onNodeWithText(current.title).performClick()
            rule.onNodeWithText(labels[next.ordinal]).performClick()
            rule.onNodeWithText(next.title).assertExists()
            current = next
        }
    }
    @Test fun collectionsSeparateCopiesDevicesDatesAndFailures() {
        val a = com.drdisagree.diskgram.domain.repository.GalleryRecord(
            "00000000-0000-8000-8000-00d612345678", "PHONE", "BACKED_UP", 1000, 1000, "hash", 25)
        val b = a.copy(id = "legacy", createdAt = 90000000000L, backupState = "FAILED")
        val list = listOf(a, b, a.copy(id = "other", sizeBytes = 1), b.copy(id = "missing", contentHash = null))
        org.junit.Assert.assertEquals(listOf(a,b), galleryGroups(list, "Duplicatas").values.single())
        org.junit.Assert.assertEquals(2, galleryGroups(list, "Recentes").values.single().size)
        org.junit.Assert.assertEquals(2, galleryGroups(list, "Backup")["Erro"]?.size)
        org.junit.Assert.assertEquals(2, galleryGroups(list, "Aparelhos").size)
        for (mode in listOf("Ano","Mês","Dia")) org.junit.Assert.assertEquals(2, galleryGroups(list, mode).size)
    }
    @Test fun settingsSearchAndResetPreserveSecurityAndBackupSelection() {
        val prefs = com.drdisagree.diskgram.domain.model.UserPreferences(autoBackupEnabled = true,
            backupWifiOnly = true, appLockEnabled = true, backupIntervalHours = 12, backupFolders = setOf("pictures"))
        val result = com.drdisagree.diskgram.presentation.settings.resetCategory(
            com.drdisagree.diskgram.presentation.settings.SettingsSectionType.BACKUP, prefs)
        org.junit.Assert.assertEquals(prefs.copy(backupIntervalHours = 24), result)
        org.junit.Assert.assertTrue(com.drdisagree.diskgram.presentation.settings.settingsMatch("wifi automatico", "Automático Wi-Fi"))
    }
}
