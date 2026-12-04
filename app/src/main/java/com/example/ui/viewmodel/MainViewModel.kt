package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TransferHistoryEntity
import com.example.data.TransferHistoryRepository
import com.example.file.FileManager
import com.example.model.DevicePeer
import com.example.model.FileCategory
import com.example.model.ShareableFile
import com.example.model.TransferSessionState
import com.example.model.TransferStatus
import com.example.model.UserProfile
import com.example.network.DeviceDiscoveryManager
import com.example.network.FastTransferEngine
import com.example.network.NetworkUtils
import com.example.network.QrPairingData
import com.example.network.TransferProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppScreen {
    HOME,
    FILE_PICKER,
    DEVICE_DISCOVERY,
    RECEIVE,
    ACTIVE_TRANSFER,
    HISTORY,
    SETTINGS
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context = application.applicationContext
    private val historyRepository = TransferHistoryRepository.getInstance(context)
    private val fileManager = FileManager(context)
    private val discoveryManager = DeviceDiscoveryManager(context)
    val transferEngine = FastTransferEngine(context, historyRepository)

    // Current Screen
    private val _currentScreen = MutableStateFlow(AppScreen.HOME)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    // User Profile & Settings
    private val _userProfile = MutableStateFlow(
        UserProfile(
            deviceName = "Bolt-${android.os.Build.MODEL.take(8)}",
            avatarId = (Math.abs(android.os.Build.MODEL.hashCode()) % 6) + 1,
            pin = (1000..9999).random().toString()
        )
    )
    val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

    // Network Info
    private val _currentWifiSsid = MutableStateFlow("Local Wi-Fi")
    val currentWifiSsid: StateFlow<String> = _currentWifiSsid.asStateFlow()

    private val _localIpAddress = MutableStateFlow("127.0.0.1")
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    // File Browser
    private val _selectedCategory = MutableStateFlow(FileCategory.ALL)
    val selectedCategory: StateFlow<FileCategory> = _selectedCategory.asStateFlow()

    private val _categoryFiles = MutableStateFlow<List<ShareableFile>>(emptyList())
    val categoryFiles: StateFlow<List<ShareableFile>> = _categoryFiles.asStateFlow()

    private val _categoryCounts = MutableStateFlow<Map<FileCategory, Int>>(emptyMap())
    val categoryCounts: StateFlow<Map<FileCategory, Int>> = _categoryCounts.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilesCart = MutableStateFlow<List<ShareableFile>>(emptyList())
    val selectedFilesCart: StateFlow<List<ShareableFile>> = _selectedFilesCart.asStateFlow()

    private val _isLoadingFiles = MutableStateFlow(false)
    val isLoadingFiles: StateFlow<Boolean> = _isLoadingFiles.asStateFlow()

    // Discovery & Transfer
    val discoveredPeers: StateFlow<List<DevicePeer>> = discoveryManager.discoveredPeers
    val isScanning: StateFlow<Boolean> = discoveryManager.isScanning
    val sessionState: StateFlow<TransferSessionState> = transferEngine.sessionState

    // History from Room DB
    val allHistory: StateFlow<List<TransferHistoryEntity>> = historyRepository.allHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalSentBytes: StateFlow<Long?> = historyRepository.totalSentBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val totalReceivedBytes: StateFlow<Long?> = historyRepository.totalReceivedBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val maxSpeedBps: StateFlow<Long?> = historyRepository.maxSpeedBps
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // Pairing Info for QR display on Receive
    val qrPairingString: String
        get() {
            val data = QrPairingData(
                ipAddress = _localIpAddress.value,
                port = TransferProtocol.DEFAULT_TRANSFER_PORT,
                pin = _userProfile.value.pin,
                deviceName = _userProfile.value.deviceName,
                avatarId = _userProfile.value.avatarId,
                ssid = _currentWifiSsid.value
            )
            return data.toQrString()
        }

    init {
        refreshNetworkInfo()
        loadCategoryCounts()
        loadFilesForCategory(FileCategory.ALL)

        // Observe transfer state to automatically switch to Active Transfer screen if transfer started
        viewModelScope.launch {
            transferEngine.sessionState.collect { state ->
                if (state.status == TransferStatus.TRANSFERRING && _currentScreen.value != AppScreen.ACTIVE_TRANSFER) {
                    _currentScreen.value = AppScreen.ACTIVE_TRANSFER
                }
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _currentScreen.value = screen
        if (screen == AppScreen.DEVICE_DISCOVERY) {
            startDiscovery()
        } else if (screen == AppScreen.RECEIVE) {
            startReceiving()
        } else if (screen == AppScreen.HOME) {
            discoveryManager.stopDiscovery()
            refreshNetworkInfo()
            loadCategoryCounts()
        }
    }

    fun refreshNetworkInfo() {
        _localIpAddress.value = NetworkUtils.getLocalIpAddress()
        _currentWifiSsid.value = NetworkUtils.getWifiNetworkName(context)
    }

    fun selectCategory(category: FileCategory) {
        _selectedCategory.value = category
        loadFilesForCategory(category, _searchQuery.value)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        loadFilesForCategory(_selectedCategory.value, query)
    }

    fun toggleFileSelection(file: ShareableFile) {
        val current = _selectedFilesCart.value.toMutableList()
        val index = current.indexOfFirst { it.id == file.id }
        if (index >= 0) {
            current.removeAt(index)
        } else {
            current.add(file)
        }
        _selectedFilesCart.value = current
    }

    fun clearSelection() {
        _selectedFilesCart.value = emptyList()
    }

    fun isFileSelected(fileId: String): Boolean {
        return _selectedFilesCart.value.any { it.id == fileId }
    }

    fun loadFilesForCategory(category: FileCategory, query: String = "") {
        viewModelScope.launch {
            _isLoadingFiles.value = true
            val files = fileManager.getFilesForCategory(category, query)
            _categoryFiles.value = files
            _isLoadingFiles.value = false
        }
    }

    fun loadCategoryCounts() {
        viewModelScope.launch {
            _categoryCounts.value = fileManager.getCategoryCounts()
        }
    }

    fun startDiscovery() {
        refreshNetworkInfo()
        val profile = _userProfile.value
        discoveryManager.startDiscovery(
            myDeviceId = UUID.randomUUID().toString(),
            myDeviceName = profile.deviceName,
            myAvatarId = profile.avatarId,
            myPin = profile.pin
        )
    }

    fun stopDiscovery() {
        discoveryManager.stopDiscovery()
    }

    fun startReceiving() {
        refreshNetworkInfo()
        val profile = _userProfile.value
        transferEngine.startServer(
            myDeviceName = profile.deviceName,
            myAvatarId = profile.avatarId,
            myPin = profile.pin
        )
        // Also broadcast beacon so senders see receiver
        discoveryManager.startDiscovery(
            myDeviceId = UUID.randomUUID().toString(),
            myDeviceName = profile.deviceName,
            myAvatarId = profile.avatarId,
            myPin = profile.pin
        )
    }

    fun sendToPeer(peer: DevicePeer) {
        val files = _selectedFilesCart.value
        if (files.isEmpty()) return

        val profile = _userProfile.value
        transferEngine.startSenderTransfer(
            targetPeer = peer,
            selectedFiles = files,
            myDeviceName = profile.deviceName,
            myAvatarId = profile.avatarId,
            myPin = peer.pin.ifEmpty { profile.pin }
        )
        _currentScreen.value = AppScreen.ACTIVE_TRANSFER
    }

    fun connectViaQrCode(qrString: String) {
        val pairingData = QrPairingData.fromQrString(qrString) ?: return
        val peer = DevicePeer(
            id = "${pairingData.ipAddress}:${pairingData.port}",
            name = pairingData.deviceName,
            ipAddress = pairingData.ipAddress,
            port = pairingData.port,
            avatarId = pairingData.avatarId,
            pin = pairingData.pin
        )
        sendToPeer(peer)
    }

    fun connectViaManualIp(ip: String, pin: String = "") {
        val peer = DevicePeer(
            id = "$ip:8988",
            name = "Direct IP Peer",
            ipAddress = ip,
            port = 8988,
            avatarId = 1,
            pin = pin
        )
        sendToPeer(peer)
    }

    fun pauseTransfer() {
        transferEngine.pauseTransfer()
    }

    fun resumeTransfer() {
        transferEngine.resumeTransfer()
    }

    fun cancelTransfer() {
        transferEngine.cancelTransfer()
    }

    fun resetTransferSession() {
        transferEngine.resetSession()
        _selectedFilesCart.value = emptyList()
        _currentScreen.value = AppScreen.HOME
    }

    fun updateProfile(name: String, avatarId: Int, pin: String) {
        _userProfile.value = _userProfile.value.copy(
            deviceName = name,
            avatarId = avatarId,
            pin = pin
        )
    }

    fun toggleTheme(dark: Boolean) {
        _userProfile.value = _userProfile.value.copy(darkTheme = dark)
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearAll()
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            historyRepository.deleteHistory(id)
        }
    }
}
