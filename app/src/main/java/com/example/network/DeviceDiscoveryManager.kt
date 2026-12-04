package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import com.example.model.ConnectionType
import com.example.model.DevicePeer
import com.example.model.PeerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.charset.StandardCharsets

class DeviceDiscoveryManager(private val context: Context) {

    private val _discoveredPeers = MutableStateFlow<List<DevicePeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DevicePeer>> = _discoveredPeers.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var broadcastJob: Job? = null
    private var listenJob: Job? = null
    private var udpSocket: DatagramSocket? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val serviceType = "_boltshare._tcp."
    private val scope = CoroutineScope(Dispatchers.IO)

    fun startDiscovery(
        myDeviceId: String,
        myDeviceName: String,
        myAvatarId: Int,
        myPin: String,
        myPort: Int = TransferProtocol.DEFAULT_TRANSFER_PORT
    ) {
        if (_isScanning.value) return
        _isScanning.value = true
        _discoveredPeers.value = emptyList()

        startUdpListener(myDeviceId)
        startUdpBeacon(myDeviceId, myDeviceName, myAvatarId, myPin, myPort)
        startNsdRegistration(myDeviceName, myPort)
        startNsdDiscovery(myDeviceId)
    }

    fun stopDiscovery() {
        _isScanning.value = false
        broadcastJob?.cancel()
        broadcastJob = null
        listenJob?.cancel()
        listenJob = null

        try {
            udpSocket?.close()
            udpSocket = null
        } catch (e: Exception) {
            Log.e("Discovery", "Error closing UDP socket", e)
        }

        stopNsd()
    }

    private fun startUdpBeacon(
        myDeviceId: String,
        myDeviceName: String,
        myAvatarId: Int,
        myPin: String,
        myPort: Int
    ) {
        broadcastJob = scope.launch {
            while (isActive && _isScanning.value) {
                try {
                    val ip = NetworkUtils.getLocalIpAddress()
                    val beaconMsg = "BOLTSHARE_BEACON|$myDeviceId|$myDeviceName|$myAvatarId|$ip|$myPort|$myPin"
                    val bytes = beaconMsg.toByteArray(StandardCharsets.UTF_8)

                    // Send to standard broadcast 255.255.255.255
                    val socket = DatagramSocket()
                    socket.broadcast = true
                    val packet = DatagramPacket(
                        bytes,
                        bytes.size,
                        InetAddress.getByName("255.255.255.255"),
                        TransferProtocol.DISCOVERY_PORT
                    )
                    socket.send(packet)
                    socket.close()
                } catch (e: Exception) {
                    Log.d("Discovery", "Beacon send error: ${e.message}")
                }
                delay(1200)
            }
        }
    }

    private fun startUdpListener(myDeviceId: String) {
        listenJob = scope.launch {
            try {
                udpSocket = DatagramSocket(TransferProtocol.DISCOVERY_PORT).apply {
                    broadcast = true
                    reuseAddress = true
                }
                val buffer = ByteArray(1024)

                while (isActive && _isScanning.value) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        udpSocket?.receive(packet)
                        val message = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                        if (message.startsWith("BOLTSHARE_BEACON|")) {
                            val parts = message.split("|")
                            if (parts.size >= 7) {
                                val peerId = parts[1]
                                val peerName = parts[2]
                                val avatarId = parts[3].toIntOrNull() ?: 1
                                val peerIp = if (parts[4] != "127.0.0.1") parts[4] else packet.address.hostAddress ?: parts[4]
                                val peerPort = parts[5].toIntOrNull() ?: TransferProtocol.DEFAULT_TRANSFER_PORT
                                val peerPin = parts[6]

                                if (peerId != myDeviceId) {
                                    val peer = DevicePeer(
                                        id = peerId,
                                        name = peerName,
                                        ipAddress = peerIp,
                                        port = peerPort,
                                        avatarId = avatarId,
                                        connectionType = if (peerIp.startsWith("192.168.49.")) ConnectionType.WIFI_DIRECT else ConnectionType.LOCAL_WIFI,
                                        status = PeerStatus.AVAILABLE,
                                        pin = peerPin
                                    )
                                    addOrUpdatePeer(peer)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        // socket closed or timeout
                    }
                }
            } catch (e: Exception) {
                Log.d("Discovery", "UDP listener error: ${e.message}")
            }
        }
    }

    private fun startNsdRegistration(deviceName: String, port: Int) {
        try {
            nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "BoltShare-$deviceName"
                serviceType = this@DeviceDiscoveryManager.serviceType
                setPort(port)
            }
            registrationListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
            }
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        } catch (e: Exception) {
            Log.d("Discovery", "NSD register error: ${e.message}")
        }
    }

    private fun startNsdDiscovery(myDeviceId: String) {
        try {
            discoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String?) {}
                override fun onServiceFound(service: NsdServiceInfo?) {
                    if (service?.serviceType?.contains("boltshare") == true) {
                        nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                            override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                                val host = serviceInfo?.host?.hostAddress ?: return
                                val port = serviceInfo.port
                                val name = serviceInfo.serviceName.removePrefix("BoltShare-")
                                val peer = DevicePeer(
                                    id = "$host:$port",
                                    name = name,
                                    ipAddress = host,
                                    port = port,
                                    avatarId = (Math.abs(name.hashCode()) % 6) + 1,
                                    connectionType = ConnectionType.LOCAL_WIFI,
                                    status = PeerStatus.AVAILABLE
                                )
                                addOrUpdatePeer(peer)
                            }
                        })
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            }
            nsdManager?.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            Log.d("Discovery", "NSD discover error: ${e.message}")
        }
    }

    private fun stopNsd() {
        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (e: Exception) {
            Log.d("Discovery", "NSD cleanup error: ${e.message}")
        }
        registrationListener = null
        discoveryListener = null
    }

    private fun addOrUpdatePeer(peer: DevicePeer) {
        val current = _discoveredPeers.value.toMutableList()
        val index = current.indexOfFirst { it.id == peer.id || it.ipAddress == peer.ipAddress }
        if (index >= 0) {
            current[index] = peer
        } else {
            current.add(peer)
        }
        _discoveredPeers.value = current
    }

    fun addManualPeer(ip: String, port: Int = TransferProtocol.DEFAULT_TRANSFER_PORT, name: String = "Direct Device", pin: String = "") {
        val peer = DevicePeer(
            id = "$ip:$port",
            name = name,
            ipAddress = ip,
            port = port,
            avatarId = 1,
            connectionType = ConnectionType.LOCAL_WIFI,
            status = PeerStatus.AVAILABLE,
            pin = pin
        )
        addOrUpdatePeer(peer)
    }
}
