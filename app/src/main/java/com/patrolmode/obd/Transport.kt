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
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: throw IOException("No Bluetooth on this phone")
        val device = adapter.getRemoteDevice(address)
        adapter.cancelDiscovery()
        val s = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
        } catch (e: IOException) {
            // Some adapters only accept insecure RFCOMM.
            device.createInsecureRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
        }
        socket = s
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
