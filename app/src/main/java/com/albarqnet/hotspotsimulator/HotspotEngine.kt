package com.albarqnet.hotspotsimulator

import org.json.JSONObject
import java.util.Locale
import java.net.URLEncoder
import java.security.MessageDigest
import java.nio.charset.StandardCharsets

data class SessionSnapshot(
    val connected: Boolean,
    val username: String = "",
    val uptimeText: String = "",
    val ip: String = "192.0.2.100",
    val bytesIn: Long = 0,
    val bytesOut: Long = 0
)

data class TestCard(val title: String, val username: String, val password: String)

object TestCards {
    val presets = listOf(
        TestCard("بطاقة صحيحة", "BARQ-1001", "1234"),
        TestCard("بطاقة ثانية", "BARQ-2026", "2026"),
        TestCard("كلمة مرور خاطئة", "BARQ-1001", "0000"),
        TestCard("بطاقة منتهية", "EXPIRED-2000", "2000"),
        TestCard("الرصيد منتهٍ", "TRAFFIC-3000", "3000"),
        TestCard("بطاقة غير موجودة", "NO-CARD-404", "4040")
    )
}

class HotspotEngine {
    private data class ActiveSession(
        val username: String,
        val mac: String,
        val speed: String,
        val connectedAt: Long,
        val ip: String
    )

    @Volatile private var active: ActiveSession? = null
    @Volatile private var lastError: String = ""

    fun snapshot(): SessionSnapshot {
        val current = active ?: return SessionSnapshot(false)
        val seconds = ((System.currentTimeMillis() - current.connectedAt) / 1000L).coerceAtLeast(0)
        return SessionSnapshot(
            connected = true,
            username = current.username,
            uptimeText = formatDuration(seconds),
            ip = current.ip,
            bytesIn = seconds * 18_432L,
            bytesOut = seconds * 45_056L
        )
    }

    fun handleLogin(params: Map<String, String>): String {
        val username = value(params, "username", "user", "card", "voucher", "login", "identity")
            .ifBlank {
                params.entries.firstOrNull {
                    val key = it.key.lowercase(Locale.ROOT)
                    key.contains("user") || key.contains("card") || key.contains("voucher") || key.contains("login") || key.contains("code")
                }?.value.orEmpty()
            }.trim()
        val password = value(params, "password", "pass", "pwd").ifBlank {
            params.entries.firstOrNull {
                val key = it.key.lowercase(Locale.ROOT)
                key.contains("password") || key.contains("pass") || key.contains("pwd")
            }?.value.orEmpty()
        }
        val normalized = username.uppercase(Locale.ROOT)

        if (username.isBlank()) {
            val current = active
            if (current != null) return sessionJson(current, "onLoggedIn")
            lastError = ""
            return JSONObject()
                .put("logged_in", false)
                .put("link_login_only", "/login")
                .put("link_logout", "/logout")
                .put("link_status", "/status")
                .put("nas_id", "AL-BARQ NET Simulator")
                .put("ip", "192.0.2.100")
                .put("mac", "02%3A00%3A00%3A00%3A00%3A01")
                .put("trial", "no")
                .put("username", "")
                .put("action", "onLoginStart")
                .toString()
        }

        val error = when {
            normalized == "EXPIRED-2000" -> "uptime limit reached"
            normalized == "TRAFFIC-3000" -> "transfer limit reached"
            normalized == "BARQ-1001" && !passwordMatches(password, "1234") -> "invalid password"
            normalized == "BARQ-2026" && !passwordMatches(password, "2026") -> "invalid password"
            normalized == "BARQ-1001" || normalized == "BARQ-2026" -> ""
            else -> "invalid username or password"
        }

        if (error.isNotEmpty()) {
            active = null
            lastError = error
            return JSONObject()
                .put("logged_in", false)
                .put("link_login_only", "/login")
                .put("error_orig", error)
                .put("error", error)
                .put("username", "")
                .put("mac", "02%3A00%3A00%3A00%3A00%3A01")
                .put("trial", "no")
                .put("action", "onLoginError")
                .toString()
        }

        val speed = value(params, "domain", "speed").ifBlank { "512K/1024K" }
        val session = ActiveSession(
            username = username,
            mac = "02%3A00%3A00%3A00%3A00%3A01",
            speed = speed,
            connectedAt = System.currentTimeMillis(),
            ip = "192.0.2.100"
        )
        active = session
        lastError = ""
        return sessionJson(session, "onLoggedIn")
    }

