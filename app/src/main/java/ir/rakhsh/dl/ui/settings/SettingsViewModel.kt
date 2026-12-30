package ir.rakhsh.dl.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.data.prefs.AccentColor
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.SortOrder
import ir.rakhsh.dl.data.prefs.SpeedPreset
import ir.rakhsh.dl.data.prefs.ThemeMode
import ir.rakhsh.dl.data.prefs.UserAgentMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val storageLabel: String get() = container.storage.publicFolderLabel()

    val freeSpaceBytes: Long get() = container.storage.freeSpaceBytes()

    fun applyPreset(preset: SpeedPreset) = viewModelScope.launch {
        container.settings.setMaxConcurrent(preset.concurrent)
        container.settings.setConnections(preset.connections)
        container.settings.setBufferSizeKb(preset.bufferKb)
    }

    fun setMaxConcurrent(value: Int) = viewModelScope.launch {
        container.settings.setMaxConcurrent(value)
    }

    fun setConnections(value: Int) = viewModelScope.launch {
        container.settings.setConnections(value)
    }

    fun setRetryAttempts(value: Int) = viewModelScope.launch {
        container.settings.setRetryAttempts(value)
    }

    fun setBufferSizeKb(value: Int) = viewModelScope.launch {
        container.settings.setBufferSizeKb(value)
    }

    fun setWifiOnly(value: Boolean) = viewModelScope.launch {
        container.settings.setWifiOnly(value)
    }

    fun setSpeedLimit(value: Int) = viewModelScope.launch {
        container.settings.setSpeedLimitKbps(value)
    }

    fun setBackgroundSpeedLimit(value: Int) = viewModelScope.launch {
        container.settings.setBackgroundSpeedLimitKbps(value)
    }

    fun setPartSize(value: Int) = viewModelScope.launch {
        container.settings.setPartSizeKb(value)
    }

    fun setSmartSplit(value: Boolean) = viewModelScope.launch {
        container.settings.setSmartSplit(value)
    }

    fun setDynamicSplit(value: Boolean) = viewModelScope.launch {
        container.settings.setDynamicSplit(value)
    }

    fun setRemoveAfterComplete(value: Boolean) = viewModelScope.launch {
        container.settings.setRemoveAfterComplete(value)
    }

    fun setNotifyOnComplete(value: Boolean) = viewModelScope.launch {
        container.settings.setNotifyOnComplete(value)
    }

    fun setFontScale(value: Float) = viewModelScope.launch {
        container.settings.setFontScale(value)
    }

    fun setProxyBypass(value: String) = viewModelScope.launch {
        container.settings.setProxyBypass(value)
    }

    fun setSiteConnections(value: String) = viewModelScope.launch {
        container.settings.setSiteConnections(value)
    }

    fun setSiteHeaders(value: String) = viewModelScope.launch {
        container.settings.setSiteHeaders(value)
    }

    fun setAutoResume(value: Boolean) = viewModelScope.launch {
        container.settings.setAutoResume(value)
    }

    fun setUserAgentMode(value: UserAgentMode) = viewModelScope.launch {
        container.settings.setUserAgentMode(value)
    }

    fun setCustomUserAgent(value: String) = viewModelScope.launch {
        container.settings.setCustomUserAgent(value)
    }

    fun setSortOrder(value: SortOrder) = viewModelScope.launch {
        container.settings.setSortOrder(value)
    }

    fun setCompactList(value: Boolean) = viewModelScope.launch {
        container.settings.setCompactList(value)
    }

    fun setConfirmDelete(value: Boolean) = viewModelScope.launch {
        container.settings.setConfirmDelete(value)
    }

    fun setTheme(value: ThemeMode) = viewModelScope.launch {
        container.settings.setThemeMode(value)
    }

    fun setAccent(value: AccentColor) = viewModelScope.launch {
        container.settings.setAccent(value)
    }

    fun setDynamicColor(value: Boolean) = viewModelScope.launch {
        container.settings.setDynamicColor(value)
    }

    fun setAmoled(value: Boolean) = viewModelScope.launch {
        container.settings.setAmoled(value)
    }

    fun setNotify(value: Boolean) = viewModelScope.launch {
        container.settings.setNotifyProgress(value)
    }

    fun setVibrate(value: Boolean) = viewModelScope.launch {
        container.settings.setVibrate(value)
    }

    fun setSound(value: Boolean) = viewModelScope.launch {
        container.settings.setSound(value)
    }

    fun setHlsMaxHeight(value: Int) = viewModelScope.launch {
        container.settings.setHlsMaxHeight(value)
    }

    fun setOpenAfterComplete(value: Boolean) = viewModelScope.launch {
        container.settings.setOpenAfterComplete(value)
    }

    fun setClipboard(value: Boolean) = viewModelScope.launch {
        container.settings.setClipboardPrompt(value)
    }

    fun setScheduleEnabled(value: Boolean) = viewModelScope.launch {
        container.settings.setScheduleEnabled(value)
        // Never resumeAll here: that would wake rows the user paused on purpose.
        container.manager.pump()
    }

    fun setScheduleStart(value: Int) = viewModelScope.launch {
        container.settings.setScheduleStartHour(value)
    }

    fun setScheduleEnd(value: Int) = viewModelScope.launch {
        container.settings.setScheduleEndHour(value)
    }

    fun setChargeOnly(value: Boolean) = viewModelScope.launch {
        container.settings.setChargeOnly(value)
        container.manager.pump()
    }

    fun setDownloadFolder(value: String) = viewModelScope.launch {
        container.settings.setDownloadFolder(value)
    }

    fun setCategoryFolders(value: Boolean) = viewModelScope.launch {
        container.settings.setCategoryFolders(value)
    }

    fun setDownloadTree(uri: String) = viewModelScope.launch {
        container.settings.setDownloadTreeUri(uri)
    }

    fun setProxy(config: ir.rakhsh.dl.data.prefs.ProxyConfig) = viewModelScope.launch {
        container.settings.setProxy(config)
    }

    fun setQuickCapture(value: Boolean) = viewModelScope.launch {
        container.settings.setQuickCapture(value)
    }

    fun setScheduleDays(days: Set<Int>) = viewModelScope.launch {
        container.settings.setScheduleDays(days)
    }

    fun setSiteFolders(json: String) = viewModelScope.launch {
        container.settings.setSiteFolders(json)
    }

    fun setWebDav(url: String, user: String, password: String) = viewModelScope.launch {
        container.settings.setWebDav(url, user, password)
    }

    fun setCloud(baseUrl: String, token: String) = viewModelScope.launch {
        container.settings.setCloud(baseUrl, token)
    }

    fun resetToDefaults() = viewModelScope.launch {
        container.settings.resetToDefaults()
    }
}
