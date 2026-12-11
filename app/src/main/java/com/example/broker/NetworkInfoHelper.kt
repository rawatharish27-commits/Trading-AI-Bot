package com.example.broker

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest

data class DeviceNetworkIdentity(
    val localIp: String,
    val publicIp: String,
    val macAddress: String
)

object NetworkInfoHelper {
    @Volatile
    private var cachedPublicIp: String? = null

    fun getLocalIpv4(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank()) return host
                    }
                }
            }
            "192.168.1.10"
        } catch (_: Exception) {
            "192.168.1.10"
        }
    }

    fun fetchPublicIpv4(client: OkHttpClient): String {
        cachedPublicIp?.let { return it }
        return try {
            val req = Request.Builder().url("https://api.ipify.org").build()
            client.newCall(req).execute().use { resp ->
                val ip = resp.body?.string()?.trim().orEmpty()
                if (resp.isSuccessful && ip.count { it == '.' } == 3) {
                    cachedPublicIp = ip
                    ip
                } else {
                    getLocalIpv4()
                }
            }
        } catch (_: Exception) {
            getLocalIpv4()
        }
    }

    @SuppressLint("HardwareIds")
    fun getDeterministicMac(context: Context): String {
        return try {
            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "agenttrade"
            val digest = MessageDigest.getInstance("SHA-256").digest(androidId.toByteArray())
            val b = ByteArray(6) { i -> digest[i] }
            b[0] = ((b[0].toInt() and 0xFC) or 0x02).toByte() // unicast locally administered
            b.joinToString(":") { "%02X".format(it) }
        } catch (_: Exception) {
            "02:1A:2B:3C:4D:5E"
        }
    }

    fun resolveIdentity(context: Context, client: OkHttpClient): DeviceNetworkIdentity {
        return DeviceNetworkIdentity(
            localIp = getLocalIpv4(),
            publicIp = fetchPublicIpv4(client),
            macAddress = getDeterministicMac(context)
        )
    }
}