    fun handleStatus(): String {
        val current = active
        if (current == null) {
            return JSONObject()
                .put("logged_in", false)
                .put("action", "onStatusQuery")
                .put("username", "")
                .put("mac", "02%3A00%3A00%3A00%3A00%3A01")
                .put("ip", "192.0.2.100")
                .toString()
        }
        return sessionJson(current, "onStatusQuery")
    }

    fun handleLogout(): String {
        active = null
        lastError = ""
        return JSONObject()
            .put("logged_in", false)
            .put("username", "null")
            .put("mac", "02%3A00%3A00%3A00%3A00%3A01")
            .put("ip", "192.0.2.100")
            .put("action", "onLoggedOut")
            .toString()
    }

    fun templateVariables(params: Map<String, String>): Map<String, String> {
        val state = snapshot()
        val currentError = lastError
        val variables = linkedMapOf(
            "var" to (params["var"] ?: ""),
            "logged-in" to state.connected.toString(),
            "link-login-only" to "/login",
            "link-login" to "/login",
            "link-logout" to "/logout",
            "link-status" to "/status",
            "link-orig" to (params["dst"] ?: "/"),
            "link-orig-esc" to URLEncoder.encode(params["dst"] ?: "/", StandardCharsets.UTF_8.name()),
            "link-redirect" to (params["dst"] ?: "/"),
            "identity" to "AL-BARQ NET Simulator",
            "server-name" to "AL-BARQ NET Simulator",
            "ip" to state.ip,
            "mac" to "02:00:00:00:00:01",
            "mac-esc" to "02%3A00%3A00%3A00%3A00%3A01",
            "username-esc" to URLEncoder.encode(state.username, StandardCharsets.UTF_8.name()),
            "user-esc" to URLEncoder.encode(state.username, StandardCharsets.UTF_8.name()),
            "chap-id" to "\\001",
            "chap-challenge" to "\\357\\015\\330\\013\\021\\234\\145\\245\\303\\253\\142\\246\\133\\175\\375\\316",
            "popup" to "false",
            "refresh-timeout" to "1m",
            "session-id" to "ALBARQ-LOCAL",
            "advert-pending" to "no",
            "http-status" to "",
            "http-header" to "",
            "trial" to "no",
            "username" to state.username,
            "username2" to state.username,
            "error" to currentError,
            "error-orig" to currentError,
            "domain" to (params["domain"] ?: ""),
            "bytes-in" to state.bytesIn.toString(),
            "bytes-out" to state.bytesOut.toString(),
            "bytes-in-nice" to "${state.bytesIn} B",
            "bytes-out-nice" to "${state.bytesOut} B",
            "remain-bytes-total" to (100L * 1024L * 1024L - state.bytesIn - state.bytesOut).coerceAtLeast(0).toString(),
            "remain-bytes-in" to (50L * 1024L * 1024L - state.bytesIn).coerceAtLeast(0).toString(),
            "remain-bytes-out" to (50L * 1024L * 1024L - state.bytesOut).coerceAtLeast(0).toString(),
            "session-time-left" to if (state.connected) "59m59s" else "",
            "session-time-left-secs" to if (state.connected) "3599" else "0",
            "uptime" to state.uptimeText,
            "uptime-secs" to if (state.connected) ((System.currentTimeMillis() - (active?.connectedAt ?: System.currentTimeMillis())) / 1000L).toString() else "0",
            "login-by" to "http-chap",
            "packets-in" to (state.bytesIn / 1024L).toString(),
            "packets-out" to (state.bytesOut / 1024L).toString(),
            "bytesm" to "m056fd9fdfdsffsdffdfd1697455${state.username}dsfd6571fgfgfgfgdf53sdfdsfgsd14"
        )
        params.forEach { (key, value) -> variables.putIfAbsent(key, value) }
        return variables
    }

