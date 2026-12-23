/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.NfcA
import java.util.Locale
import java.util.UUID

data class NfcAccessCard(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uidHex: String,
    val atqaHex: String = "0x0004",
    val sakHex: String = "0x20",
    val tagType: String = "ISO 14443-3A (NFC-A)",
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val byteLength: Int
        get() = (NfcCardUtils.parseUidBytes(uidHex)?.size) ?: 4
}

data class ScannedCardInfo(
    val uidHex: String,
    val atqaHex: String,
    val sakHex: String,
    val tagType: String,
    val byteLength: Int,
) {
    val isRandomPrefix: Boolean
        get() = uidHex.uppercase(Locale.US).startsWith("08:")
}

data class NfcCardUiState(
    val nfcSupported: Boolean = true,
    val nfcEnabled: Boolean = false,
    val isApplying: Boolean = false,
    val cards: List<NfcAccessCard> = emptyList(),
    val activeCardId: String? = null,
) {
    val activeCard: NfcAccessCard?
        get() = activeCardId?.let { id -> cards.firstOrNull { it.id == id } }
}

object NfcCardUtils {
    private val VALID_UID_LENGTHS = setOf(4, 7, 10)
    const val DEFAULT_RANDOM_UID_NCI_CMD = "20,02,06,02,33,00,32,01,60"

    fun parseUidBytes(raw: String): ByteArray? {
        val cleaned = raw.trim()
            .replace(":", "")
            .replace("-", "")
            .replace(" ", "")
            .uppercase(Locale.US)
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        val len = cleaned.length / 2
        if (len !in VALID_UID_LENGTHS) return null
        val out = ByteArray(len)
        for (i in 0 until len) {
            val hi = Character.digit(cleaned[i * 2], 16)
            val lo = Character.digit(cleaned[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun formatBytesColon(bytes: ByteArray): String =
        bytes.joinToString(":") { b -> String.format(Locale.US, "%02X", b.toInt() and 0xFF) }

    fun formatUid(raw: String): String {
        val bytes = parseUidBytes(raw) ?: return raw.trim().uppercase(Locale.US)
        return formatBytesColon(bytes)
    }

    fun uidRawHex(raw: String): String =
        parseUidBytes(raw)?.joinToString("") { b ->
            String.format(Locale.US, "%02X", b.toInt() and 0xFF)
        } ?: ""

    fun atqaRawHex(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace(":", "")
            .replace(" ", "")
            .uppercase(Locale.US)
        if (cleaned.length != 4) return ""
        val parsed = cleaned.toIntOrNull(16) ?: return ""
        return String.format(Locale.US, "%04X", parsed and 0xFFFF)
    }

    fun sakRawHex(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace(" ", "")
            .uppercase(Locale.US)
        if (cleaned.length != 2) return ""
        val parsed = cleaned.toIntOrNull(16) ?: return ""
        return String.format(Locale.US, "%02X", parsed and 0xFF)
    }

    fun normalizeAtqaHex(raw: String): String {
        val hex = atqaRawHex(raw)
        return if (hex.isEmpty()) "" else "0x$hex"
    }

    fun normalizeSakHex(raw: String): String {
        val hex = sakRawHex(raw)
        return if (hex.isEmpty()) "" else "0x$hex"
    }

    fun buildStaticUidNciCommand(uidRaw: String, atqaRaw: String, sakRaw: String): String? {
        val uidBytes = parseUidBytes(uidRaw) ?: return null
        val atqaVal = atqaRawHex(atqaRaw).toIntOrNull(16) ?: 0x0004
        val atqaLo = atqaVal and 0xFF
        val atqaHi = (atqaVal ushr 8) and 0xFF
        val sakVal = sakRawHex(sakRaw).toIntOrNull(16) ?: 0x20
        val isoDepFlag = if (sakVal == 0x20) 0x01 else 0x00
        val payloadLen = uidBytes.size + 15

        val parts = mutableListOf(
            "20", "02", String.format(Locale.US, "%02X", payloadLen),
            "05",
            "85", "01", String.format(Locale.US, "%02X", isoDepFlag),
            "30", "01", String.format(Locale.US, "%02X", atqaLo),
            "31", "01", String.format(Locale.US, "%02X", atqaHi),
            "32", "01", String.format(Locale.US, "%02X", sakVal),
            "33", String.format(Locale.US, "%02X", uidBytes.size),
        )
        for (b in uidBytes) {
            parts.add(String.format(Locale.US, "%02X", b.toInt() and 0xFF))
        }
        return parts.joinToString(",")
    }

    fun parseScannedTag(tag: Tag): ScannedCardInfo? {
        val id = tag.id ?: return null
        if (id.size !in VALID_UID_LENGTHS) return null
        val uidFormatted = formatBytesColon(id)
        val nfcA = runCatching { NfcA.get(tag) }.getOrNull()
        val atqa = nfcA?.atqa?.takeIf { it.size == 2 }?.let { bytes ->
            val value = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[0].toInt() and 0xFF)
            String.format(Locale.US, "0x%04X", value)
        } ?: ""
        val sak = nfcA?.sak?.let { s ->
            String.format(Locale.US, "0x%02X", s.toInt() and 0xFF)
        } ?: ""
        return ScannedCardInfo(
            uidHex = uidFormatted,
            atqaHex = atqa,
            sakHex = sak,
            tagType = detectTagType(tag),
            byteLength = id.size,
        )
    }

    private fun detectTagType(tag: Tag): String {
        val mifareClassic = runCatching { MifareClassic.get(tag) }.getOrNull()
        if (mifareClassic != null) {
            return when (mifareClassic.size) {
                MifareClassic.SIZE_MINI -> "MIFARE Classic Mini"
                MifareClassic.SIZE_1K -> "MIFARE Classic 1K"
                MifareClassic.SIZE_2K -> "MIFARE Classic 2K"
                MifareClassic.SIZE_4K -> "MIFARE Classic 4K"
                else -> "MIFARE Classic"
            }
        }
        val ultralight = runCatching { MifareUltralight.get(tag) }.getOrNull()
        if (ultralight != null) {
            return if (ultralight.type == MifareUltralight.TYPE_ULTRALIGHT_C) {
                "MIFARE Ultralight C"
            } else {
                "MIFARE Ultralight / NTAG"
            }
        }
        val isoDep = runCatching { IsoDep.get(tag) }.getOrNull()
        return if (isoDep != null) "ISO 14443-4 (ISO-DEP)" else "ISO 14443-3A (NFC-A)"
    }
}
