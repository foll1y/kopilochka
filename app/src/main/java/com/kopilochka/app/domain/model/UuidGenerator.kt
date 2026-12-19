package com.kopilochka.app.domain.model

import java.security.SecureRandom
import java.util.UUID

/**
 * Generates time-ordered UUIDv7 strings (RFC 9562) so records sort chronologically
 * and remain conflict-free during backup merge or future multi-device sync.
 */
object UuidGenerator {
    private val random = SecureRandom()

    fun newId(timestampMs: Long = System.currentTimeMillis()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)

        // 48-bit Unix epoch milliseconds
        bytes[0] = ((timestampMs shr 40) and 0xFF).toByte()
        bytes[1] = ((timestampMs shr 32) and 0xFF).toByte()
        bytes[2] = ((timestampMs shr 24) and 0xFF).toByte()
        bytes[3] = ((timestampMs shr 16) and 0xFF).toByte()
        bytes[4] = ((timestampMs shr 8) and 0xFF).toByte()
        bytes[5] = (timestampMs and 0xFF).toByte()

        // Version 7 (0111)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte()
        // Variant 2 (10xx)
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()

        var msb = 0L
        var lsb = 0L
        for (i in 0..7) {
            msb = (msb shl 8) or (bytes[i].toLong() and 0xFF)
        }
        for (i in 8..15) {
            lsb = (lsb shl 8) or (bytes[i].toLong() and 0xFF)
        }
        return UUID(msb, lsb).toString()
    }
}