    private fun sessionJson(session: ActiveSession, action: String): String {
        val state = snapshot()
        val remain = (100L * 1024L * 1024L - state.bytesIn - state.bytesOut).coerceAtLeast(0)
        val remainIn = (50L * 1024L * 1024L - state.bytesIn).coerceAtLeast(0)
        val remainOut = (50L * 1024L * 1024L - state.bytesOut).coerceAtLeast(0)
        val elapsed = ((System.currentTimeMillis() - session.connectedAt) / 1000L).coerceAtLeast(0)
        val secondsLeft = (3600L - elapsed).coerceAtLeast(0)
        return JSONObject()
            .put("logged_in", true)
            .put("link_login_only", "/login")
            .put("link_login", "/login")
            .put("link_logout", "/logout")
            .put("link_status", "/status")
            .put("link_orig", "/")
            .put("username", session.username)
            .put("username2", session.username)
            .put("nas_id", "AL-BARQ NET Simulator")
            .put("ip", session.ip)
            .put("mac", session.mac)
            .put("mac_esc", "02%3A00%3A00%3A00%3A00%3A01")
            .put("server_name", "AL-BARQ NET Simulator")
            .put("login_by", "http-chap")
            .put("trial", "no")
            .put("sspeed", session.speed + "_")
            .put("update", session.speed + "_Uoff")
            .put("domain", session.speed)
            .put("bytes_in", state.bytesIn.toString())
            .put("bytes_out", state.bytesOut.toString())
            .put("bytes_in_nice", "${state.bytesIn} B")
            .put("bytes_out_nice", "${state.bytesOut} B")
            .put("remain_bytes_total", remain.toString())
            .put("remain_bytes_in", remainIn.toString())
            .put("remain_bytes_out", remainOut.toString())
            .put("packets_in", (state.bytesIn / 1024L).toString())
            .put("packets_out", (state.bytesOut / 1024L).toString())
            .put("session_time_left", formatDuration(secondsLeft))
            .put("session_time_left_secs", secondsLeft.toString())
            .put("uptime", state.uptimeText)
            .put("uptime_secs", elapsed.toString())
            .put("bytesm", "m056fd9fdfdsffsdffdfd1697455${session.username}dsfd6571fgfgfgfgdf53sdfdsfgsd14")
            .put("action", action)
            .toString()
    }

    private fun passwordMatches(provided: String, plainText: String): Boolean =
        provided == plainText || provided.equals(chapHash(plainText), ignoreCase = true)

    private fun chapHash(password: String): String {
        val digest = MessageDigest.getInstance("MD5")
        digest.update(byteArrayOf(0x01))
        digest.update(password.toByteArray(Charsets.UTF_8))
        digest.update(byteArrayOf(
            0xEF.toByte(), 0x0D, 0xD8.toByte(), 0x0B, 0x11, 0x9C.toByte(), 0x65, 0xA5.toByte(),
            0xC3.toByte(), 0xAB.toByte(), 0x62, 0xA6.toByte(), 0x5B, 0x7D, 0xFD.toByte(), 0xCE.toByte()
        ))
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
    private fun value(params: Map<String, String>, vararg names: String): String {
        for (name in names) {
            params[name]?.let { return it }
            params.entries.firstOrNull { it.key.equals(name, true) }?.value?.let { return it }
        }
        return ""
    }

    private fun formatDuration(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return buildString {
            if (hours > 0) append(hours).append("h")
            if (minutes > 0 || hours > 0) append(minutes).append("m")
            append(secs).append("s")
        }
    }
}
