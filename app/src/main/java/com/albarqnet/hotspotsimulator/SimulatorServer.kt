package com.albarqnet.hotspotsimulator

import android.net.Uri
import android.webkit.MimeTypeMap
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset
import java.util.Locale

class SimulatorServer(
    private val templateRoot: File,
    private val engine: HotspotEngine
) : NanoHTTPD("127.0.0.1", 18765) {

    val baseUrl: String = "http://127.0.0.1:18765"

    override fun serve(session: IHTTPSession): Response {
        val path = Uri.decode(session.uri ?: "/").ifBlank { "/" }
        val params = linkedMapOf<String, String>()
        session.parameters.forEach { (key, values) -> params[key] = values.firstOrNull() ?: "" }

        if (session.method == Method.POST || session.method == Method.PUT) {
            try {
                val files = HashMap<String, String>()
                session.parseBody(files)
                val body = files["postData"]
                if (!body.isNullOrBlank()) {
                    body.split("&").forEach { pair ->
                        val parts = pair.split("=", limit = 2)
                        val key = Uri.decode(parts[0].replace("+", "%20"))
                        val value = if (parts.size > 1) Uri.decode(parts[1].replace("+", "%20")) else ""
                        if (key.isNotBlank()) params[key] = value
                    }
                }
            } catch (_: Exception) {
                // Continue with URL parameters if the POST body could not be parsed.
            }
        }

        val route = path.lowercase(Locale.ROOT)
        val callback = params.containsKey("var") || params.containsKey("callback") || params.containsKey("action") || params.keys.any { it.equals("username", true) || it.equals("user", true) || it.equals("password", true) || it.equals("pass", true) || it.equals("voucher", true) || it.equals("card", true) }
        when (route) {
            "/login" -> if (session.method == Method.POST || callback) return jsonResponse(engine.handleLogin(params))
            "/status" -> if (callback || !File(templateRoot, "status.html").isFile) return jsonResponse(engine.handleStatus())
            "/logout" -> if (session.method == Method.POST || callback || !File(templateRoot, "logout.html").isFile) return jsonResponse(engine.handleLogout())
        }

        var relative = when (route) {
            "/login" -> "login.html"
            "/status" -> "status.html"
            "/logout" -> "logout.html"
            else -> path.trimStart('/')
        }
        if (relative.isBlank()) relative = when {
            File(templateRoot, "index.html").isFile -> "index.html"
            File(templateRoot, "login.html").isFile -> "login.html"
            File(templateRoot, "redirect.html").isFile -> "redirect.html"
            else -> "index.html"
        }
        if (relative.endsWith("/")) relative += "index.html"
        val requested = File(templateRoot, relative).canonicalFile
        val rootPath = templateRoot.canonicalPath
        if (requested.path != rootPath && !requested.path.startsWith(rootPath + File.separator)) {
            return textResponse(Response.Status.FORBIDDEN, "text/plain; charset=utf-8", "Path rejected")
        }
        if (!requested.isFile) {
            return textResponse(
                Response.Status.NOT_FOUND,
                "text/html; charset=utf-8",
                "<html lang=\"ar\" dir=\"rtl\"><meta charset=\"utf-8\"><body>الملف غير موجود: ${escapeHtml(path)}</body></html>"
            )
        }

        val mime = mimeType(requested)
        return try {
            if (isTextFile(requested, mime)) {
                var content = requested.readText(Charset.forName("UTF-8"))
                if (requested.extension.equals("html", true) || requested.extension.equals("htm", true)) {
                    content = MikroTikTemplateRenderer.render(content, engine.templateVariables(params))
                }
                textResponse(Response.Status.OK, mime, content)
            } else {
                val response = newFixedLengthResponse(
                    Response.Status.OK,
                    mime,
                    FileInputStream(requested),
                    requested.length()
                )
                addDefaultHeaders(response)
                response
            }
        } catch (e: Exception) {
            textResponse(Response.Status.INTERNAL_ERROR, "text/plain; charset=utf-8", "Read error: ${e.message}")
        }
    }

    private fun jsonResponse(body: String): Response =
        textResponse(Response.Status.OK, "application/json; charset=utf-8", body)

    private fun textResponse(status: Response.IStatus, mime: String, body: String): Response {
        val response = newFixedLengthResponse(status, mime, body)
        addDefaultHeaders(response)
        return response
    }

    private fun addDefaultHeaders(response: Response) {
        response.addHeader("Cache-Control", "no-store, no-cache, must-revalidate")
        response.addHeader("Pragma", "no-cache")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("X-Frame-Options", "SAMEORIGIN")
    }

    private fun mimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        val guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return when {
            guessed != null && guessed.startsWith("text/") -> "$guessed; charset=utf-8"
            guessed == "application/javascript" -> "application/javascript; charset=utf-8"
            ext == "js" -> "application/javascript; charset=utf-8"
            ext == "json" -> "application/json; charset=utf-8"
            ext == "woff2" -> "font/woff2"
            ext == "woff" -> "font/woff"
            ext == "ttf" -> "font/ttf"
            ext == "svg" -> "image/svg+xml"
            else -> guessed ?: "application/octet-stream"
        }
    }

    private fun isTextFile(file: File, mime: String): Boolean =
        mime.startsWith("text/") || mime.contains("javascript") ||
            file.extension.lowercase(Locale.ROOT) in setOf("html", "htm", "css", "js", "json", "xml", "txt", "svg", "map")

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}

