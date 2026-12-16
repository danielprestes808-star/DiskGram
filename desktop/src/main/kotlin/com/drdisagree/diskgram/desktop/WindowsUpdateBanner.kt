package com.drdisagree.diskgram.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.security.AppLockManager
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.model.BackupSessionStatus
import com.drdisagree.diskgram.domain.repository.BackupRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.java.KoinJavaComponent.getKoin

@Composable
internal fun WindowsUpdateBanner(
    updates: WindowsUpdateInstaller, version: String?, visible: Boolean, mount: MountState?,
    later: () -> Unit
) {
    val failure = remember { File(updates.directory, "failed-restart") }
    var previousFailure by remember { mutableStateOf(failure.isFile) }
    if (!previousFailure && (version == null || !visible)) return
    val services = getKoin()
    val locked by services.get<AppLockManager>().locked.collectAsState()
    if (locked) return
    val count by remember { services.get<TransferRepository>().observeActiveCount() }.collectAsState(-1)
    val backup by remember { services.get<BackupRepository>().observeActiveSession() }.collectAsState(null)
    val channels by services.get<ChannelBackups>().status.collectAsState()
    val busy = count != 0 || backup?.status == BackupSessionStatus.RUNNING || channels.busy || mount?.busy == true
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf(false) }
    var failed by remember(version) { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when {
                previousFailure -> "A instalação anterior falhou. Confira Ajustes → Sobre."
                starting -> "Verificando o pacote…"
                failed -> "Não foi possível iniciar a atualização. Confira Ajustes → Sobre."
                busy -> "Atualização pronta. Aguarde a conclusão das transferências e da sincronização."
                else -> "DiskGram $version pronto. Salve seu trabalho antes do reinício."
            }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (!previousFailure) Button(enabled = !busy && !starting, onClick = {
                starting = true
                scope.launch {
                    val accepted = withContext(Dispatchers.IO) {
                        runCatching { updates.requestRestart() }.getOrDefault(false)
                    }
                    if (!accepted) {
                        failed = true
                        starting = false
                    }
                }
            }) { Text("Atualizar e reabrir") }
            TextButton(enabled = !starting, onClick = {
                if (previousFailure) {
                    failure.delete()
                    previousFailure = false
                } else later()
            }) { Text(if (previousFailure) "Fechar" else "Ao sair") }
        }
    }
}
