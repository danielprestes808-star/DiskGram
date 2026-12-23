package com.drdisagree.diskgram.domain.model

data class UserPreferences(
    val settingsPins: Set<String> = emptySet(),
    val settingsHistory: String = "",
    val onboardingComplete: Boolean = false,
    val storageChatId: Long? = null,

    val autoBackupEnabled: Boolean = false,
    val instantBackupEnabled: Boolean = true,
    val startWithComputer: Boolean = true,
    val backupFolders: Set<String> = emptySet(),
    val backupWifiOnly: Boolean = false,
    val downloadDirectory: String? = null,
    val keepFolderStructure: Boolean = true,
    val backupChargingOnly: Boolean = false,
    val backupIntervalHours: Int = 24,
    val backupMaxFileSizeMb: Int = 0,

    val maxCacheSizeMb: Int = 1024,
    val trashAutoClearDays: Int = 30,

    val appLockEnabled: Boolean = false,
    val blockScreenCapture: Boolean = false,
    val autoLockTimeoutMinutes: Int = 5,
    val encryptFiles: Boolean = false,
    val deleteAfterUpload: Boolean = false,
    val encryptThumbnails: Boolean = false,
    val keyBackupCreated: Boolean = false,
    val folderOwnershipRepaired: Boolean = false,

    val theme: AppTheme = AppTheme.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val launcherIcon: LauncherIcon = LauncherIcon.CLASSIC,
    val themeColor: ThemeColor? = null,
    val startTab: String = "HOME",
    val galleryFirst: Boolean = false,
    val themeStyle: ThemeStyle = ThemeStyle.VIBRANT,
    val liquidGlass: Boolean = false,
    val liquidGlassBatterySaver: Boolean = true,
    val viewMode: ViewMode = ViewMode.GRID,
    val gridSize: Int = 3,
    val galleryViewMode: ViewMode = ViewMode.GRID,
    val galleryGridSize: Int = 3,
    val albumGridSize: Int = 3,
    val layoutDensity: LayoutDensity = LayoutDensity.COMFORTABLE,
    val showHiddenFiles: Boolean = true,
    val showArchivedFiles: Boolean = true,
    val showRecentFiles: Boolean = true,
    val linkPreviews: Boolean = true,
    val textPreviewScale: Float = 1f,

    val sortField: FileSortField = FileSortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASCENDING,
    val gallerySortField: FileSortField = FileSortField.DATE_TAKEN,
    val gallerySortDirection: SortDirection = SortDirection.DESCENDING,

    val backgroundPlayback: Boolean = false,
    val streamBeforeDownload: Boolean = true,
    val preferredAudioLanguage: String = "",
    val preferredSubtitleLanguage: String = "",

    val backupNotifications: Boolean = true,
    val failureNotifications: Boolean = true,

    val transferConcurrency: Int = 2,
    val transferRetryCount: Int = 3,
    val allowMeteredTransfers: Boolean = true,
    val debugLogging: Boolean = false,

    val updateCheckEnabled: Boolean = true,
    val lastUpdateCheckAt: Long = 0L,
    val notifiedUpdateVersion: String = "",
    val skippedUpdateVersion: String = "",

    val proxyEnabled: Boolean = false,
    val activeProxyId: String = ""
)

