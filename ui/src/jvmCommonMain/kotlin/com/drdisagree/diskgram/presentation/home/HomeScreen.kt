package com.drdisagree.diskgram.presentation.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.permissions.LocalPermissionRequester
import com.drdisagree.diskgram.core.telegram.TelegramConnectionState
import com.drdisagree.diskgram.domain.model.*
import com.drdisagree.diskgram.presentation.collection.CollectionType
import com.drdisagree.diskgram.presentation.components.*
import com.drdisagree.diskgram.presentation.components.glass.*
import com.drdisagree.diskgram.presentation.platform.LocalPlatformCapabilities
import com.drdisagree.diskgram.presentation.preview.PreviewSequence
import com.drdisagree.diskgram.resources.Res
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val AVATAR_SIZE = 36.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenFile: (String, PreviewSequence) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenCollection: (CollectionType) -> Unit,
    onOpenBackupSettings: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    viewModel: HomeViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val pendingSync by viewModel.pendingSync.collectAsStateWithLifecycle()
    var confirmCancelBackup by remember { mutableStateOf<String?>(null) }
    var channelSearchQuery by remember { mutableStateOf("") }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    GlassScaffold(
        topBar = {
            GlassToolbar(scrollBehavior = scrollBehavior) {
                GlassToolbarTitle {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF43C7E8))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "DiskGram",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (state.appLockEnabled) {
                    GlassToolbarItem {
                        IconButton(onClick = viewModel::lockNow) {
                            Icon(Icons.Filled.Lock, contentDescription = "Bloquear")
                        }
                    }
                }
                state.activeChannel?.let { channel ->
                    val driveCount by viewModel.driveCount.collectAsStateWithLifecycle()
                    IconButton(
                        onClick = onOpenChannels,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        DriveAvatarSwitcher(
                            channel = channel,
                            canCycle = driveCount > 1,
                            onCycle = viewModel::cycleDrive,
                            size = AVATAR_SIZE,
                            contentDescription = "Canais"
                        )
                    }
                }
            }
        }
    ) { padding ->
        val listState = rememberLazyListState()
        
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0B111A),
                            Color(0xFF151F2B)
                        )
                    )
                ),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. QUICK SOURCE SHORTCUTS (PC, Celular, Canais, Galeria)
            item(key = "quick-shortcuts") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Origens de Mídia",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF43C7E8)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShortcutCard(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.Computer,
                            label = "PC",
                            count = "18"
                        ) { onOpenFolder("pc") }
                        ShortcutCard(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.PhoneAndroid,
                            label = "Celular",
                            count = "36"
                        ) { onOpenFolder("celular") }
                        ShortcutCard(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.Radio,
                            label = "Canais",
                            count = "${state.channels.size}"
                        ) { onOpenChannels() }
                    }
                }
            }

            // 2. BACKUP STATUS CARD (Compact & Sleek)
            if (LocalPlatformCapabilities.current.supportsAutoBackup) {
                item(key = "backup-card") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = Color(0xFF1A2E3F),
                        cornerRadius = 20.dp
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudSync,
                                        contentDescription = null,
                                        tint = Color(0xFF43C7E8)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "${state.notBackedUpCount} arquivos sem backup",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Sincronização em segundo plano ativa",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = viewModel::scanNow,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF43C7E8),
                                        contentColor = Color(0xFF0B111A)
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Fazer Backup")
                                }
                            }
                        }
                    }
                }
            }

            // 3. CHANNELS LIST (+80 Channels Organized)
            item(key = "channels-section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Canais Sincronizados (${state.channels.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onOpenChannels) {
                            Text("Ver todos", color = Color(0xFF43C7E8))
                        }
                    }

                    // Channel items (one by one, clean rows)
                    state.channels.take(6).forEach { channel ->
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenChannels() },
                            backgroundColor = Color(0xFF151F2B),
                            cornerRadius = 14.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF43C7E8).copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = channel.title.take(1).uppercase(),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color(0xFF43C7E8)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = channel.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${channel.fileCount} mídias indexadas",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 4. STORAGE & COLLECTIONS
            item(key = "storage-section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Armazenamento e Coleções",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    CollectionLinks(
                        showArchived = state.showArchivedSection,
                        showHidden = state.showHiddenSection,
                        activeTransferCount = state.activeTransferCount,
                        offlineBytes = state.offlineBytes,
                        onOpenCollection = onOpenCollection,
                        onOpenTransfers = onOpenTransfers,
                        onOpenTrash = onOpenTrash
                    )
                }
            }
        }
    }
}

@Composable
fun ShortcutCard(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: String,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = modifier.clickable(onClick = onClick),
        backgroundColor = Color(0xFF1C2A3A),
        cornerRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF43C7E8).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = Color(0xFF43C7E8),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = count,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
