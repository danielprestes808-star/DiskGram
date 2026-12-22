package com.drdisagree.diskgram.presentation.platform

import android.app.Activity
import android.os.Environment
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.BuildConfig
import com.drdisagree.diskgram.R
import com.drdisagree.diskgram.core.files.DocumentTreePaths
import com.drdisagree.diskgram.core.files.StandardBackupFolder
import com.drdisagree.diskgram.core.permissions.manifestPermission
import com.drdisagree.diskgram.core.permissions.openAllFilesAccess
import com.drdisagree.diskgram.core.permissions.openAppSettings
import com.drdisagree.diskgram.core.permissions.openBatteryOptimization
import com.drdisagree.diskgram.domain.model.AppTheme
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.presentation.applock.requireDeviceOwner
import com.drdisagree.diskgram.presentation.common.openLink
import com.drdisagree.diskgram.presentation.common.shareLocalFiles
import com.drdisagree.diskgram.presentation.components.FileSystemFolderPickerDialog
import com.drdisagree.diskgram.presentation.components.FolderListResult
import com.drdisagree.diskgram.presentation.components.LocalFolderItem
import com.drdisagree.diskgram.presentation.theme.DiskGramTheme
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

@Composable
fun ProvidePlatformActions(content: @Composable () -> Unit) {
    val capabilities = koinInject<PlatformCapabilities>()
    val settingsRepository = koinInject<SettingsRepository>()
    val context = LocalContext.current
    val activity = LocalActivity.current

    val prefs by settingsRepository.preferences.collectAsStateWithLifecycle(UserPreferences())
    val darkTheme = when (prefs.theme) {
        AppTheme.LIGHT -> false
        AppTheme.DARK, AppTheme.AMOLED -> true
        AppTheme.SYSTEM -> isSystemInDarkTheme()
    }

    val urlOpener = remember(context) { UrlOpener { url -> openLink(context, url) } }
    val telegramLinkOpener = remember(context) { AndroidTelegramLinkOpener(context) }

    var activeFolderPickerCallback by remember { mutableStateOf<((PickResult) -> Unit)?>(null) }

    val folderCallback = remember { CallbackHolder<PickResult>() }
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val path = uri?.let { DocumentTreePaths.treeToFilePath(context, it) }
        folderCallback.fire(
            when {
                uri == null -> PickResult.Canceled
                path == null -> PickResult.Unreadable
                else -> PickResult.Picked(path)
            }
        )
    }
    val folderPicker = remember {
        FolderPicker { onPicked ->
            activeFolderPickerCallback = onPicked
        }
    }

    val lanCallback = remember { CallbackHolder<Boolean>() }
    val lanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        lanCallback.fire(it)
    }
    val lanPermission = remember(context, lanLauncher) {
        NetworkPermission { done ->
            val permission = "android.permission.ACCESS_LOCAL_NETWORK"
            if (android.os.Build.VERSION.SDK_INT < 37 ||
                context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                done(true)
            } else {
                lanCallback.arm(done)
                lanLauncher.launch(permission)
            }
        }
    }
    val fileCallback = remember { CallbackHolder<PickResult>() }
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val path = uri?.let { DocumentTreePaths.documentToFilePath(context, it) }
        fileCallback.fire(
            when {
                uri == null -> PickResult.Canceled
                path == null -> PickResult.Unreadable
                else -> PickResult.Picked(path)
            }
        )
    }
    val filePicker = remember {
        FilePicker { onPicked ->
            fileCallback.arm(onPicked)
            fileLauncher.launch(arrayOf("*/*"))
        }
    }

    val imageCallback = remember { CallbackHolder<PickResult>() }
    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) {
            imageCallback.fire(PickResult.Canceled)
        } else {
            thread {
                val copy = File(context.cacheDir, "$PICKED_IMAGES_DIR/${System.currentTimeMillis()}")
                val copied = runCatching {
                    copy.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        copy.outputStream().use { output -> input.copyTo(output) }
                    } != null
                }.getOrDefault(false)
                imageCallback.fire(
                    if (copied) PickResult.Picked(copy.absolutePath) else PickResult.Unreadable
                )
            }
        }
    }
    val imagePicker = remember {
        ImagePicker { onPicked ->
            imageCallback.arm(onPicked)
            imageLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    val multiCallback = remember { CallbackHolder<List<String>>() }
    val multiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> multiCallback.fire(uris.map { it.toString() }) }
    val multiFilePicker = remember {
        MultiFilePicker { onPicked ->
            multiCallback.arm(onPicked)
            multiLauncher.launch(arrayOf("*/*"))
        }
    }

    val fileSharer = remember(context) {
        FileSharer { paths, mimeType, chooserTitle ->
            shareLocalFiles(context, paths, mimeType, chooserTitle)
        }
    }

    val consentCallback = remember { CallbackHolder<Boolean>() }
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        consentCallback.fire(result.resultCode == Activity.RESULT_OK)
    }
    val deleteConsentLauncher = remember {
        DeleteConsentLauncher { request, onResult ->
            consentCallback.arm(onResult)
            consentLauncher.launch(IntentSenderRequest.Builder(request).build())
        }
    }

    val permissionCallback = remember { CallbackHolder<Unit>() }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionCallback.fire(Unit) }
    val permissionRequester = remember {
        PermissionRequester { permissions, onDone ->
            val manifest = permissions.mapNotNull { it.manifestPermission }
            if (manifest.isEmpty()) {
                onDone()
            } else {
                permissionCallback.arm { onDone() }
                permissionLauncher.launch(manifest.toTypedArray())
            }
        }
    }

    val systemScreens = remember(context) {
        object : SystemScreens {
            override fun openAppSettings() = openAppSettings(context)
            override fun openAllFilesAccess() = openAllFilesAccess(context)
            override fun openBatteryOptimization() = openBatteryOptimization(context)
        }
    }

    val deviceOwnerGate = remember(activity) {
        DeviceOwnerGate { title, subtitle, onDenied, onConfirmed ->
            requireDeviceOwner(
                activity = activity as? FragmentActivity,
                title = title,
                subtitle = subtitle,
                onDenied = onDenied,
                onConfirmed = onConfirmed
            )
        }
    }

    val standardFolders = remember {
        StandardBackupFolder.entries.map { StandardFolderOption(it.labelRes, it.path) }
    }
    val appIcon: @Composable (Modifier) -> Unit = { modifier ->
        AsyncImage(
            model = R.mipmap.ic_launcher,
            contentDescription = null,
            modifier = modifier
        )
    }

    val externalStorageRoot = remember {
        Environment.getExternalStorageDirectory().absolutePath
    }

    CompositionLocalProvider(
        com.drdisagree.diskgram.presentation.home.LocalPairScanner provides { accept ->
            val context = LocalContext.current
            val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { photo ->
                if (photo != null) {
                    val result = runCatching {
                        val w = photo.width
                        val h = photo.height
                        val pixels = IntArray(w * h)
                        photo.getPixels(pixels, 0, w, 0, 0, w, h)
                        val source = com.google.zxing.RGBLuminanceSource(w, h, pixels)
                        val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
                        com.google.zxing.qrcode.QRCodeReader().decode(bitmap).text
                    }.getOrNull()
                    if (result != null && result.matches(Regex("DG1:[A-Z2-9]{12}"))) accept(result)
                    else android.widget.Toast.makeText(context, "Aproxime a câmera ou digite o código.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            androidx.compose.material3.TextButton({
                runCatching { camera.launch(null) }.onFailure {
                    android.widget.Toast.makeText(context, "Câmera indisponível. Digite o código.", android.widget.Toast.LENGTH_LONG).show()
                }
            }) { androidx.compose.material3.Text("Fotografar QR") }
        },
        com.drdisagree.diskgram.presentation.gallery.LocalChannelPlayer provides { playback ->
            var visible by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            com.drdisagree.diskgram.presentation.preview.MediaPlayer(
                content = com.drdisagree.diskgram.presentation.preview.PreviewContent.StreamedMedia(playback.remote, playback.audio),
                title = playback.item.name, fileId = playback.remote,
                dataSourceFactory = org.koin.compose.koinInject<com.drdisagree.diskgram.core.media.TelegramDataSourceFactory>(),
                isActivePage = true, playback = playback, controlsVisible = visible,
                onControlsVisibilityChanged = { visible = it }, modifier = Modifier.fillMaxSize()
            )
        },
        LocalAppIcon provides appIcon,
        LocalStandardFolders provides standardFolders,
        LocalUrlOpener provides urlOpener,
        LocalTelegramLinkOpener provides telegramLinkOpener,
        LocalFolderPicker provides folderPicker,
        LocalNetworkPermission provides lanPermission,
        LocalFilePicker provides filePicker,
        LocalImagePicker provides imagePicker,
        LocalMultiFilePicker provides multiFilePicker,
        LocalFileSharer provides fileSharer,
        LocalDeleteConsentLauncher provides deleteConsentLauncher,
        LocalPermissionRequester provides permissionRequester,
        LocalSystemScreens provides systemScreens,
        LocalDeviceOwnerGate provides deviceOwnerGate,
        LocalAppVersion provides BuildConfig.VERSION_NAME,
        LocalPlatformScreens provides AndroidPlatformScreens,
        LocalPlatformCapabilities provides capabilities,
        LocalLauncherIconOptions provides AndroidLauncherIconOptions.takeUnless { capabilities.usesRemoteControl }
    ) {
        content()

        activeFolderPickerCallback?.let { callback ->
            DiskGramTheme(darkTheme = darkTheme, themeColor = prefs.themeColor, themeStyle = prefs.themeStyle, amoled = prefs.theme == AppTheme.AMOLED) {
                FileSystemFolderPickerDialog(
                    rootPath = externalStorageRoot,
                    listSubfolders = { path ->
                        withContext(Dispatchers.IO) {
                            val dir = File(path)
                            val javaFiles = runCatching { dir.listFiles() }.getOrNull()
                            if (javaFiles == null) {
                                FolderListResult.Unreadable
                            } else {
                                val items = javaFiles.filter { it.isDirectory }
                                    .sortedBy { it.name.lowercase() }
                                    .map { LocalFolderItem(it.name, it.absolutePath) }
                                FolderListResult.Success(items)
                            }
                        }
                    },
                    createSubfolder = { parentPath, name ->
                        withContext(Dispatchers.IO) {
                            runCatching { File(parentPath, name).mkdir() }.getOrDefault(false)
                        }
                    },
                    onUseSaf = {
                        val cb = callback
                        activeFolderPickerCallback = null
                        folderCallback.arm(cb)
                        folderLauncher.launch(null)
                    },
                    onConfirm = { path ->
                        activeFolderPickerCallback = null
                        callback(PickResult.Picked(path))
                    },
                    onDismiss = {
                        activeFolderPickerCallback = null
                        callback(PickResult.Canceled)
                    }
                )
            }
        }
    }
}

private const val PICKED_IMAGES_DIR = "picked-images"