/** Keep labels only. No values, paths, credentials or account identifiers. */
internal fun UserPreferences.changedSettings(next: UserPreferences): List<String> = buildList {
    if (autoBackupEnabled != next.autoBackupEnabled) add("BACKUP|Backup automático")
    if (instantBackupEnabled != next.instantBackupEnabled) add("BACKUP|Backup instantâneo")
    if (backupWifiOnly != next.backupWifiOnly) add("BACKUP|Wi-Fi")
    if (backupChargingOnly != next.backupChargingOnly) add("BACKUP|Carregando")
    if (backupIntervalHours != next.backupIntervalHours) add("BACKUP|Intervalo")
    if (backupMaxFileSizeMb != next.backupMaxFileSizeMb) add("BACKUP|Tamanho máximo")
    if (keepFolderStructure != next.keepFolderStructure) add("BACKUP|Estrutura de pastas")
    if (deleteAfterUpload != next.deleteAfterUpload) add("BACKUP|Excluir após envio")
    if (startWithComputer != next.startWithComputer) add("BACKUP|Iniciar com o Windows")
    if (maxCacheSizeMb != next.maxCacheSizeMb) add("STORAGE|Cache")
    if (trashAutoClearDays != next.trashAutoClearDays) add("STORAGE|Lixeira")
    if (downloadDirectory != next.downloadDirectory) add("STORAGE|Downloads")
    if (appLockEnabled != next.appLockEnabled) add("SECURITY|Bloqueio")
    if (blockScreenCapture != next.blockScreenCapture) add("SECURITY|Capturas de tela")
    if (autoLockTimeoutMinutes != next.autoLockTimeoutMinutes) add("SECURITY|Bloqueio automático")
    if (encryptFiles != next.encryptFiles) add("SECURITY|Criptografia")
    if (encryptThumbnails != next.encryptThumbnails) add("SECURITY|Miniaturas protegidas")
    if (theme != next.theme) add("APPEARANCE|Tema")
    if (themeColor != next.themeColor) add("APPEARANCE|Cor")
    if (themeStyle != next.themeStyle) add("APPEARANCE|Estilo")
    if (language != next.language) add("APPEARANCE|Idioma")
    if (launcherIcon != next.launcherIcon) add("APPEARANCE|Ícone")
    if (galleryFirst != next.galleryFirst) add("APPEARANCE|Ordem das abas")
    if (startTab != next.startTab) add("APPEARANCE|Tela inicial")
    if (galleryViewMode != next.galleryViewMode) add("APPEARANCE|Visualização da galeria")
    if (galleryGridSize != next.galleryGridSize) add("APPEARANCE|Grade da galeria")
    if (albumGridSize != next.albumGridSize) add("APPEARANCE|Grade de álbuns")
    if (liquidGlass != next.liquidGlass) add("APPEARANCE|Vidro")
    if (liquidGlassBatterySaver != next.liquidGlassBatterySaver) add("APPEARANCE|Economia de bateria")
    if (layoutDensity != next.layoutDensity) add("APPEARANCE|Densidade")
    if (viewMode != next.viewMode) add("APPEARANCE|Visualização de arquivos")
    if (gridSize != next.gridSize) add("APPEARANCE|Grade de arquivos")
    if (showHiddenFiles != next.showHiddenFiles) add("APPEARANCE|Ocultos")
    if (showArchivedFiles != next.showArchivedFiles) add("APPEARANCE|Arquivados")
    if (showRecentFiles != next.showRecentFiles) add("APPEARANCE|Recentes")
    if (linkPreviews != next.linkPreviews) add("APPEARANCE|Prévia de links")
    if (backgroundPlayback != next.backgroundPlayback) add("PLAYBACK|Reprodução em segundo plano")
    if (streamBeforeDownload != next.streamBeforeDownload) add("PLAYBACK|Streaming")
    if (preferredAudioLanguage != next.preferredAudioLanguage) add("PLAYBACK|Idioma do áudio")
    if (preferredSubtitleLanguage != next.preferredSubtitleLanguage) add("PLAYBACK|Legendas")
    if (backupNotifications != next.backupNotifications) add("NOTIFICATIONS|Avisos de backup")
    if (failureNotifications != next.failureNotifications) add("NOTIFICATIONS|Avisos de falhas")
    if (transferConcurrency != next.transferConcurrency) add("ADVANCED|Transferências simultâneas")
    if (transferRetryCount != next.transferRetryCount) add("ADVANCED|Novas tentativas")
    if (allowMeteredTransfers != next.allowMeteredTransfers) add("ADVANCED|Dados móveis")
    if (debugLogging != next.debugLogging) add("ADVANCED|Diagnóstico")
    if (updateCheckEnabled != next.updateCheckEnabled) add("ADVANCED|Atualizações")
    if (proxyEnabled != next.proxyEnabled) add("ADVANCED|Proxy")
}
