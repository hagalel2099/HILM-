package com.nossouniverso.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

internal data class IconPackInstallMessages(
    val tempDirError: String = "Could not prepare temporary directory.",
    val openZipError: String = "Could not open the selected .zip file.",
    val invalidZipError: String = "Invalid or corrupted .zip file.",
    val tooManyFilesError: String = "The .zip pack contains too many files.",
    val invalidEntryError: String = "Invalid entry in the .zip file.",
    val maxSizeError: String = "The .zip file exceeds the 60 MB limit.",
    val noImagesError: String = "No PNG/WEBP images found inside the .zip file.",
    val invalidManifestError: String = "The manifest.json inside the .zip is corrupted or invalid.",
    val invalidImageError: String = "One or more PNG/WEBP images in the .zip are corrupted or have invalid dimensions.",
    val installFailedError: String = "Failed to safely replace pack; previous content was preserved."
)

internal data class IconPackInstallOutcome(
    val packId: String,
    val installDir: File,
    val iconCount: Int
)

internal object IconPackPackageValidator {

    const val MAX_ENTRY_COUNT = 600
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 60L * 1024L * 1024L
    const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024
    const val MAX_SINGLE_IMAGE_BYTES = 16 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION_PX = 2048

    fun sanitizeFolderId(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_')
            .take(40)
    }