private object MikroTikTemplateRenderer {
    private data class Frame(
        val parentActive: Boolean,
        val condition: Boolean,
        var inElse: Boolean = false
    )

    fun render(source: String, variables: Map<String, String>): String {
        val directive = Regex("""\$\((if\s+[^)]*|else|endif)\)""", RegexOption.IGNORE_CASE)
        val frames = mutableListOf<Frame>()
        val output = StringBuilder()
        var cursor = 0

        fun active(): Boolean = frames.all { frame ->
            frame.parentActive && (if (frame.inElse) !frame.condition else frame.condition)
        }

        directive.findAll(source).forEach { match ->
            if (active()) output.append(source, cursor, match.range.first)
            val token = match.groupValues[1].trim()
            when {
                token.startsWith("if ", true) -> {
                    val parent = active()
                    frames.add(Frame(parent, evaluate(token.substringAfter("if").trim(), variables)))
                }
                token.equals("else", true) -> if (frames.isNotEmpty()) frames.last().inElse = true
                token.equals("endif", true) -> if (frames.isNotEmpty()) frames.removeAt(frames.lastIndex)
            }
            cursor = match.range.last + 1
        }
        if (active()) output.append(source.substring(cursor))
        return replaceVariables(output.toString(), variables)
    }

    private fun evaluate(expression: String, variables: Map<String, String>): Boolean {
        val comparison = Regex("""^([\w.-]+)\s*(==|!=|>=|<=|>|<|=)\s*["']?(.*?)["']?$""")
        val match = comparison.find(expression)
        if (match != null) {
            val actual = variables[match.groupValues[1]] ?: ""
            val operator = match.groupValues[2]
            val expected = match.groupValues[3].trim().removeSurrounding("\"").removeSurrounding("'")
            return when (operator) {
                "==", "=" -> actual == expected
                "!=" -> actual != expected
                ">" -> actual.toDoubleOrNull()?.let { it > (expected.toDoubleOrNull() ?: 0.0) } ?: (actual > expected)
                "<" -> actual.toDoubleOrNull()?.let { it < (expected.toDoubleOrNull() ?: 0.0) } ?: (actual < expected)
                ">=" -> actual.toDoubleOrNull()?.let { it >= (expected.toDoubleOrNull() ?: 0.0) } ?: (actual >= expected)
                "<=" -> actual.toDoubleOrNull()?.let { it <= (expected.toDoubleOrNull() ?: 0.0) } ?: (actual <= expected)
                else -> false
            }
        }
        val value = variables[expression] ?: ""
        return value.isNotBlank() && value != "0" &&
            !value.equals("false", true) && !value.equals("no", true)
    }

    private fun replaceVariables(source: String, variables: Map<String, String>): String {
        val macro = Regex("""\$\(([A-Za-z0-9_-]+)\)""")
        return macro.replace(source) { match -> variables[match.groupValues[1]] ?: "" }
    }
}
