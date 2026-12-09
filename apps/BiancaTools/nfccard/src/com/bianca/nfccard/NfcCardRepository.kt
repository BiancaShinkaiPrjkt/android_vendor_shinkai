/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object NfcCardRepository {
    private const val PREFS_NAME = "bianca_nfccard_prefs"
    private const val KEY_CARDS = "cards_json"
    private const val KEY_ACTIVE_CARD_ID = "active_card_id"
    private const val KEY_LAST_SELECTED_CARD_ID = "last_selected_card_id"

    private fun prefs(context: Context): SharedPreferences =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCards(context: Context): List<NfcAccessCard> {
        val raw = prefs(context).getString(KEY_CARDS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uid = NfcCardUtils.formatUid(obj.optString("uidHex", ""))
                    if (NfcCardUtils.parseUidBytes(uid) == null) continue
                    add(
                        NfcAccessCard(
                            id = obj.optString("id", "").ifEmpty { UUID.randomUUID().toString() },
                            name = obj.optString("name", ""),
                            uidHex = uid,
                            atqaHex = NfcCardUtils.normalizeAtqaHex(obj.optString("atqaHex", ""))
                                .ifEmpty { "0x0004" },
                            sakHex = NfcCardUtils.normalizeSakHex(obj.optString("sakHex", ""))
                                .ifEmpty { "0x20" },
                            tagType = obj.optString("tagType", "ISO 14443-3A (NFC-A)"),
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCards(context: Context, cards: List<NfcAccessCard>) {
        val array = JSONArray()
        cards.forEach { card ->
            array.put(
                JSONObject().apply {
                    put("id", card.id)
                    put("name", card.name)
                    put("uidHex", card.uidHex)
                    put("atqaHex", card.atqaHex)
                    put("sakHex", card.sakHex)
                    put("tagType", card.tagType)
                    put("createdAtMs", card.createdAtMs)
                },
            )
        }
        prefs(context).edit().putString(KEY_CARDS, array.toString()).apply()
    }

    fun getActiveCardId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_CARD_ID, null)?.takeIf { it.isNotBlank() }

    fun setActiveCardId(context: Context, cardId: String?) {
        prefs(context).edit().apply {
            if (cardId.isNullOrBlank()) {
                remove(KEY_ACTIVE_CARD_ID)
            } else {
                putString(KEY_ACTIVE_CARD_ID, cardId)
                putString(KEY_LAST_SELECTED_CARD_ID, cardId)
            }
        }.apply()
    }

    fun getLastSelectedCardId(context: Context): String? =
        prefs(context).getString(KEY_LAST_SELECTED_CARD_ID, null)?.takeIf { it.isNotBlank() }

    fun addCard(
        context: Context,
        name: String,
        uidRaw: String,
        atqaRaw: String,
        sakRaw: String,
        tagType: String = "ISO 14443-3A (NFC-A)",
    ): Pair<List<NfcAccessCard>, NfcAccessCard> {
        val formattedUid = NfcCardUtils.formatUid(uidRaw)
        val atqa = NfcCardUtils.normalizeAtqaHex(atqaRaw).ifEmpty { "0x0004" }
        val sak = NfcCardUtils.normalizeSakHex(sakRaw).ifEmpty { "0x20" }
        val card = NfcAccessCard(
            name = name.trim(),
            uidHex = formattedUid,
            atqaHex = atqa,
            sakHex = sak,
            tagType = tagType,
        )
        val updated = loadCards(context) + card
        saveCards(context, updated)
        return updated to card
    }

    fun updateCard(
        context: Context,
        id: String,
        name: String,
        atqaRaw: String,
        sakRaw: String,
    ): List<NfcAccessCard> {
        val atqa = NfcCardUtils.normalizeAtqaHex(atqaRaw)
        val sak = NfcCardUtils.normalizeSakHex(sakRaw).ifEmpty { "0x20" }
        val updated = loadCards(context).map { existing ->
            if (existing.id == id) {
                existing.copy(
                    name = name.trim(),
                    atqaHex = atqa.ifEmpty { existing.atqaHex },
                    sakHex = sak,
                )
            } else {
                existing
            }
        }
        saveCards(context, updated)
        return updated
    }

    fun deleteCard(context: Context, id: String): List<NfcAccessCard> {
        val updated = loadCards(context).filterNot { it.id == id }
        saveCards(context, updated)
        if (getActiveCardId(context) == id) {
            setActiveCardId(context, null)
        }
        return updated
    }
}
