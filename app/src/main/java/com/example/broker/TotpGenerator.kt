package com.example.broker

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

object TotpGenerator {
    private const val BASE32_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /**
     * Supports either a Base32 TOTP secret (standard Angel One 2FA setup key)
     * or a direct 6-digit OTP string entered manually by the user.
     */
    fun resolveOtp(input: String, timeMillis: Long = System.currentTimeMillis()): String {
        val trimmed = input.trim().replace(" ", "")
        if (trimmed.length == 6 && trimmed.all { it.isDigit() }) {
            return trimmed
        }
        return generateTotp(trimmed, timeMillis)
    }

    fun generateTotp(secretBase32: String, timeMillis: Long = System.currentTimeMillis()): String {
        val cleaned = secretBase32.trim().uppercase().replace(" ", "").replace("=", "")
        if (cleaned.isEmpty()) return ""
        return try {
            val keyBytes = decodeBase32(cleaned)
            if (keyBytes.isEmpty()) return ""
            val timeStep = (timeMillis / 1000L) / 30L
            val data = ByteBuffer.allocate(8).putLong(timeStep).array()
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
            val hash = mac.doFinal(data)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val otp = binary % (10.0.pow(6).toInt())
            otp.toString().padStart(6, '0')
        } catch (_: Exception) {
            ""
        }
    }

    fun secondsRemaining(timeMillis: Long = System.currentTimeMillis()): Int {
        return 30 - ((timeMillis / 1000L) % 30L).toInt()
    }

    private fun decodeBase32(base32: String): ByteArray {
        val output = ArrayList<Byte>()
        var buffer = 0
        var bitsLeft = 0
        for (ch in base32) {
            val value = BASE32_CHARS.indexOf(ch)
            if (value < 0) continue
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                output.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return output.toByteArray()
    }
}
