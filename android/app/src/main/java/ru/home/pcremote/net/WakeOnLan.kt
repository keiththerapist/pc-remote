package ru.home.pcremote.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Включение компьютера по сети (Wake-on-LAN). */
object WakeOnLan {
    fun send(mac: String): Boolean {
        val clean = mac.filter { it.isLetterOrDigit() }
        if (clean.length != 12) return false
        val macBytes = ByteArray(6) { index ->
            clean.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
        val packet = ByteArray(6 + 16 * 6)
        for (index in 0 until 6) packet[index] = 0xFF.toByte()
        for (repeat in 0 until 16) {
            for (index in 0 until 6) {
                packet[6 + repeat * 6 + index] = macBytes[index]
            }
        }
        DatagramSocket().use { socket ->
            socket.broadcast = true
            val address = InetAddress.getByName("255.255.255.255")
            socket.send(DatagramPacket(packet, packet.size, address, 9))
        }
        return true
    }
}
