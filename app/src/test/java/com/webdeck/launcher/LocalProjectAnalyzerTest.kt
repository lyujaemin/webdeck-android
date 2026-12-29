package com.webdeck.launcher

import com.webdeck.launcher.data.WebAppSourceType
import com.webdeck.launcher.local.LocalProjectAnalyzer
import com.webdeck.launcher.local.MimeTypeHelper
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalProjectAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun analyze_detectsUnbuiltViteReactTypeScriptProject() {
        val root = tempFolder.newFolder("jeongsi-lens")
        File(root, "package.json").writeText(
            """
            {
              "name": "jeongsi-lens",
              "dependencies": { "react": "^18.3.1", "react-dom": "^18.3.1" },
              "devDependencies": { "vite": "^5.4.0", "typescript": "^5.6.0" }
            }
            """.trimIndent()
        )
        File(root, "index.html").writeText(
            """
            <!doctype html>
            <html>
              <head><title>Jeongsi Lens</title></head>
              <body>
                <div id="root"></div>
                <script type="module" src="/src/main.tsx"></script>
              </body>
            </html>
            """.trimIndent()
        )
        val srcDir = File(root, "src").apply { mkdirs() }
        File(srcDir, "main.tsx").writeText("console.log('hi');")

        val result = LocalProjectAnalyzer.analyze(root, "jeongsi-lens.zip")
        assertEquals(WebAppSourceType.LOCAL_VITE_SOURCE, result.sourceType)
        assertEquals("Jeongsi Lens", result.suggestedName)
        assertEquals("Vite · React · TS", result.detectedStack)
    }

    @Test
    fun analyze_prefersPrebuiltDistDirectoryOverSource() {
        val root = tempFolder.newFolder("prebuilt-app")
        File(root, "package.json").writeText("""{"name":"my-dashboard"}""")
        File(root, "index.html").writeText("""<script type="module" src="/src/main.tsx"></script>""")
        val distDir = File(root, "dist").apply { mkdirs() }
        File(distDir, "index.html").writeText(
            """
            <!doctype html>
            <html>
              <head><title>My Dashboard</title></head>
              <body><script type="module" src="/assets/index-abc.js"></script></body>
            </html>
            """.trimIndent()
        )

        val result = LocalProjectAnalyzer.analyze(root, "prebuilt.zip")
        assertEquals(WebAppSourceType.LOCAL_STATIC, result.sourceType)
        assertEquals("dist", result.serveRelativePath)
        assertEquals("My Dashboard", result.suggestedName)
    }

    @Test
    fun unwrapSingleRootDirectory_unwrapsZipWrapperAndIgnoresMacOsx() {
        val staging = tempFolder.newFolder("staging")
        File(staging, "__MACOSX").mkdirs()
        val inner = File(staging, "jeongsi-lens").apply { mkdirs() }
        File(inner, "index.html").writeText("<html></html>")

        val unwrapped = LocalProjectAnalyzer.unwrapSingleRootDirectory(staging)
        assertEquals(inner.canonicalPath, unwrapped.canonicalPath)
    }

    @Test
    fun mimeTypeHelper_returnsModuleCompatibleJsAndWasmTypes() {
        assertEquals("application/javascript" to "UTF-8", MimeTypeHelper.mimeAndEncodingFor("bundle.js"))
        assertEquals("application/javascript" to "UTF-8", MimeTypeHelper.mimeAndEncodingFor("mod.mjs"))
        assertEquals("application/wasm" to null, MimeTypeHelper.mimeAndEncodingFor("esbuild.wasm"))
        assertEquals("text/css" to "UTF-8", MimeTypeHelper.mimeAndEncodingFor("style.css"))
    }

    @Test
    fun dataUrlDownloadHelper_infersJsonExtensionAndMimeType() {
        assertEquals(
            "jeongsi-backup.json",
            com.webdeck.launcher.ui.webapp.DataUrlDownloadHelper.sanitizeFilename(
                "jeongsi-backup",
                "application/json"
            )
        )
        assertEquals(
            "application/json",
            com.webdeck.launcher.ui.webapp.DataUrlDownloadHelper.resolveDownloadMimeType(
                "jeongsi-backup.json",
                "application/octet-stream"
            )
        )
    }

    @Test
    fun localWebAppServer_injectsEarlyScriptInsideHead() {
        val html = "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>"
        val injected = com.webdeck.launcher.local.LocalWebAppServer.injectEarlyScript(html, "window.__ok=1;")
        val headIdx = injected.indexOf("<head>")
        val scriptIdx = injected.indexOf("window.__ok=1;")
        val metaIdx = injected.indexOf("<meta")
        org.junit.Assert.assertTrue(scriptIdx in (headIdx + 1) until metaIdx)
    }
}
