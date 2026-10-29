package app.lawnchair.backup.ui

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

internal fun isLocalNetworkPermissionRequired(): Boolean = Build.VERSION.SDK_INT >= 37

internal fun hasLocalNetworkPermission(context: Context): Boolean =
    !isLocalNetworkPermissionRequired() ||
        context.checkSelfPermission(LOCAL_NETWORK_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED

internal data class WifiTransferPairing(val host: String, val port: Int, val token: String) {
    fun toQrValue(): String = "$PREFIX|$host|$port|$token"

    companion object {
        private const val PREFIX = "LCWIFI1"

        fun parse(value: String): WifiTransferPairing {
            val fields = value.split('|')
            require(fields.size == 4 && fields[0] == PREFIX)
            require(fields[1].matches(Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")))
            val address = InetAddress.getByName(fields[1])
            require(address is Inet4Address && address.isSiteLocalAddress)
            val port = fields[2].toInt()
            require(port in 1024..65535)
            require(fields[3].matches(Regex("[A-Za-z0-9_-]{32}")))
            return WifiTransferPairing(address.hostAddress!!, port, fields[3])
        }
    }
}

internal class WifiBackupSender(context: Context, private val backup: ByteArray) : AutoCloseable {
    init {
        require(backup.size in 1..MAX_BACKUP_SIZE) { "Backup is too large for Wi-Fi transfer" }
    }

    private val server = ServerSocket(0, 1)
    private val token = ByteArray(24).also(SecureRandom()::nextBytes).let {
        Base64.getUrlEncoder().withoutPadding().encodeToString(it)
    }

    val pairing = WifiTransferPairing(findLocalIpv4(context), server.localPort, token)

    suspend fun serveOnce(): Unit = withContext(Dispatchers.IO) {
        while (!server.isClosed) {
            val accepted = runCatching {
                server.accept().use { socket ->
                    socket.soTimeout = 30_000
                    val input = DataInputStream(socket.getInputStream())
                    val output = DataOutputStream(socket.getOutputStream())
                    require(input.readUTF() == "LCWIFI1")
                    require(input.readUTF() == token)
                    output.writeBoolean(true)
                    output.writeInt(backup.size)
                    output.write(backup)
                    output.flush()
                    input.readBoolean()
                }
            }.getOrDefault(false)
            if (accepted) break
        }
    }

    override fun close() {
        server.close()
    }

    private fun findLocalIpv4(context: Context): String {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val activeAddresses = connectivityManager.activeNetwork
            ?.let(connectivityManager::getLinkProperties)
            ?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
            .orEmpty()
        if (activeAddresses.isNotEmpty()) return activeAddresses.first().hostAddress!!
        val candidates = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
        return requireNotNull(candidates.firstOrNull()) { "Connect this device to Wi-Fi first" }.hostAddress!!
    }
}

internal suspend fun receiveWifiBackup(pairing: WifiTransferPairing): ByteArray = withContext(Dispatchers.IO) {
    Socket().use { socket ->
        socket.connect(InetAddress.getByName(pairing.host).let { java.net.InetSocketAddress(it, pairing.port) }, 15_000)
        socket.soTimeout = 60_000
        val output = DataOutputStream(socket.getOutputStream())
        val input = DataInputStream(socket.getInputStream())
        output.writeUTF("LCWIFI1")
        output.writeUTF(pairing.token)
        output.flush()
        check(input.readBoolean()) { "Pairing rejected" }
        val size = input.readInt()
        require(size in 1..MAX_BACKUP_SIZE) { "Invalid backup size" }
        val backup = ByteArray(size)
        input.readFully(backup)
        output.writeBoolean(true)
        output.flush()
        backup
    }
}

private const val MAX_BACKUP_SIZE = 100 * 1024 * 1024
