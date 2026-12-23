package com.drdisagree.diskgram.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.presentation.navigation.Route
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.presentation.components.VerticalScrollbar
import com.drdisagree.diskgram.presentation.components.glass.GlassScaffold
import com.drdisagree.diskgram.presentation.components.glass.GlassToolbarItem
import com.drdisagree.diskgram.presentation.components.glass.GlassToolbarTitle
import com.drdisagree.diskgram.presentation.components.liftedTopAppBarColors
import com.drdisagree.diskgram.presentation.components.rememberToolbarLift
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import com.drdisagree.diskgram.presentation.platform.LocalPlatformCapabilities
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.common_back
import com.drdisagree.diskgram.resources.settings
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: (() -> Unit)?,
    suggested: SettingsSectionType?,
    navigate: (Route) -> Unit,
    repository: SettingsRepository = koinInject(),
    onOpenSection: (SettingsSectionType) -> Unit
) {
    val prefs by repository.preferences.collectAsStateWithLifecycle(UserPreferences())
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val lifted by rememberToolbarLift(scrollState)

    GlassScaffold(
        topBar = {
            TopAppBar(
                colors = liftedTopAppBarColors(lifted),
                title = {
                    GlassToolbarTitle { Text(stringResource(Res.string.settings)) }
                },
                navigationIcon = {
                    onBack?.let {
                        GlassToolbarItem {
                            IconButton(onClick = it) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(Res.string.common_back)
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Spacer(Modifier.height(padding.calculateTopPadding() + 8.dp))
                val capabilities = LocalPlatformCapabilities.current
                val hiddenSections = buildSet {
                    if (!capabilities.supportsAutoBackup) add(SettingsSectionType.BACKUP)
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    singleLine = true, label = { Text("Pesquisar ajustes") },
                    placeholder = { Text("Ex. Wi-Fi, player, segurança") },
                    trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("Limpar") } })
                val matches = mutableListOf<SettingsSectionType>()
                for (section in SettingsSectionType.entries) {
                    if (section in hiddenSections) continue
                    val caption = stringResource(section.titleRes) + " " + stringResource(section.subtitleRes)
                    if (settingsMatch(query, caption + " " + section.keywords())) matches.add(section)
                }
                if (query.isBlank() && suggested != null && suggested in matches) {
                    FilledTonalButton({ onOpenSection(suggested) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Nesta tela · " + stringResource(suggested.titleRes))
                    }
                }
                if (query.isBlank() && prefs.settingsHistory.isNotBlank()) {
                    TextButton({ history = !history }, Modifier.padding(horizontal = 12.dp)) {
                        Text(if (history) "Ocultar histórico" else "Últimos ajustes alterados")
                    }
                    if (history) prefs.settingsHistory.lines().forEach { change ->
                        val section = matches.find { it.name == change.substringBefore('|') }
                        if (section != null) TextButton({ onOpenSection(section) }, Modifier.padding(horizontal = 16.dp)) {
                            Text(stringResource(section.titleRes) + " · " + change.substringAfter('|'))
                        }
                    }
                }
                val favorites = matches.filter { it.name in prefs.settingsPins }
                val blocks = listOf("Favoritos" to favorites, "Configurações" to matches.filterNot { it in favorites })
                for ((title, sections) in blocks) {
                    if (sections.isEmpty()) continue
                    Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    SettingsGroup {
                        sections.forEach { section ->
                            add { SectionRow(section, prefs, section in favorites, {
                                scope.launch {
                                    repository.update { p ->
                                        p.copy(settingsPins = if (section.name in p.settingsPins)
                                            p.settingsPins - section.name else p.settingsPins + section.name)
                                    }
                                }
                            }) { onOpenSection(section) } }
                        }
                    }
                }
                val links = listOf(
                    "Sincronização e canais" to Route.ChannelSync,
                    "Dispositivos e DiskGram Connect" to Route.Devices,
                    "Unidades de armazenamento" to Route.Channels,
                    "Conectividade e proxy" to Route.Proxy,
                    "Atividade de transferências" to Route.Transfers,
                    "Galeria e coleções" to Route.Gallery
                ).filter { settingsMatch(query, it.first) }
                if (links.isNotEmpty()) {
                    Text("Atalhos", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    links.forEach { (label, route) ->
                        TextButton({ navigate(route) }, Modifier.padding(horizontal = 12.dp)) { Text(label) }
                    }
                } else if (matches.isEmpty()) Text("Nenhum ajuste encontrado", Modifier.padding(16.dp))
                Spacer(
                    Modifier.height(
                        24.dp + padding.calculateBottomPadding() + LocalBottomBarInset.current
                    )
                )
            }
            VerticalScrollbar(scrollState, PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()))
        }
    }
}

@Composable
private fun SectionRow(section: SettingsSectionType, prefs: UserPreferences, pinned: Boolean, pin: () -> Unit, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer
                    )),
                    shape = MaterialTheme.shapes.medium
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = section.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(section.titleRes), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(section.subtitleRes) + when (section) {
                    SettingsSectionType.BACKUP -> if (prefs.autoBackupEnabled) " · Automático ativo" else " · Automático desligado"
                    SettingsSectionType.SECURITY -> if (prefs.appLockEnabled) " · Bloqueio ativo" else " · Bloqueio desligado"
                    SettingsSectionType.PLAYBACK -> if (prefs.streamBeforeDownload) " · Streaming ativo" else " · Streaming desligado"
                    SettingsSectionType.NOTIFICATIONS -> if (prefs.failureNotifications) " · Alertas de falha ativos" else " · Alertas de falha desligados"
                    else -> ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(pin) {
            Icon(if (pinned) Icons.Filled.Star else Icons.Outlined.StarOutline,
                if (pinned) "Remover dos favoritos" else "Favoritar " + stringResource(section.titleRes),
                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal val LocalSettingsShortcut = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun SettingsShortcut() {
    IconButton(LocalSettingsShortcut.current) {
        Icon(Icons.Filled.Settings, "Ajustes", tint = MaterialTheme.colorScheme.onSurface)
    }
}

internal fun settingsMatch(query: String, label: String): Boolean {
    fun normalize(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace("-", "")
    val source = normalize(label)
    return normalize(query).split(' ').all { it in source }
}

private fun SettingsSectionType.keywords() = when (this) {
    SettingsSectionType.ACCOUNT -> "telegram conta perfil sessões sair"
    SettingsSectionType.BACKUP -> "pastas frequência automático wi-fi carregar bateria intervalo exclusões tamanho sincronização"
    SettingsSectionType.STORAGE -> "downloads cache lixeira espaço arquivos offline"
    SettingsSectionType.PERMISSIONS -> "acesso fotos áudio vídeos android permissões"
    SettingsSectionType.SECURITY -> "senha bloqueio biometria captura criptografia chave recuperação"
    SettingsSectionType.APPEARANCE -> "galeria tema cor grade idioma tela inicial ícone densidade arquivos recentes"
    SettingsSectionType.PLAYBACK -> "player áudio vídeo segundo plano streaming reprodução"
    SettingsSectionType.NOTIFICATIONS -> "avisos alertas falhas backup notificações"
    SettingsSectionType.ADVANCED -> "diagnóstico logs proxy transferências tentativas dados móveis rede"
    SettingsSectionType.ABOUT -> "atualizações versão ajuda"
}
