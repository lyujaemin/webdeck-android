package com.webdeck.launcher.data

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object UrlUtils {

    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val DANGEROUS_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")
    private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

    /**
     * Normalizes user-entered URL into a safe http/https URL.
     * Returns empty string if input is blank or uses an unsupported/unsafe scheme.
     */
    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        val candidate = when {
            SCHEME_REGEX.matches(trimmed) -> trimmed
            DANGEROUS_SCHEME_REGEX.matches(trimmed) -> {
                // Allow host:port without scheme (e.g. localhost:3000 or 192.168.0.10:8080)
                val beforeColon = trimmed.substringBefore(':')
                val afterColon = trimmed.substringAfter(':')
                val portPart = afterColon.substringBefore('/')
                if ((beforeColon.equals("localhost", ignoreCase = true) ||
                        beforeColon.contains('.') ||
                        IPV4_REGEX.matches(beforeColon)) &&
                    portPart.isNotEmpty() &&
                    portPart.all { it.isDigit() }
                ) {
                    "http://$trimmed"
                } else {
                    return ""
                }
            }
            trimmed.startsWith("localhost", ignoreCase = true) ||
                IPV4_REGEX.matches(trimmed.substringBefore('/').substringBefore(':')) -> "http://$trimmed"
            else -> "https://$trimmed"
        }

        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return ""
            if (scheme != "http" && scheme != "https") return ""
            val host = uri.host ?: return ""
            if (host.isBlank() || host.contains(' ')) return ""
            candidate
        } catch (_: Exception) {
            ""
        }
    }

    fun isValidWebUrl(raw: String): Boolean {
        val normalized = normalizeUrl(raw)
        if (normalized.isEmpty()) return false
        return try {
            val uri = URI(normalized)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            host == "localhost" ||
                IPV4_REGEX.matches(host) ||
                (host.contains('.') && !host.startsWith('.') && !host.endsWith('.'))
        } catch (_: Exception) {
            false
        }
    }

    fun extractHost(url: String): String {
        val normalized = normalizeUrl(url).ifEmpty { url }
        return try {
            val host = URI(normalized).host ?: return ""
            host.removePrefix("www.")
        } catch (_: Exception) {
            ""
        }
    }

    fun suggestAppName(url: String): String {
        val host = extractHost(url)
        if (host.isBlank()) return ""
        val commonPrefixes = setOf("www", "m", "mobile", "app", "ko", "en", "ja", "zh")
        val segments = host.split('.').filter { it.isNotBlank() }.toMutableList()
        while (segments.size > 2 && segments.first().lowercase(Locale.ROOT) in commonPrefixes) {
            segments.removeAt(0)
        }
        val primary = segments.firstOrNull() ?: host
        return primary.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }

    fun buildFaviconUrl(url: String): String? {
        val host = extractHost(url)
        if (host.isBlank() || host == "localhost" || IPV4_REGEX.matches(host)) return null
        val encoded = URLEncoder.encode(host, StandardCharsets.UTF_8.name())
        return "https://www.google.com/s2/favicons?domain=$encoded&sz=128"
    }

    fun isHttpOrHttps(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
