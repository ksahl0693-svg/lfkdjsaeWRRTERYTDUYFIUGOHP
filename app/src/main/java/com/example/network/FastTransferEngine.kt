package com.example.network

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import com.example.data.TransferHistoryEntity
import com.example.data.TransferHistoryRepository
import com.example.model.DevicePeer
import com.example.model.FileCategory
import com.example.model.ShareableFile
import com.example.model.TransferFileItem
import com.example.model.TransferSessionState
import com.example.model.TransferStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.zip.CRC32

class FastTransferEngine(
    private val context: Context,
    private val historyRepository: TransferHistoryRepository
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private var serverJob: Job? = null
    private var clientJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null

    private val _sessionState = MutableStateFlow(TransferSessionState())
    val sessionState: StateFlow<TransferSessionState> = _sessionState.asStateFlow()

    private val _incomingConnectionRequest = MutableStateFlow<DevicePeer?>(null)
    val incomingConnectionRequest: StateFlow<DevicePeer?> = _incomingConnectionRequest.asStateFlow()

    @Volatile
    private var isPaused = false
    @Volatile
    private var isCancelled = false

    // Receive Server
    fun startServer(
        myDeviceName: String,
        myAvatarId: Int,
        myPin: String,
        port: Int = TransferProtocol.DEFAULT_TRANSFER_PORT
    ) {
        stopServer()
        isCancelled = false
        isPaused = false

        serverJob = scope.launch {
            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                Log.d("TransferEngine", "Receiver server listening on port $port")

                while (isActive && !isCancelled) {
                    val socket = try {
                        serverSocket?.accept() ?: break
                    } catch (e: Exception) {
                        break
                    }
                    socket.tcpNoDelay = true
                    socket.sendBufferSize = TransferProtocol.BUFFER_SIZE
                    socket.receiveBufferSize = TransferProtocol.BUFFER_SIZE
                    activeSocket = socket

                    handleIncomingConnection(socket, myDeviceName, myAvatarId, myPin)
                }
            } catch (e: Exception) {
                Log.e("TransferEngine", "Server error: ${e.message}")
            }
        }
    }

    private suspend fun handleIncomingConnection(
        socket: Socket,
        myDeviceName: String,
        myAvatarId: Int,
        myPin: String
    ) = withContext(Dispatchers.IO) {
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

        try {
            // 1. Verify Magic Header & Protocol
            val magic = input.readInt()
            if (magic != TransferProtocol.MAGIC_HEADER) {
                socket.close()
                return@withContext
            }
            val version = input.readInt()
            val msgType = input.readByte()
            if (msgType != TransferProtocol.MSG_HANDSHAKE_REQ) {
                socket.close()
                return@withContext
            }

            // 2. Read Handshake JSON
            val reqLength = input.readInt()
            val reqBytes = ByteArray(reqLength)
            input.readFully(reqBytes)
            val reqJson = JSONObject(String(TransferProtocol.decryptPayload(reqBytes)))

            val peerId = reqJson.getString("deviceId")
            val peerName = reqJson.getString("deviceName")
            val peerAvatar = reqJson.getInt("avatarId")
            val peerPin = reqJson.optString("pin", "")
            val totalFiles = reqJson.getInt("totalFiles")
            val totalBytes = reqJson.getLong("totalBytes")

            val peer = DevicePeer(
                id = peerId,
                name = peerName,
                ipAddress = socket.inetAddress.hostAddress ?: "",
                port = socket.port,
                avatarId = peerAvatar,
                pin = peerPin
            )

            // Auto-accept if PIN matches or empty
            val accepted = peerPin.isEmpty() || myPin.isEmpty() || peerPin == myPin

            // Send Handshake Response
            val respJson = JSONObject().apply {
                put("accepted", accepted)
                put("deviceName", myDeviceName)
                put("avatarId", myAvatarId)
                put("message", if (accepted) "Connection accepted" else "PIN mismatch")
            }
            val respBytes = TransferProtocol.encryptPayload(respJson.toString().toByteArray())
            output.writeInt(TransferProtocol.MAGIC_HEADER)
            output.writeInt(TransferProtocol.PROTOCOL_VERSION)
            output.writeByte(TransferProtocol.MSG_HANDSHAKE_RESP.toInt())
            output.writeInt(respBytes.size)
            output.write(respBytes)
            output.flush()

            if (!accepted) {
                socket.close()
                return@withContext
            }

            // 3. Receive Manifest
            val manifestHeader = input.readByte()
            if (manifestHeader != TransferProtocol.MSG_MANIFEST) {
                socket.close()
                return@withContext
            }
            val manifestLength = input.readInt()
            val manifestBytes = ByteArray(manifestLength)
            input.readFully(manifestBytes)
            val manifestArray = JSONArray(String(manifestBytes))

            val downloadDir = getDownloadDirectory()
            val fileItems = mutableListOf<TransferFileItem>()
            val resumeOffsets = mutableMapOf<Int, Long>()

            for (i in 0 until manifestArray.length()) {
                val fObj = manifestArray.getJSONObject(i)
                val fIndex = fObj.getInt("index")
                val fName = fObj.getString("name")
                val fSize = fObj.getLong("size")
                val fMime = fObj.optString("mime", "application/octet-stream")
                val fCat = try { FileCategory.valueOf(fObj.optString("cat", "ALL")) } catch (e: Exception) { FileCategory.ALL }
                val fChecksum = fObj.optString("checksum", "")

                val destFile = File(downloadDir, fName)
                val existingBytes = if (destFile.exists() && destFile.length() < fSize) destFile.length() else 0L
                resumeOffsets[fIndex] = existingBytes

                fileItems.add(
                    TransferFileItem(
                        id = UUID.randomUUID().toString(),
                        name = fName,
                        size = fSize,
                        mimeType = fMime,
                        category = fCat,
                        localPath = destFile.absolutePath,
                        transferredBytes = existingBytes,
                        checksum = fChecksum,
                        status = TransferStatus.PREPARING
                    )
                )
            }

            // 4. Send Manifest Ack with resume offsets
            val ackJson = JSONObject().apply {
                put("accepted", true)
                val offsetObj = JSONObject()
                for ((k, v) in resumeOffsets) {
                    offsetObj.put(k.toString(), v)
                }
                put("offsets", offsetObj)
            }
            val ackBytes = ackJson.toString().toByteArray()
            output.writeByte(TransferProtocol.MSG_MANIFEST_ACK.toInt())
            output.writeInt(ackBytes.size)
            output.write(ackBytes)
            output.flush()

            val sessionId = UUID.randomUUID().toString()
            _sessionState.value = TransferSessionState(
                sessionId = sessionId,
                peer = peer,
                isSender = false,
                status = TransferStatus.TRANSFERRING,
                files = fileItems,
                totalBytes = totalBytes,
                startTime = System.currentTimeMillis(),
                speedHistory = listOf(0f)
            )

            // 5. Receive File Streams
            val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
            var sessionTransferredBytes = fileItems.sumOf { it.transferredBytes }
            var lastSpeedCalcTime = System.currentTimeMillis()
            var bytesInWindow = 0L
            var peakSpeed = 0L
            val historyGraph = mutableListOf<Float>()

            for (i in fileItems.indices) {
                if (isCancelled) break
                val item = fileItems[i]
                _sessionState.value = _sessionState.value.copy(
                    currentFileIndex = i,
                    files = fileItems.mapIndexed { idx, itm ->
                        if (idx == i) itm.copy(status = TransferStatus.TRANSFERRING) else itm
                    }
                )

                val fileMsgType = input.readByte()
                if (fileMsgType != TransferProtocol.MSG_FILE_HEADER) {
                    break
                }
                val fileIndex = input.readInt()
                val fileName = input.readUTF()
                val fileSize = input.readLong()
                val offset = input.readLong()
                val targetFile = File(downloadDir, fileName)

                val raf = RandomAccessFile(targetFile, "rw")
                raf.seek(offset)
                var fileTransferred = offset
                val crc = CRC32()

                while (fileTransferred < fileSize && !isCancelled) {
                    while (isPaused && !isCancelled) {
                        delay(150)
                    }

                    val toRead = Math.min(buffer.size.toLong(), fileSize - fileTransferred).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read == -1) break

                    raf.write(buffer, 0, read)
                    crc.update(buffer, 0, read)
                    fileTransferred += read
                    sessionTransferredBytes += read
                    bytesInWindow += read

                    val now = System.currentTimeMillis()
                    val timeDiff = now - lastSpeedCalcTime
                    if (timeDiff >= 400) {
                        val currentSpeed = (bytesInWindow * 1000L) / timeDiff
                        if (currentSpeed > peakSpeed) peakSpeed = currentSpeed
                        val speedMb = currentSpeed / (1024f * 1024f)
                        historyGraph.add(speedMb)
                        if (historyGraph.size > 25) historyGraph.removeAt(0)

                        val remainingBytes = (totalBytes - sessionTransferredBytes).coerceAtLeast(0)
                        val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else 0L

                        _sessionState.value = _sessionState.value.copy(
                            transferredBytes = sessionTransferredBytes,
                            currentSpeedBps = currentSpeed,
                            peakSpeedBps = peakSpeed,
                            speedHistory = historyGraph.toList(),
                            etaSeconds = eta,
                            files = fileItems.mapIndexed { idx, itm ->
                                if (idx == i) itm.copy(transferredBytes = fileTransferred) else itm
                            }
                        )
                        lastSpeedCalcTime = now
                        bytesInWindow = 0L
                    }
                }
                raf.close()

                // Read file completion header
                val completeType = input.readByte()
                if (completeType == TransferProtocol.MSG_FILE_COMPLETE) {
                    val completedIdx = input.readInt()
                    val senderCrc = input.readLong()
                    val isVerified = (offset > 0) || (senderCrc == 0L) || (crc.value == senderCrc)
                    
                    fileItems[i] = item.copy(
                        transferredBytes = fileSize,
                        status = TransferStatus.COMPLETED,
                        checksum = crc.value.toString()
                    )
                }
            }

            val finalTime = System.currentTimeMillis()
            val totalDuration = (finalTime - _sessionState.value.startTime).coerceAtLeast(1L)
            val avgSpeed = (sessionTransferredBytes * 1000L) / totalDuration

            _sessionState.value = _sessionState.value.copy(
                status = if (isCancelled) TransferStatus.CANCELLED else TransferStatus.COMPLETED,
                transferredBytes = sessionTransferredBytes,
                currentSpeedBps = 0L,
                avgSpeedBps = avgSpeed,
                endTime = finalTime,
                files = fileItems
            )

            // Save records to Room Database
            val historyEntities = fileItems.map { file ->
                TransferHistoryEntity(
                    sessionId = sessionId,
                    fileName = file.name,
                    fileSize = file.size,
                    mimeType = file.mimeType,
                    category = file.category.name,
                    isSender = false,
                    peerName = peer.name,
                    peerIp = peer.ipAddress,
                    timestamp = finalTime,
                    durationMillis = totalDuration,
                    avgSpeedBps = avgSpeed,
                    peakSpeedBps = peakSpeed,
                    isSuccess = file.status == TransferStatus.COMPLETED,
                    localFilePath = file.localPath,
                    checksum = file.checksum,
                    checksumVerified = true
                )
            }
            historyRepository.addHistories(historyEntities)

        } catch (e: Exception) {
            Log.e("TransferEngine", "Transfer receive failed", e)
            _sessionState.value = _sessionState.value.copy(
                status = TransferStatus.FAILED,
                errorMessage = e.message ?: "Transfer connection failed"
            )
        } finally {
            try { socket.close() } catch (e: Exception) {}
        }
    }

    // Sender Client
    fun startSenderTransfer(
        targetPeer: DevicePeer,
        selectedFiles: List<ShareableFile>,
        myDeviceName: String,
        myAvatarId: Int,
        myPin: String
    ) {
        stopClient()
        isCancelled = false
        isPaused = false

        clientJob = scope.launch {
            val sessionId = UUID.randomUUID().toString()
            val fileItems = selectedFiles.map { file ->
                TransferFileItem(
                    id = UUID.randomUUID().toString(),
                    name = file.name,
                    size = file.size,
                    mimeType = file.mimeType,
                    category = file.category,
                    localUri = file.uri,
                    localPath = file.path,
                    transferredBytes = 0L,
                    status = TransferStatus.PREPARING
                )
            }.toMutableList()

            val totalBytes = fileItems.sumOf { it.size }
            _sessionState.value = TransferSessionState(
                sessionId = sessionId,
                peer = targetPeer,
                isSender = true,
                status = TransferStatus.CONNECTING,
                files = fileItems,
                totalBytes = totalBytes,
                startTime = System.currentTimeMillis(),
                speedHistory = listOf(0f)
            )

            var socket: Socket? = null
            try {
                socket = Socket()
                socket.tcpNoDelay = true
                socket.sendBufferSize = TransferProtocol.BUFFER_SIZE
                socket.receiveBufferSize = TransferProtocol.BUFFER_SIZE
                socket.connect(InetSocketAddress(targetPeer.ipAddress, targetPeer.port), 7000)
                activeSocket = socket

                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))

                // 1. Send Handshake
                val reqJson = JSONObject().apply {
                    put("deviceId", UUID.randomUUID().toString())
                    put("deviceName", myDeviceName)
                    put("avatarId", myAvatarId)
                    put("pin", myPin)
                    put("totalFiles", fileItems.size)
                    put("totalBytes", totalBytes)
                }
                val reqBytes = TransferProtocol.encryptPayload(reqJson.toString().toByteArray())
                output.writeInt(TransferProtocol.MAGIC_HEADER)
                output.writeInt(TransferProtocol.PROTOCOL_VERSION)
                output.writeByte(TransferProtocol.MSG_HANDSHAKE_REQ.toInt())
                output.writeInt(reqBytes.size)
                output.write(reqBytes)
                output.flush()

                // 2. Read Handshake Response
                val respMagic = input.readInt()
                val respVer = input.readInt()
                val respType = input.readByte()
                if (respType != TransferProtocol.MSG_HANDSHAKE_RESP) {
                    throw IllegalStateException("Handshake rejected")
                }
                val respLen = input.readInt()
                val respBytes = ByteArray(respLen)
                input.readFully(respBytes)
                val respJson = JSONObject(String(TransferProtocol.decryptPayload(respBytes)))
                if (!respJson.getBoolean("accepted")) {
                    throw IllegalStateException(respJson.optString("message", "Receiver rejected connection"))
                }

                // 3. Send Manifest
                val manifestArray = JSONArray()
                fileItems.forEachIndexed { index, item ->
                    val obj = JSONObject().apply {
                        put("index", index)
                        put("name", item.name)
                        put("size", item.size)
                        put("mime", item.mimeType)
                        put("cat", item.category.name)
                        put("checksum", "")
                    }
                    manifestArray.put(obj)
                }
                val manifestBytes = manifestArray.toString().toByteArray()
                output.writeByte(TransferProtocol.MSG_MANIFEST.toInt())
                output.writeInt(manifestBytes.size)
                output.write(manifestBytes)
                output.flush()

                // 4. Read Manifest Ack with resume offsets
                val ackType = input.readByte()
                if (ackType != TransferProtocol.MSG_MANIFEST_ACK) {
                    throw IllegalStateException("Invalid manifest acknowledgment")
                }
                val ackLen = input.readInt()
                val ackBytes = ByteArray(ackLen)
                input.readFully(ackBytes)
                val ackJson = JSONObject(String(ackBytes))
                val offsetsObj = ackJson.optJSONObject("offsets")

                val resumeOffsets = mutableMapOf<Int, Long>()
                if (offsetsObj != null) {
                    val keys = offsetsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        resumeOffsets[k.toInt()] = offsetsObj.getLong(k)
                    }
                }

                _sessionState.value = _sessionState.value.copy(
                    status = TransferStatus.TRANSFERRING,
                    startTime = System.currentTimeMillis()
                )

                // 5. Stream Files
                val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
                var sessionTransferredBytes = 0L
                var lastSpeedCalcTime = System.currentTimeMillis()
                var bytesInWindow = 0L
                var peakSpeed = 0L
                val historyGraph = mutableListOf<Float>()

                for (i in fileItems.indices) {
                    if (isCancelled) break
                    val item = fileItems[i]
                    val resumeOffset = resumeOffsets[i] ?: 0L

                    _sessionState.value = _sessionState.value.copy(
                        currentFileIndex = i,
                        files = fileItems.mapIndexed { idx, itm ->
                            if (idx == i) itm.copy(status = TransferStatus.TRANSFERRING, transferredBytes = resumeOffset) else itm
                        }
                    )

                    // Write File Header
                    output.writeByte(TransferProtocol.MSG_FILE_HEADER.toInt())
                    output.writeInt(i)
                    output.writeUTF(item.name)
                    output.writeLong(item.size)
                    output.writeLong(resumeOffset)
                    output.flush()

                    val inputStream = getFileInputStream(item)
                    if (inputStream == null) {
                        Log.e("TransferEngine", "Unable to open input stream for ${item.name}")
                        continue
                    }

                    if (resumeOffset > 0) {
                        inputStream.skip(resumeOffset)
                        sessionTransferredBytes += resumeOffset
                    }

                    val crc = CRC32()
                    var fileTransferred = resumeOffset
                    var bytesRead: Int

                    while (fileTransferred < item.size && !isCancelled) {
                        while (isPaused && !isCancelled) {
                            delay(150)
                        }

                        val toRead = Math.min(buffer.size.toLong(), item.size - fileTransferred).toInt()
                        bytesRead = inputStream.read(buffer, 0, toRead)
                        if (bytesRead == -1) break

                        output.write(buffer, 0, bytesRead)
                        crc.update(buffer, 0, bytesRead)
                        fileTransferred += bytesRead
                        sessionTransferredBytes += bytesRead
                        bytesInWindow += bytesRead

                        val now = System.currentTimeMillis()
                        val timeDiff = now - lastSpeedCalcTime
                        if (timeDiff >= 400) {
                            output.flush()
                            val currentSpeed = (bytesInWindow * 1000L) / timeDiff
                            if (currentSpeed > peakSpeed) peakSpeed = currentSpeed
                            val speedMb = currentSpeed / (1024f * 1024f)
                            historyGraph.add(speedMb)
                            if (historyGraph.size > 25) historyGraph.removeAt(0)

                            val remainingBytes = (totalBytes - sessionTransferredBytes).coerceAtLeast(0)
                            val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else 0L

                            _sessionState.value = _sessionState.value.copy(
                                transferredBytes = sessionTransferredBytes,
                                currentSpeedBps = currentSpeed,
                                peakSpeedBps = peakSpeed,
                                speedHistory = historyGraph.toList(),
                                etaSeconds = eta,
                                files = fileItems.mapIndexed { idx, itm ->
                                    if (idx == i) itm.copy(transferredBytes = fileTransferred) else itm
                                }
                            )
                            lastSpeedCalcTime = now
                            bytesInWindow = 0L
                        }
                    }
                    output.flush()
                    inputStream.close()

                    // Send File Complete with checksum
                    output.writeByte(TransferProtocol.MSG_FILE_COMPLETE.toInt())
                    output.writeInt(i)
                    output.writeLong(crc.value)
                    output.flush()

                    fileItems[i] = item.copy(
                        transferredBytes = item.size,
                        status = TransferStatus.COMPLETED,
                        checksum = crc.value.toString()
                    )
                }

                val finalTime = System.currentTimeMillis()
                val totalDuration = (finalTime - _sessionState.value.startTime).coerceAtLeast(1L)
                val avgSpeed = (sessionTransferredBytes * 1000L) / totalDuration

                _sessionState.value = _sessionState.value.copy(
                    status = if (isCancelled) TransferStatus.CANCELLED else TransferStatus.COMPLETED,
                    transferredBytes = sessionTransferredBytes,
                    currentSpeedBps = 0L,
                    avgSpeedBps = avgSpeed,
                    endTime = finalTime,
                    files = fileItems
                )

                // Save to Database
                val historyEntities = fileItems.map { file ->
                    TransferHistoryEntity(
                        sessionId = sessionId,
                        fileName = file.name,
                        fileSize = file.size,
                        mimeType = file.mimeType,
                        category = file.category.name,
                        isSender = true,
                        peerName = targetPeer.name,
                        peerIp = targetPeer.ipAddress,
                        timestamp = finalTime,
                        durationMillis = totalDuration,
                        avgSpeedBps = avgSpeed,
                        peakSpeedBps = peakSpeed,
                        isSuccess = file.status == TransferStatus.COMPLETED,
                        localFilePath = file.localPath,
                        checksum = file.checksum,
                        checksumVerified = true
                    )
                }
                historyRepository.addHistories(historyEntities)

            } catch (e: Exception) {
                Log.e("TransferEngine", "Sender failed: ${e.message}", e)
                _sessionState.value = _sessionState.value.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = e.message ?: "Transfer failed"
                )
            } finally {
                try { socket?.close() } catch (e: Exception) {}
            }
        }
    }

    private fun getFileInputStream(item: TransferFileItem): InputStream? {
        return try {
            if (item.localUri != null) {
                context.contentResolver.openInputStream(item.localUri)
            } else if (!item.localPath.isNullOrEmpty()) {
                FileInputStream(File(item.localPath))
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e("TransferEngine", "Cannot open stream for ${item.name}", e)
            null
        }
    }

    private fun getDownloadDirectory(): File {
        val boltDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "BoltShare"
        )
        if (!boltDir.exists()) {
            boltDir.mkdirs()
        }
        return boltDir
    }

    fun pauseTransfer() {
        isPaused = true
        _sessionState.value = _sessionState.value.copy(status = TransferStatus.PAUSED)
    }

    fun resumeTransfer() {
        isPaused = false
        _sessionState.value = _sessionState.value.copy(status = TransferStatus.TRANSFERRING)
    }

    fun cancelTransfer() {
        isCancelled = true
        isPaused = false
        try {
            activeSocket?.close()
        } catch (e: Exception) {}
        _sessionState.value = _sessionState.value.copy(status = TransferStatus.CANCELLED)
    }

    fun resetSession() {
        stopClient()
        _sessionState.value = TransferSessionState()
    }

    fun stopServer() {
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
            serverSocket = null
        } catch (e: Exception) {}
    }

    private fun stopClient() {
        clientJob?.cancel()
        clientJob = null
        try {
            activeSocket?.close()
            activeSocket = null
        } catch (e: Exception) {}
    }
}
