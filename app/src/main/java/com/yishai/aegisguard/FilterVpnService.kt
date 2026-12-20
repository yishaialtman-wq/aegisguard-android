package com.yishai.aegisguard

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class FilterVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFilter()
            return START_NOT_STICKY
        }
        if (running.compareAndSet(false, true)) {
            startFilter()
        }
        return START_STICKY
    }

    private fun startFilter() {
        val builder = Builder()
            .setSession("AegisGuard Filter")
            .addAddress("10.0.0.2", 32)
            .addDnsServer("1.1.1.3")
            .addRoute("1.1.1.3", 32)
            .addRoute("216.239.38.120", 32)

        vpnInterface = builder.establish()
        val pfd = vpnInterface ?: return

        Thread {
            val input = FileInputStream(pfd.fileDescriptor)
            val output = FileOutputStream(pfd.fileDescriptor)
            val buffer = ByteArray(32767)

            DatagramSocket().use { upstream ->
                protect(upstream)
                while (running.get()) {
                    val length = input.read(buffer)
                    if (length <= 0) continue

                    val prefs = getSharedPreferences("aegis_prefs", MODE_PRIVATE)
                    val pauseUntil = prefs.getLong("pause_until_ms", 0L)
                    val isPaused = System.currentTimeMillis() < pauseUntil

                    val targetDns = if (isPaused) "1.1.1.1" else "1.1.1.3"
                    val packet = extractDnsPacket(buffer, length, targetDns) ?: continue
                    upstream.send(packet)
                }
            }
            output.close()
        }.start()
    }

    private fun extractDnsPacket(raw: ByteArray, length: Int, dnsIp: String): DatagramPacket? {
        if (length < 28) return null
        val ihl = (raw[0].toInt() and 0x0F) * 4
        val protocol = raw[9].toInt() and 0xFF
        if (protocol != 17) return null
        val udpOffset = ihl
        val destPort = ((raw[udpOffset + 2].toInt() and 0xFF) shl 8) or
            (raw[udpOffset + 3].toInt() and 0xFF)
        if (destPort != 53) return null

        val payloadOffset = udpOffset + 8
        val payloadLen = length - payloadOffset
        if (payloadLen <= 0) return null

        val copy = ByteBuffer.allocate(payloadLen)
        copy.put(raw, payloadOffset, payloadLen)
        return DatagramPacket(copy.array(), payloadLen, InetAddress.getByName(dnsIp), 53)
    }

    private fun stopFilter() {
        running.set(false)
        vpnInterface?.close()
        vpnInterface = null
        stopSelf()
    }

    override fun onDestroy() {
        stopFilter()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.yishai.aegisguard.STOP_VPN"
    }
}
