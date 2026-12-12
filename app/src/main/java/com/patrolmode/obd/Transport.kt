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
    fun close()
}

/** Bluetooth Classic SPP transport. Works with OBDLink MX+ and genuine ELM327 BT adapters. */
@SuppressLint("MissingPermission") // permission is requested by the UI before connecting
class BluetoothTransport(private val address: String) : ObdTransport {

    private var socket: BluetoothSocket? = null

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
        // The MX+ sometimes refuses the very first attempt right after another app let go: try twice.
        for (make in attempts + attempts) {
            val s = try { make() } catch (e: Exception) { last = e; continue }
            try {
                s.connect()
                socket = s
                return@withContext
            } catch (e: Exception) {
                last = e
                try { s.close() } catch (_: IOException) {}
                Thread.sleep(400)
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

    override fun close() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
