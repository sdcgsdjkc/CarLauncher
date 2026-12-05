package com.vladislav.carlauncher.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.SocketFactory

class Obd2Repository {

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    var elmVersion: String = ""
        private set

    /** Set of supported Mode 01 PIDs (hex numbers 0x01..0x60+) */
    var supportedPids: Set<Int> = emptySet()
        private set

    val isConnected: Boolean
        get() = socket?.isConnected == true && socket?.isClosed == false

    /** Подряд идущие пустые ответы (таймауты). TCP может «висеть» без ошибок, если ELM обесточен. */
    @Volatile private var emptyStreak = 0

    private fun wifiSocketFactory(context: Context): SocketFactory? {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            for (network: Network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return network.socketFactory
                }
            }
        } catch (_: Exception) {}
        return null
    }

    suspend fun connect(ip: String, port: Int, context: Context? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            disconnect()
            val factory = context?.let { wifiSocketFactory(it) }
            val s = factory?.createSocket() ?: Socket()
            s.connect(InetSocketAddress(ip, port), 5000)
            socket = s
            input = s.getInputStream()
            output = s.getOutputStream()
            emptyStreak = 0

            // Reset — ELM327 takes up to 3s
            s.soTimeout = 6000
            val resetResp = sendRaw("ATZ")
            elmVersion = resetResp.lines()
                .firstOrNull { it.contains("ELM", ignoreCase = true) }
                ?.trim() ?: "ELM327"

            s.soTimeout = 3000
            sendRaw("ATE0")   // Echo off
            sendRaw("ATL0")   // Linefeed off
            sendRaw("ATH0")   // Headers off
            sendRaw("ATSP0")  // Auto protocol

            // Adaptive timing
            sendRaw("ATAT2")

            // ISO 9141-2 (K4M Renault) slow init can take 10+ seconds
            // First 0100 triggers protocol detection — response may be garbage
            s.soTimeout = 12000
            val initResp = sendRaw("0100")
            DebugLog.d(TAG, "Init 0100: [${initResp.take(80)}]")
            s.soTimeout = 6000

            // Now scan supported PIDs (protocol already initialized)
            supportedPids = scanSupportedPids()
            s.soTimeout = 4000

            val pidList = supportedPids.sorted().joinToString { String.format("%02X", it) }
            DebugLog.d(TAG, "Supported PIDs (${supportedPids.size}): $pidList")

            true
        } catch (e: Exception) {
            DebugLog.e(TAG, "Connect failed: ${e.message}")
            disconnect()
            false
        }
    }

    fun disconnect() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        input = null
        output = null
        elmVersion = ""
        supportedPids = emptySet()
    }

    // ── PID support scanning ────────────────────────────────────────────

    /**
     * Query PID 0100/0120/0140/0160 to discover all supported Mode 01 PIDs.
     * Each returns 4 bytes (32 bits), each bit = one PID.
     */
    private fun scanSupportedPids(): Set<Int> {
        val pids = mutableSetOf<Int>()
        val rangePids = listOf(0x00, 0x20, 0x40, 0x60)
        for (rangePid in rangePids) {
            val cmd = String.format("01%02X", rangePid)
            val pidHex = String.format("%02X", rangePid)
            val resp = sendRaw(cmd)
            val bytes = parseResponse(resp, pidHex, 4)
            if (bytes == null || bytes.size < 4) break
            for (byteIdx in 0 until 4) {
                for (bitIdx in 7 downTo 0) {
                    if ((bytes[byteIdx] and (1 shl bitIdx)) != 0) {
                        val pid = rangePid + (byteIdx * 8) + (7 - bitIdx) + 1
                        pids.add(pid)
                    }
                }
            }
            val nextRange = rangePid + 0x20
            if (nextRange !in pids) break
        }
        return pids
    }

    /** If PID scan succeeded, only poll supported PIDs. Otherwise poll everything. */
    private fun hasPid(pid: Int): Boolean =
        supportedPids.isEmpty() || pid in supportedPids

    // ── Polling ─────────────────────────────────────────────────────────

    fun pollAll(): Obd2Data {
        val mil = if (hasPid(0x01)) readMilStatus() else null
        val milOn = mil?.first ?: false
        val dtcCodes = if (milOn) readDtcCodes() else emptyList()
        return Obd2Data(
            rpm             = if (hasPid(0x0C)) readRpm() ?: -1 else -1,   // -1 = нет ответа, 0 = двигатель стоит
            voltage         = readVoltage() ?: 0f,  // AT cmd, always available
            coolantTemp     = if (hasPid(0x05)) readCoolantTemp() ?: -40 else -40,
            engineLoad      = if (hasPid(0x04)) readEngineLoad() ?: 0 else 0,
            throttle        = if (hasPid(0x11)) readThrottle() ?: 0 else 0,
            intakeTemp      = if (hasPid(0x0F)) readIntakeTemp() ?: -40 else -40,
            fuelLevel       = if (hasPid(0x2F)) readFuelLevel() ?: -1 else -1,
            obdSpeed        = if (hasPid(0x0D)) readObdSpeed() ?: -1 else -1,
            shortFuelTrim   = if (hasPid(0x06)) readShortFuelTrim() ?: 0f else 0f,
            longFuelTrim    = if (hasPid(0x07)) readLongFuelTrim() ?: 0f else 0f,
            timingAdvance   = if (hasPid(0x0E)) readTimingAdvance() ?: 0f else 0f,
            runTimeSecs     = if (hasPid(0x1F)) readRunTime() ?: 0 else 0,
            milOn           = milOn,
            dtcCount        = mil?.second ?: 0,
            dtcCodes        = dtcCodes
        )
    }

    // ── PID readers ──────────────────────────────────────────────────────

    private fun readRpm(): Int? {
        val bytes = queryPid("010C", "0C", 2) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] shl 8) or bytes[1]) / 4
    }

    private fun readCoolantTemp(): Int? {
        val bytes = queryPid("0105", "05", 1) ?: return null
        if (bytes.isEmpty()) return null
        return bytes[0] - 40
    }

    private fun readEngineLoad(): Int? {
        val bytes = queryPid("0104", "04", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] * 100) / 255
    }

    private fun readThrottle(): Int? {
        val bytes = queryPid("0111", "11", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] * 100) / 255
    }

    private fun readIntakeTemp(): Int? {
        val bytes = queryPid("010F", "0F", 1) ?: return null
        if (bytes.isEmpty()) return null
        return bytes[0] - 40
    }

    private fun readObdSpeed(): Int? {
        val bytes = queryPid("010D", "0D", 1) ?: return null
        if (bytes.isEmpty()) return null
        return bytes[0]
    }

    /** Short-term fuel trim Bank 1 — PID 06. Range: -100% to +99.2% */
    private fun readShortFuelTrim(): Float? {
        val bytes = queryPid("0106", "06", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] / 1.28f) - 100f
    }

    /** Long-term fuel trim Bank 1 — PID 07. Range: -100% to +99.2% */
    private fun readLongFuelTrim(): Float? {
        val bytes = queryPid("0107", "07", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] / 1.28f) - 100f
    }

    /** Timing advance — PID 0E. Range: -64° to +63.5° */
    private fun readTimingAdvance(): Float? {
        val bytes = queryPid("010E", "0E", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] / 2f) - 64f
    }

    /** Run time since engine start — PID 1F. Seconds. */
    private fun readRunTime(): Int? {
        val bytes = queryPid("011F", "1F", 2) ?: return null
        if (bytes.size < 2) return null
        return (bytes[0] shl 8) or bytes[1]
    }

    private fun readMilStatus(): Pair<Boolean, Int>? {
        val bytes = queryPid("0101", "01", 4) ?: return null
        if (bytes.isEmpty()) return null
        val milOn = (bytes[0] and 0x80) != 0
        val dtcCount = bytes[0] and 0x7F
        return Pair(milOn, dtcCount)
    }

    fun readDtcCodes(): List<String> {
        val resp = sendRaw("03")
        return parseDtcResponse(resp)
    }

    internal fun parseDtcResponse(response: String): List<String> {
        val clean = response.replace(" ", "")
            .replace("\r", "").replace("\n", "")
            .uppercase()

        if (clean.contains("NODATA") || clean.contains("ERROR")
            || clean.contains("UNABLE") || clean.contains("STOPPED")
            || clean.contains("BUSBUSY") || clean.contains("CANERROR")) {
            return emptyList()
        }

        val codes = mutableListOf<String>()
        var searchFrom = 0
        while (true) {
            val idx = clean.indexOf("43", searchFrom)
            if (idx < 0) break
            var pos = idx + 2
            for (i in 0 until 3) {
                if (pos + 4 > clean.length) break
                val b1 = clean.substring(pos, pos + 2).toIntOrNull(16) ?: break
                val b2 = clean.substring(pos + 2, pos + 4).toIntOrNull(16) ?: break
                pos += 4
                if (b1 == 0 && b2 == 0) continue
                val typeIdx = (b1 shr 6) and 0x03
                val typeLetter = "PCBU"[typeIdx]
                val numPart = ((b1 and 0x3F) shl 8) or b2
                codes.add(String.format("%c%04X", typeLetter, numPart))
            }
            searchFrom = pos
        }
        return codes.distinct()
    }

    private fun readFuelLevel(): Int? {
        val bytes = queryPid("012F", "2F", 1) ?: return null
        if (bytes.isEmpty()) return null
        return (bytes[0] * 100) / 255
    }

    private fun readVoltage(): Float? {
        val resp = sendRaw("ATRV")
        val match = VOLTAGE_REGEX.find(resp) ?: return null
        return match.groupValues[1].toFloatOrNull()
    }

    // ── Low-level ────────────────────────────────────────────────────────

    private fun queryPid(cmd: String, pid: String, expectedBytes: Int): List<Int>? {
        val resp = sendRaw(cmd)
        return parseResponse(resp, pid, expectedBytes)
    }

    /**
     * Отправляет команду и читает ответ до '>'.
     * Таймаут → возвращает то, что успели прочитать.
     * Обрыв соединения (EOF / ошибка записи / сокет закрыт) → IOException, чтобы цикл опроса
     * мог переподключиться. 8 пустых ответов подряд тоже считаются потерей связи.
     */
    @Throws(java.io.IOException::class)
    private fun sendRaw(cmd: String): String {
        val out = output ?: throw java.io.IOException("not connected")
        val inp = input ?: throw java.io.IOException("not connected")

        while (inp.available() > 0) inp.read()

        out.write("$cmd\r".toByteArray())
        out.flush()

        try { Thread.sleep(50) } catch (_: InterruptedException) {}

        val sb = StringBuilder()
        try {
            while (true) {
                val c = inp.read()
                if (c == -1) throw java.io.IOException("ELM closed connection")
                if (c == '>'.code) break
                sb.append(c.toChar())
            }
        } catch (_: java.net.SocketTimeoutException) {
            // вернём то, что успели прочитать
        }
        val resp = sb.toString().trim()
        if (resp.isEmpty()) {
            if (++emptyStreak >= MAX_EMPTY_STREAK) {
                emptyStreak = 0
                throw java.io.IOException("ELM not responding ($MAX_EMPTY_STREAK timeouts)")
            }
        } else emptyStreak = 0
        return resp
    }

    internal fun parseResponse(response: String, pid: String, expectedBytes: Int): List<Int>? {
        val clean = response.replace(" ", "")
            .replace("\r", "").replace("\n", "")
            .uppercase()

        if (clean.contains("NODATA") || clean.contains("ERROR")
            || clean.contains("UNABLE") || clean.contains("STOPPED")
            || clean.contains("BUSBUSY") || clean.contains("CANERROR")) {
            return null
        }

        val prefix = "41${pid.uppercase()}"
        val idx = clean.indexOf(prefix)
        if (idx < 0) return null

        val dataStart = idx + prefix.length
        if (dataStart + expectedBytes * 2 > clean.length) return null
        val hexData = clean.substring(dataStart, dataStart + expectedBytes * 2)

        return (0 until expectedBytes).map { i ->
            hexData.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
        }
    }

    companion object {
        private const val TAG = "OBD2"
        private const val MAX_EMPTY_STREAK = 8
        private val VOLTAGE_REGEX = Regex("""(\d+\.?\d*)""")
    }
}
