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
        val labels = listOf(Res.string.media_origin_all, Res.string.files_origin_phone,
            Res.string.files_origin_computer, Res.string.media_origin_channels).map { getString(it) }
        rule.setContent {
            MaterialTheme {
                var selected by remember { mutableStateOf(GalleryOrigin.ALL) }
                MediaOriginSelector(selected) { selected = it }
            }
        }
        rule.onNodeWithText(labels.first()).assertIsSelected()
        for (label in labels.drop(1) + labels.first()) {
            rule.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
            labels.filter { it != label }.forEach { rule.onNodeWithText(it).assertIsNotSelected() }
        }
    }
}
