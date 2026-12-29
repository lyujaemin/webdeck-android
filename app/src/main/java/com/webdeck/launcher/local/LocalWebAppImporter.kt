package com.webdeck.launcher.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.webdeck.launcher.data.BuildStatus
import com.webdeck.launcher.data.WebAppColors
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.data.WebAppSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object LocalWebAppImporter {

    private val SKIPPED_DIRECTORIES = setOf(
        "node_modules",
        ".git",
        "__MACOSX",
        ".next",
        ".nuxt",
        ".cache",
        ".vite"
    )

    private const val MAX_EXTRACTED_BYTES = 150L * 1024L * 1024L // 150 MB guard against zip bombs

    fun appBaseDir(context: Context, appId: String): File {
        return File(File(context.filesDir, "webapps"), appId)
    }

    fun resolveServeDir(context: Context, app: WebAppItem): File? {
        val rel = app.localServeDir ?: return null
        return File(appBaseDir(context, app.id), rel)
    }

    fun resolveSourceDir(context: Context, app: WebAppItem): File? {
        val rel = app.localSourceDir ?: return null
        return File(appBaseDir(context, app.id), rel)
    }

    fun deleteAppFiles(context: Context, appId: String) {
        runCatching {
            appBaseDir(context, appId).deleteRecursively()
        }
    }

    suspend fun importFromZipUri(context: Context, uri: Uri): WebAppItem = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: "webapp.zip"
        val appId = WebAppItem.generateSafeAppId()
        val appRoot = appBaseDir(context, appId)
        val stagingDir = File(appRoot, "_staging").apply { mkdirs() }

        try {
            extractZipSafely(context, uri, stagingDir)
            val projectRoot = LocalProjectAnalyzer.unwrapSingleRootDirectory(stagingDir)
            finalizeImportedDirectory(appId, appRoot, projectRoot, displayName)
        } catch (e: Exception) {
            appRoot.deleteRecursively()
            throw e
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    suspend fun importFromHtmlUri(context: Context, uri: Uri): WebAppItem = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: "index.html"
        val appId = WebAppItem.generateSafeAppId()
        val appRoot = appBaseDir(context, appId)
        val siteDir = File(appRoot, "site").apply { mkdirs() }

        try {
            val outFile = File(siteDir, "index.html")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("선택한 HTML 파일을 읽을 수 없습니다.")

            val analysis = LocalProjectAnalyzer.analyze(siteDir, displayName)
            WebAppItem(
                id = appId,
                name = analysis.suggestedName,
                url = WebAppItem.virtualOriginFor(appId),
                sourceType = WebAppSourceType.LOCAL_STATIC,
                localServeDir = "site",
                localSourceDir = null,
                buildStatus = BuildStatus.READY,
                detectedStack = "단일 HTML 웹앱",
                fileCount = 1,
                totalSizeBytes = outFile.length(),
                iconColorHex = WebAppColors.colorForSeed(analysis.suggestedName)
            )
        } catch (e: Exception) {
            appRoot.deleteRecursively()
            throw e
        }
    }

    suspend fun importFromFolderUri(context: Context, treeUri: Uri): WebAppItem = withContext(Dispatchers.IO) {
        val docRoot = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("선택한 폴더에 접근할 수 없습니다.")
        val folderName = docRoot.name ?: "Local WebApp"
        val appId = WebAppItem.generateSafeAppId()
        val appRoot = appBaseDir(context, appId)
        val stagingDir = File(appRoot, "_staging").apply { mkdirs() }

        try {
            var copiedBytes = 0L
            copyDocumentTree(context, docRoot, stagingDir) { added ->
                copiedBytes += added
                if (copiedBytes > MAX_EXTRACTED_BYTES) {
                    error("프로젝트 크기가 150MB를 초과합니다. node_modules를 제외하고 다시 시도해 주세요.")
                }
            }
            val projectRoot = LocalProjectAnalyzer.unwrapSingleRootDirectory(stagingDir)
            finalizeImportedDirectory(appId, appRoot, projectRoot, folderName)
        } catch (e: Exception) {
            appRoot.deleteRecursively()
            throw e
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    suspend fun installBuiltInSampleApp(context: Context): WebAppItem = withContext(Dispatchers.IO) {
        val appId = "sample-notes"
        val appRoot = appBaseDir(context, appId)
        val siteDir = File(appRoot, "site").apply {
            deleteRecursively()
            mkdirs()
        }
        val outFile = File(siteDir, "index.html")
        context.assets.open("sample-app/index.html").use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
        WebAppItem(
            id = appId,
            name = "오프라인 노트 샘플",
            url = WebAppItem.virtualOriginFor(appId),
            sourceType = WebAppSourceType.LOCAL_STATIC,
            localServeDir = "site",
            buildStatus = BuildStatus.READY,
            detectedStack = "내장 오프라인 샘플",
            fileCount = 1,
            totalSizeBytes = outFile.length(),
            iconColorHex = 0xFF0F766E,
            iconEmoji = "📝"
        )
    }

    private fun finalizeImportedDirectory(
        appId: String,
        appRoot: File,
        projectRoot: File,
        fallbackName: String
    ): WebAppItem {
        val analysis = LocalProjectAnalyzer.analyze(projectRoot, fallbackName)
        return when (analysis.sourceType) {
            WebAppSourceType.LOCAL_STATIC -> {
                val sourceDir = if (analysis.serveRelativePath.isBlank()) {
                    projectRoot
                } else {
                    File(projectRoot, analysis.serveRelativePath)
                }
                val siteDir = File(appRoot, "site")
                sourceDir.copyRecursively(siteDir, overwrite = true)

                // If entry HTML was named something other than index.html, copy as index.html
                if (analysis.entryHtmlFile != "index.html") {
                    val orig = File(siteDir, analysis.entryHtmlFile)
                    val idx = File(siteDir, "index.html")
                    if (orig.isFile && !idx.exists()) {
                        orig.copyTo(idx, overwrite = true)
                    }
                }

                val (count, bytes) = countFilesAndBytes(siteDir)
                WebAppItem(
                    id = appId,
                    name = analysis.suggestedName,
                    url = WebAppItem.virtualOriginFor(appId),
                    sourceType = WebAppSourceType.LOCAL_STATIC,
                    localServeDir = "site",
                    localSourceDir = null,
                    buildStatus = BuildStatus.READY,
                    detectedStack = analysis.detectedStack,
                    fileCount = count,
                    totalSizeBytes = bytes,
                    iconColorHex = WebAppColors.colorForSeed(analysis.suggestedName)
                )
            }

            WebAppSourceType.LOCAL_VITE_SOURCE -> {
                val sourceDest = File(appRoot, "source")
                projectRoot.copyRecursively(sourceDest, overwrite = true)

                // Prepare built/ folder and pre-copy public/ static files if present
                val builtDir = File(appRoot, "built").apply { mkdirs() }
                val publicDir = File(sourceDest, "public")
                if (publicDir.isDirectory) {
                    publicDir.copyRecursively(builtDir, overwrite = true)
                }

                val (count, bytes) = countFilesAndBytes(sourceDest)
                WebAppItem(
                    id = appId,
                    name = analysis.suggestedName,
                    url = WebAppItem.virtualOriginFor(appId),
                    sourceType = WebAppSourceType.LOCAL_VITE_SOURCE,
                    localServeDir = "built",
                    localSourceDir = "source",
                    buildStatus = BuildStatus.NEEDS_BUILD,
                    detectedStack = analysis.detectedStack,
                    fileCount = count,
                    totalSizeBytes = bytes,
                    iconColorHex = WebAppColors.colorForSeed(analysis.suggestedName)
                )
            }

            WebAppSourceType.REMOTE_URL -> error("Unexpected remote type")
        }
    }

    private fun extractZipSafely(context: Context, uri: Uri, destDir: File) {
        val canonicalDest = destDir.canonicalPath + File.separator
        var totalBytes = 0L

        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zis ->
                val buffer = ByteArray(8192)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val entryName = entry.name.replace('\\', '/')
                    if (shouldSkipRelativePath(entryName)) {
                        zis.closeEntry()
                        continue
                    }

                    val outFile = File(destDir, entryName)
                    val canonicalOut = outFile.canonicalPath
                    if (!canonicalOut.startsWith(canonicalDest)) {
                        throw SecurityException("안전하지 않은 ZIP 경로가 감지되었습니다: $entryName")
                    }

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                totalBytes += read
                                if (totalBytes > MAX_EXTRACTED_BYTES) {
                                    error("압축 해제 크기가 150MB를 초과합니다.")
                                }
                                fos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
        } ?: error("ZIP 파일을 열 수 없습니다.")
    }

    private fun copyDocumentTree(
        context: Context,
        src: DocumentFile,
        destDir: File,
        onBytesCopied: (Long) -> Unit
    ) {
        destDir.mkdirs()
        for (child in src.listFiles()) {
            val name = child.name ?: continue
            if (name in SKIPPED_DIRECTORIES || name == ".DS_Store") continue
            if (child.isDirectory) {
                copyDocumentTree(context, child, File(destDir, name), onBytesCopied)
            } else if (child.isFile) {
                val outFile = File(destDir, name)
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val copied = input.copyTo(output)
                        onBytesCopied(copied)
                    }
                }
            }
        }
    }

    private fun shouldSkipRelativePath(path: String): Boolean {
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return true
        return segments.any { it in SKIPPED_DIRECTORIES || it == ".DS_Store" }
    }

    private fun countFilesAndBytes(dir: File): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) {
                count++
                bytes += file.length()
            }
        }
        return count to bytes
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
