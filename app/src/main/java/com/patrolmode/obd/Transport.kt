package com.patrolmode.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/** Line-oriented link to an ELM327-compatible adapter. */
interface ObdTransport {
    suspend fun connect()
    /** Sends [cmd] and returns the raw reply up to the '>' prompt. */
    suspend fun send(cmd: String, timeoutMs: Long = 3000): String
    /** Sends [cmd] (a "monitor all" command), collects everything for [ms], then stops it. */
    suspend fun monitor(cmd: String, ms: Long): String = throw IOException("monitor not supported")
    fun close()
}

/** Bluetooth Classic SPP transport. Works with OBDLink MX+ and genuine ELM327 BT adapters. */
@SuppressLint("MissingPermission") // permission is requested by the UI before connecting
class BluetoothTransport(private val address: String) : ObdTransport {

    @Volatile private var socket: BluetoothSocket? = null
    /** The socket still being opened, so close() can abort it too. */
    @Volatile private var pending: BluetoothSocket? = null
    @Volatile private var closed = false

    override suspend fun connect() = withContext(Dispatchers.IO) {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: throw IOException("NO_BT")
        if (!adapter.isEnabled) throw IOException("BT_OFF")
        val device = adapter.getRemoteDevice(address)
        // Stopping a running device search speeds up connecting, but on Android 12+ it needs the
        // "scan" permission, which this app does not ask for. It is optional, so never let it block the connection.
        try { adapter.cancelDiscovery() } catch (_: SecurityException) {}
        // Try the normal way first, then the ways some adapters and phones need.
        val attempts = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            { device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(device, 1) as BluetoothSocket },
        )
        var last: Exception? = null
        // The MX+ often refuses the very first attempt right after waking up: try the normal way again at the end.
        for (make in attempts + attempts.first()) {
            if (closed) throw IOException("Cancelled")
            val s = try { make() } catch (e: Exception) { last = e; continue }
            pending = s
            try {
                s.connect()
                pending = null
                if (closed) { try { s.close() } catch (_: IOException) {}; throw IOException("Cancelled") }
                socket = s
                return@withContext
            } catch (e: Exception) {
                pending = null
                last = e
                try { s.close() } catch (_: IOException) {}
                if (closed) throw IOException("Cancelled")
                Thread.sleep(1000) // Android needs a moment before the next Bluetooth socket
            }
        }
        throw IOException("BT_CONNECT: " + (last?.message ?: "failed"))
    }

    override suspend fun send(cmd: String, timeoutMs: Long): String = withContext(Dispatchers.IO) {
        val s = socket ?: throw IOException("Not connected")
        val input = s.inputStream
        // Drop any stale bytes.
        while (input.available() > 0) input.read()
        s.outputStream.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
        s.outputStream.flush()

        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (input.available() > 0) {
                val c = input.read()
                if (c < 0) throw IOException("Adapter disconnected")
                if (c.toChar() == '>') return@withContext sb.toString()
                sb.append(c.toChar())
            } else {
                Thread.sleep(5)
            }
        }
        throw IOException("Timeout waiting for '$cmd'")
    }

    override suspend fun monitor(cmd: String, ms: Long): String = withContext(Dispatchers.IO) {
        val s = socket ?: throw IOException("Not connected")
        val input = s.inputStream
        while (input.available() > 0) input.read()
        s.outputStream.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
        s.outputStream.flush()
        val sb = StringBuilder()
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end && sb.length < 400_000) {
            if (input.available() > 0) {
                val n = input.available()
                val buf = ByteArray(n)
                val r = input.read(buf)
                if (r < 0) throw IOException("Adapter disconnected")
                sb.append(String(buf, 0, r, Charsets.US_ASCII))
            } else Thread.sleep(5)
        }
        // Any character stops monitoring; then wait for the prompt.
        s.outputStream.write("\r".toByteArray(Charsets.US_ASCII))
        s.outputStream.flush()
        val stopBy = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < stopBy) {
            if (input.available() > 0) {
                val c = input.read()
                if (c < 0 || c.toChar() == '>') break
                sb.append(c.toChar())
            } else Thread.sleep(5)
        }
        sb.toString()
    }

    override fun close() {
        closed = true
        try { pending?.close() } catch (_: IOException) {}
        pending = null
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
