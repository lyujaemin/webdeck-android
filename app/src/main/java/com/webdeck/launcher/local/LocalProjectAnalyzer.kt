package com.webdeck.launcher.local

import com.webdeck.launcher.data.WebAppSourceType
import java.io.File
import java.util.Locale

data class ProjectAnalysisResult(
    val sourceType: WebAppSourceType,
    /** Directory relative to projectRoot to serve directly (when LOCAL_STATIC) */
    val serveRelativePath: String,
    /** Directory relative to projectRoot holding source files (when LOCAL_VITE_SOURCE) */
    val sourceRelativePath: String,
    val suggestedName: String,
    val detectedStack: String,
    val entryHtmlFile: String
)

object LocalProjectAnalyzer {

    private val GENERIC_TITLES = setOf(
        "vite + react + ts",
        "vite + react",
        "vite app",
        "react app",
        "document",
        "index",
        "webapp"
    )

    private val MODULE_SRC_REGEX = Regex(
        """<script\b[^>]*\bsrc\s*=\s*["']([^"']+\.(?:tsx|ts|jsx))(?:\?[^"']*)?["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )

    private val TITLE_REGEX = Regex(
        """<title\b[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val PKG_NAME_REGEX = Regex(""""name"\s*:\s*"([^"]+)"""")

    /**
     * Unwraps single top-level wrapper folders commonly created when zipping a project directory
     * (e.g. `jeongsi-lens.zip` containing `jeongsi-lens/package.json`).
     */
    fun unwrapSingleRootDirectory(extractedRoot: File): File {
        var current = extractedRoot
        repeat(4) {
            val children = current.listFiles().orEmpty()
                .filterNot { it.name == "__MACOSX" || it.name == ".DS_Store" }
            if (children.size == 1 && children[0].isDirectory) {
                current = children[0]
            } else {
                return current
            }
        }
        return current
    }

    /**
     * Analyzes an extracted project directory and classifies it as either a directly runnable
     * static/built bundle (`dist/`, `build/`, HTML/CSS/JS) or an unbuilt Vite/React/TS source
     * project requiring on-device esbuild bundling.
     */
    fun analyze(projectRoot: File, fallbackName: String): ProjectAnalysisResult {
        // 1. Check pre-built output folders first (dist/, build/, out/)
        val builtFolders = listOf("dist", "build", "out")
        for (folder in builtFolders) {
            val dir = File(projectRoot, folder)
            val idx = File(dir, "index.html")
            if (dir.isDirectory && idx.isFile) {
                val html = runCatching { idx.readText() }.getOrDefault("")
                if (!MODULE_SRC_REGEX.containsMatchIn(html)) {
                    val name = extractBestName(projectRoot, html, fallbackName)
                    return ProjectAnalysisResult(
                        sourceType = WebAppSourceType.LOCAL_STATIC,
                        serveRelativePath = folder,
                        sourceRelativePath = "",
                        suggestedName = name,
                        detectedStack = "빌드된 웹앱 ($folder/)",
                        entryHtmlFile = "index.html"
                    )
                }
            }
        }

        // 2. Check root index.html
        val rootIndex = File(projectRoot, "index.html")
        val pkgJsonFile = File(projectRoot, "package.json")
        val pkgJsonText = if (pkgJsonFile.isFile) runCatching { pkgJsonFile.readText() }.getOrDefault("") else ""

        if (rootIndex.isFile) {
            val html = runCatching { rootIndex.readText() }.getOrDefault("")
            val hasUncompiledEntry = MODULE_SRC_REGEX.containsMatchIn(html) ||
                (pkgJsonFile.isFile && hasSourceEntryFile(projectRoot) && html.contains("/src/"))

            val name = extractBestName(projectRoot, html, fallbackName)
            if (hasUncompiledEntry) {
                return ProjectAnalysisResult(
                    sourceType = WebAppSourceType.LOCAL_VITE_SOURCE,
                    serveRelativePath = "",
                    sourceRelativePath = "",
                    suggestedName = name,
                    detectedStack = describeSourceStack(pkgJsonText),
                    entryHtmlFile = "index.html"
                )
            }

            return ProjectAnalysisResult(
                sourceType = WebAppSourceType.LOCAL_STATIC,
                serveRelativePath = "",
                sourceRelativePath = "",
                suggestedName = name,
                detectedStack = "정적 HTML/CSS/JS",
                entryHtmlFile = "index.html"
            )
        }

        // 3. Check if package.json + src/main.tsx exists even without root index.html
        if (pkgJsonFile.isFile && hasSourceEntryFile(projectRoot)) {
            val name = extractBestName(projectRoot, "", fallbackName)
            return ProjectAnalysisResult(
                sourceType = WebAppSourceType.LOCAL_VITE_SOURCE,
                serveRelativePath = "",
                sourceRelativePath = "",
                suggestedName = name,
                detectedStack = describeSourceStack(pkgJsonText),
                entryHtmlFile = "index.html"
            )
        }

        // 4. Fallback: find any .html file in root directory
        val anyHtml = projectRoot.listFiles().orEmpty()
            .firstOrNull { it.isFile && it.extension.lowercase(Locale.ROOT) in setOf("html", "htm") }
        if (anyHtml != null) {
            val html = runCatching { anyHtml.readText() }.getOrDefault("")
            val name = extractBestName(projectRoot, html, fallbackName)
            return ProjectAnalysisResult(
                sourceType = WebAppSourceType.LOCAL_STATIC,
                serveRelativePath = "",
                sourceRelativePath = "",
                suggestedName = name,
                detectedStack = "단일 HTML 웹앱",
                entryHtmlFile = anyHtml.name
            )
        }

        error("실행할 수 있는 index.html 또는 웹앱 소스(src/main.tsx 등)를 찾지 못했습니다.")
    }

    private fun hasSourceEntryFile(root: File): Boolean {
        val candidates = listOf(
            "src/main.tsx",
            "src/main.jsx",
            "src/index.tsx",
            "src/index.jsx",
            "src/main.ts",
            "src/main.js"
        )
        return candidates.any { File(root, it).isFile }
    }

    private fun describeSourceStack(pkgJsonText: String): String {
        val parts = mutableListOf<String>()
        if (pkgJsonText.contains("\"vite\"")) parts.add("Vite")
        if (pkgJsonText.contains("\"react\"")) parts.add("React")
        else if (pkgJsonText.contains("\"vue\"")) parts.add("Vue")
        else if (pkgJsonText.contains("\"svelte\"")) parts.add("Svelte")
        if (pkgJsonText.contains("\"typescript\"")) parts.add("TS")
        return if (parts.isEmpty()) "프론트엔드 소스 프로젝트" else parts.joinToString(" · ")
    }

    private fun extractBestName(root: File, html: String, fallbackName: String): String {
        val htmlTitle = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
        if (!htmlTitle.isNullOrBlank() && htmlTitle.lowercase(Locale.ROOT) !in GENERIC_TITLES) {
            return htmlTitle.take(40)
        }

        val pkgFile = File(root, "package.json")
        if (pkgFile.isFile) {
            val pkgText = runCatching { pkgFile.readText() }.getOrDefault("")
            val rawName = PKG_NAME_REGEX.find(pkgText)?.groupValues?.getOrNull(1)
            if (!rawName.isNullOrBlank()) {
                return prettifyIdentifier(rawName)
            }
        }

        return prettifyIdentifier(fallbackName).ifBlank { "로컬 웹앱" }
    }

    fun prettifyIdentifier(raw: String): String {
        val clean = raw
            .substringAfterLast('/')
            .removeSuffix(".zip")
            .removeSuffix(".html")
            .removeSuffix(".htm")
            .trim()
        if (clean.isBlank()) return ""
        return clean.split('-', '_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
    }
}