    fun importIconPack(
        streamProvider: () -> InputStream?,
        importedRootDir: File,
        cacheExtractParentDir: File,
        displayName: String,
        autoManifestBuilder: (packId: String, title: String, fileNames: List<String>) -> JSONObject,
        messages: IconPackInstallMessages = IconPackInstallMessages(),
        imageValidator: (ByteArray, String) -> CoreSkinPackageValidator.ImageDimensions? =
            CoreSkinPackageValidator::decodeAndCheckImageDimensions,
        fileCopier: (File, File) -> Unit = { src, dst -> src.copyTo(dst, overwrite = true) },
        swapOps: CoreSkinPackageValidator.DirectorySwapOps = CoreSkinPackageValidator.DirectorySwapOps()
    ): Result<IconPackInstallOutcome> {
        if (!cacheExtractParentDir.exists() && !cacheExtractParentDir.mkdirs()) {
            return Result.failure(IllegalStateException(messages.tempDirError))
        }
        val tempDir = File(
            cacheExtractParentDir,
            "icon_pack_import_${System.currentTimeMillis()}_${System.nanoTime()}"
        )
        var stagingDir: File? = null

        return try {
            if (!tempDir.mkdirs()) {
                return Result.failure(IllegalStateException(messages.tempDirError))
            }

            val extractedImages = mutableListOf<File>()
            val seenEntryPaths = HashSet<String>()
            var manifestFile: File? = null
            var totalBytes = 0L
            var entryCount = 0

            val rawStream = streamProvider()
                ?: return Result.failure(IllegalArgumentException(messages.openZipError))

            rawStream.use { input ->
                val buffered = input as? BufferedInputStream ?: BufferedInputStream(input)
                if (!CoreSkinPackageValidator.hasZipMagicHeader(buffered)) {
                    return Result.failure(IllegalArgumentException(messages.invalidZipError))
                }
                ZipInputStream(buffered).use { zip ->
                    var entry = zip.nextEntry
                    val buffer = ByteArray(8192)
                    while (entry != null) {
                        entryCount++
                        if (entryCount > MAX_ENTRY_COUNT) {
                            return Result.failure(IllegalArgumentException(messages.tooManyFilesError))
                        }

                        val rawName = entry.name
                        if (rawName.contains('\u0000') || rawName.contains("..")) {
                            return Result.failure(SecurityException(messages.invalidEntryError))
                        }

                        val entryName = rawName.replace('\\', '/').trimStart('/')
                        if (!entry.isDirectory && entryName.isNotEmpty() && !entryName.startsWith("__MACOSX/")) {
                            val segments = entryName.split('/')
                            if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
                                return Result.failure(SecurityException(messages.invalidEntryError))
                            }
                            if (!seenEntryPaths.add(entryName)) {
                                return Result.failure(IllegalArgumentException(messages.invalidEntryError))
                            }

                            val outFile = File(tempDir, entryName)
                            val canonicalTemp = tempDir.canonicalPath
                            val canonicalOut = outFile.canonicalPath
                            if (!canonicalOut.startsWith("$canonicalTemp${File.separator}")) {
                                return Result.failure(SecurityException(messages.invalidEntryError))
                            }

                            val lower = outFile.name.lowercase(Locale.US)
                            val isManifest = lower == "manifest.json"
                            val isImage = lower.endsWith(".png") || lower.endsWith(".webp")

                            if (isManifest || isImage) {
                                outFile.parentFile?.mkdirs()
                                var entryBytes = 0L
                                val maxEntryBytes = if (isManifest) MAX_MANIFEST_BYTES else MAX_SINGLE_IMAGE_BYTES
                                outFile.outputStream().use { fos ->
                                    var read = zip.read(buffer)
                                    while (read != -1) {
                                        totalBytes += read
                                        entryBytes += read
                                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES || entryBytes > maxEntryBytes) {
                                            return Result.failure(IllegalArgumentException(messages.maxSizeError))
                                        }
                                        fos.write(buffer, 0, read)
                                        read = zip.read(buffer)
                                    }
                                }
                                if (isManifest) {
                                    if (manifestFile == null ||
                                        outFile.relativeTo(tempDir).path.length < manifestFile!!.relativeTo(tempDir).path.length
                                    ) {
                                        manifestFile = outFile
                                    }
                                } else {
                                    extractedImages.add(outFile)
                                }
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }

            if (extractedImages.isEmpty()) {
                return Result.failure(IllegalArgumentException(messages.noImagesError))
            }

            // 1. Validate manifest.json strictly if present in the ZIP
            val parsedManifestJson: JSONObject? = manifestFile?.let { file ->
                try {
                    if (file.length() > MAX_MANIFEST_BYTES) {
                        return Result.failure(IllegalArgumentException(messages.invalidManifestError))
                    }
                    JSONObject(file.readText(Charsets.UTF_8))
                } catch (_: Exception) {
                    return Result.failure(IllegalArgumentException(messages.invalidManifestError))
                }
            }

            if (parsedManifestJson != null && parsedManifestJson.has("icons")) {
                val iconsArr = parsedManifestJson.optJSONArray("icons")
                    ?: return Result.failure(IllegalArgumentException(messages.invalidManifestError))
                if (iconsArr.length() == 0) {
                    return Result.failure(IllegalArgumentException(messages.invalidManifestError))
                }
            }

            // 2. Validate PNG/WebP header, bounds, and decodability of EVERY image before staging
            for (imgFile in extractedImages) {
                val imgBytes = try {
                    if (imgFile.length() <= 0L || imgFile.length() > MAX_SINGLE_IMAGE_BYTES) {
                        return Result.failure(IllegalArgumentException(messages.invalidImageError))
                    }
                    imgFile.readBytes()
                } catch (_: Exception) {
                    return Result.failure(IllegalArgumentException(messages.invalidImageError))
                }
                val dims = imageValidator(imgBytes, imgFile.name)
                    ?: return Result.failure(IllegalArgumentException(messages.invalidImageError))
                if (dims.width !in 1..MAX_IMAGE_DIMENSION_PX || dims.height !in 1..MAX_IMAGE_DIMENSION_PX) {
                    return Result.failure(IllegalArgumentException(messages.invalidImageError))
                }
            }

            val baseTitle = parsedManifestJson?.optString("title")?.takeIf { it.isNotBlank() }
                ?: parsedManifestJson?.optString("name")?.takeIf { it.isNotBlank() }
                ?: displayName.ifBlank { "Imported Pack" }

            val rawId = parsedManifestJson?.optString("id")?.takeIf { it.isNotBlank() }
                ?: sanitizeFolderId(baseTitle)
            val cleanId = sanitizeFolderId(rawId).ifBlank { "pack_${System.currentTimeMillis()}" }

            if (!importedRootDir.exists() && !importedRootDir.mkdirs()) {
                return Result.failure(IllegalStateException(messages.tempDirError))
            }

            // 3. Assemble complete package into sibling staging directory (never touching packDir yet)
            val stage = File(importedRootDir, ".staging_${cleanId}_${System.nanoTime()}")
            stagingDir = stage
            val iconsDestDir = File(stage, "icons")
            if (!iconsDestDir.mkdirs()) {
                return Result.failure(IllegalStateException(messages.tempDirError))
            }

            val copiedFileNames = mutableSetOf<String>()
            extractedImages.sortedBy { it.name.lowercase(Locale.US) }.forEach { imgFile ->
                val destName = imgFile.name
                val finalName = if (copiedFileNames.add(destName)) {
                    destName
                } else {
                    "${imgFile.parentFile?.name ?: "icon"}_$destName"
                }
                fileCopier(imgFile, File(iconsDestDir, finalName))
            }

            val finalManifest: JSONObject = if (parsedManifestJson != null && parsedManifestJson.optJSONArray("icons") != null) {
                val iconsArr = parsedManifestJson.getJSONArray("icons")
                var validIconEntries = 0
                for (i in 0 until iconsArr.length()) {
                    val obj = iconsArr.optJSONObject(i) ?: continue
                    val refFile = obj.optString("file").substringAfterLast('/')
                    if (refFile.isNotBlank() && copiedFileNames.contains(refFile)) {
                        validIconEntries++
                    }
                }
                if (validIconEntries == 0) {
                    return Result.failure(IllegalArgumentException(messages.invalidManifestError))
                }
                parsedManifestJson.apply {
                    put("id", cleanId)
                    if (!has("title") && has("name")) {
                        put("title", optString("name"))
                    }
                    if (!has("fallbackStyle")) {
                        put("fallbackStyle", "titanium_liquid")
                    }
                }
            } else {
                autoManifestBuilder(cleanId, baseTitle, copiedFileNames.sorted())
            }

            val stagedManifestFile = File(stage, "manifest.json")
            stagedManifestFile.writeText(finalManifest.toString(2), Charsets.UTF_8)
            val verifiedStagedCount = verifyInstalledPackDirectory(stage, messages)
                .getOrElse { return Result.failure(it) }

            // 4. Atomic backup + swap + post-install verification + rollback on failure
            val packDir = File(importedRootDir, cleanId)
            CoreSkinPackageValidator.replaceDirectoryAtomically(
                stagingDir = stage,
                destinationDir = packDir,
                swapOps = swapOps,
                verifyDestination = { installedDir ->
                    verifyInstalledPackDirectory(installedDir, messages).map { }
                }
            ).getOrElse { err ->
                return Result.failure(
                    if (err is IllegalStateException || err is IllegalArgumentException) err
                    else IllegalStateException(messages.installFailedError, err)
                )
            }

            Result.success(
                IconPackInstallOutcome(
                    packId = cleanId,
                    installDir = packDir,
                    iconCount = verifiedStagedCount
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempDir.deleteRecursively()
            stagingDir?.let { stage ->
                if (stage.exists()) {
                    runCatching { swapOps.deleteDir(stage) }
                }
            }
        }
    }

    internal fun verifyInstalledPackDirectory(
        packDir: File,
        messages: IconPackInstallMessages = IconPackInstallMessages()
    ): Result<Int> {
        val manifestFile = File(packDir, "manifest.json")
        if (!manifestFile.exists() || !manifestFile.isFile) {
            return Result.failure(IllegalArgumentException(messages.invalidManifestError))
        }
        val iconsDir = File(packDir, "icons")
        if (!iconsDir.exists() || !iconsDir.isDirectory) {
            return Result.failure(IllegalArgumentException(messages.noImagesError))
        }
        val json = try {
            JSONObject(manifestFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException(messages.invalidManifestError))
        }
        val iconsArr: JSONArray = json.optJSONArray("icons")
            ?: return Result.failure(IllegalArgumentException(messages.invalidManifestError))
        if (iconsArr.length() == 0) {
            return Result.failure(IllegalArgumentException(messages.invalidManifestError))
        }
        val existingFiles = iconsDir.listFiles()?.filter { it.isFile }?.map { it.name }?.toSet().orEmpty()
        var resolvedCount = 0
        for (i in 0 until iconsArr.length()) {
            val item = iconsArr.optJSONObject(i) ?: continue
            val fileName = item.optString("file").substringAfterLast('/')
            if (fileName.isNotBlank() && fileName in existingFiles) {
                resolvedCount++
            }
        }
        if (resolvedCount == 0) {
            return Result.failure(IllegalArgumentException(messages.noImagesError))
        }
        return Result.success(resolvedCount)
    }
}
