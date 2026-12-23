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
}
