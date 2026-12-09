/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

object EthernetDiagnostics {
    private val VALID_HOST_REGEX = Regex("^[a-zA-Z0-9._:-]+$")
    private val FROM_HOP_REGEX = Regex("(?i)from\\s+([^\\s()]+)")

    fun validateHostTarget(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("-")) return null
        return if (VALID_HOST_REGEX.matches(trimmed)) trimmed else null
    }

    suspend fun runPing(
        target: String,
        count: Int = 4,
        iface: String? = null,
        processRef: AtomicReference<Process?>,
        onLine: suspend (String) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val isV6 = target.contains(":")
        val args = buildPingArgs(target, count, 2, null, iface, isV6)
        var code = execPingCommand(args, processRef, onLine)
        if (code != 0 && !iface.isNullOrBlank()) {
            val fallbackArgs = buildPingArgs(target, count, 2, null, null, isV6)
            code = execPingCommand(fallbackArgs, processRef, onLine)
        }
        code
    }

    suspend fun runTraceroute(
        target: String,
        maxHops: Int = 20,
        iface: String? = null,
        processRef: AtomicReference<Process?>,
        onLine: suspend (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val isV6 = target.contains(":")
        for (ttl in 1..maxHops) {
            val hopLines = mutableListOf<String>()
            val args = buildPingArgs(target, 1, 1, ttl, iface, isV6)
            val exit = execPingCommand(args, processRef) { line -> hopLines.add(line) }
            val hopIp = hopLines.firstNotNullOfOrNull { extractHopIp(it) }
            if (hopIp != null) {
                onLine(String.format("%2d  %s", ttl, hopIp))
            } else if (exit == 0) {
                onLine(String.format("%2d  %s (reached)", ttl, target))
                break
            } else {
                onLine(String.format("%2d  *", ttl))
            }
            if (hopIp == target) break
        }
    }

    private fun buildPingArgs(
        target: String,
        count: Int,
        timeoutSec: Int,
        ttl: Int?,
        iface: String?,
        isV6: Boolean,
    ): List<String> {
        val bin = if (isV6) "/system/bin/ping6" else "/system/bin/ping"
        val args = mutableListOf(
            bin,
            "-n",
            "-c",
            count.toString(),
            "-W",
            timeoutSec.toString(),
        )
        if (ttl != null) {
            args.add("-t")
            args.add(ttl.toString())
        }
        if (!iface.isNullOrBlank()) {
            args.add("-I")
            args.add(iface)
        }
        args.add(target)
        return args
    }

    private suspend fun execPingCommand(
        args: List<String>,
        processRef: AtomicReference<Process?>,
        onLine: suspend (String) -> Unit,
    ): Int {
        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        processRef.set(process)
        return try {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    kotlinx.coroutines.runBlocking { onLine(line) }
                }
            }
            process.waitFor()
        } finally {
            processRef.compareAndSet(process, null)
            runCatching { process.destroy() }
        }
    }

    private fun extractHopIp(line: String): String? {
        val match = FROM_HOP_REGEX.find(line) ?: return null
        var raw = match.groupValues.getOrNull(1) ?: return null
        if (raw.endsWith(":::")) {
            raw = raw.dropLast(1)
        } else if (!raw.endsWith("::") && raw.endsWith(":")) {
            raw = raw.dropLast(1)
        }
        return raw.takeIf { it.isNotEmpty() }
    }
}
