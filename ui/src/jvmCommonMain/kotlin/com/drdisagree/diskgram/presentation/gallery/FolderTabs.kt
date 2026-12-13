package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal val LocalFolderTabs = staticCompositionLocalOf { mutableStateListOf<Pair<String, String>>() }

@Composable
internal fun FolderTabs(folder: String?, title: String, open: (String) -> Unit) {
    val tabs = LocalFolderTabs.current
    if (folder == null && tabs.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        items(tabs.toList(), key = { it.first }) { tab ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(folder == tab.first, { if (folder != tab.first) open(tab.first) }, { Text(tab.second) })
                TextButton({ tabs.remove(tab) }) { Text("×") }
            }
        }
        if (folder != null && tabs.none { it.first == folder }) item {
            TextButton({ tabs.add(folder to title) }) { Text("+ Fixar pasta em aba") }
        }
    }
}
