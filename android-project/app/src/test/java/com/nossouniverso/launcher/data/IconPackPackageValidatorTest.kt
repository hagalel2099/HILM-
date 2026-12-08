package com.nossouniverso.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class IconPackPackageValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakePngBytes(width: Int = 64, height: Int = 64, marker: Byte = 0): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x0D))
        out.write("IHDR".toByteArray(Charsets.US_ASCII))
        out.write(ByteBuffer.allocate(4).putInt(width).array())
        out.write(ByteBuffer.allocate(4).putInt(height).array())
        out.write(byteArrayOf(8, 6, 0, 0, marker))
        return out.toByteArray()
    }

    private fun fakeWebpVp8lBytes(width: Int = 64, height: Int = 64): ByteArray {
        val wMinus1 = width - 1
        val hMinus1 = height - 1
        val b0 = (wMinus1 and 0xFF).toByte()
        val b1 = (((wMinus1 ushr 8) and 0x3F) or ((hMinus1 and 0x03) shl 6)).toByte()
        val b2 = ((hMinus1 ushr 2) and 0xFF).toByte()
        val b3 = ((hMinus1 ushr 10) and 0x0F).toByte()
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(22, 0, 0, 0))
        out.write("WEBP".toByteArray(Charsets.US_ASCII))
        out.write("VP8L".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(10, 0, 0, 0))
        out.write(0x2F)
        out.write(byteArrayOf(b0, b1, b2, b3))
        out.write(byteArrayOf(0, 0, 0, 0, 0))
        return out.toByteArray()
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun defaultAutoManifestBuilder(
        packId: String,
        title: String,
        fileNames: List<String>
    ): JSONObject {
        val iconsArr = JSONArray()
        fileNames.forEach { fileName ->
            iconsArr.put(
                JSONObject().apply {
                    put("key", fileName.substringBeforeLast('.'))
                    put("label", fileName.substringBeforeLast('.'))
                    put("file", fileName)
                }
            )
        }
        return JSONObject().apply {
            put("id", packId)
            put("title", title)
            put("version", "1.0.0")
            put("fallbackStyle", "titanium_liquid")
            put("icons", iconsArr)
        }
    }

    private fun validManifestJson(
        packId: String = "neon_cyber",
        title: String = "Neon Cyber Pack",
        version: String = "1.0.0",
        files: List<String> = listOf("icons/camera.png", "icons/music.webp")
    ): String {
        val iconsArr = JSONArray()
        files.forEach { path ->
            val name = path.substringAfterLast('/')
            iconsArr.put(
                JSONObject().apply {
                    put("key", name.substringBeforeLast('.'))
                    put("label", name.substringBeforeLast('.'))
                    put("file", path)
                }
            )
        }
        return JSONObject().apply {
            put("id", packId)
            put("title", title)
            put("author", "IRIUNAYA")
            put("version", version)
            put("icons", iconsArr)
        }.toString(2)
    }

    private fun importZip(
        zipBytes: ByteArray,
        importedRootDir: File,
        cacheDir: File,
        displayName: String = "Pack",
        fileCopier: (File, File) -> Unit = { src, dst -> src.copyTo(dst, overwrite = true) },
        swapOps: CoreSkinPackageValidator.DirectorySwapOps = CoreSkinPackageValidator.DirectorySwapOps()
    ): Result<IconPackInstallOutcome> {
        return IconPackPackageValidator.importIconPack(
            streamProvider = { ByteArrayInputStream(zipBytes) },
            importedRootDir = importedRootDir,
            cacheExtractParentDir = cacheDir,
            displayName = displayName,
            autoManifestBuilder = ::defaultAutoManifestBuilder,
            fileCopier = fileCopier,
            swapOps = swapOps
        )
    }

    @Test
    fun importsValidNewZipPackWithPngAndWebp() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")
        val cameraBytes = fakePngBytes(128, 128, marker = 1)
        val musicBytes = fakeWebpVp8lBytes(128, 128)
        val zipBytes = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson().toByteArray(Charsets.UTF_8),
                "icons/camera.png" to cameraBytes,
                "icons/music.webp" to musicBytes
            )
        )

        val result = importZip(zipBytes, importedRoot, cacheDir)
        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()
        assertEquals("neon_cyber", outcome.packId)
        assertEquals(2, outcome.iconCount)
        assertTrue(File(outcome.installDir, "manifest.json").isFile)
        assertTrue(File(outcome.installDir, "icons/camera.png").isFile)
        assertTrue(File(outcome.installDir, "icons/music.webp").isFile)

        val leftoverTemp = importedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".staging_") || it.name.startsWith(".backup_")
        }
        assertTrue(leftoverTemp.isEmpty())
    }

    @Test
    fun updatesExistingInstalledPackAndCleansBackupAfterConfirmation() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val v1Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "1.0.0",
                    files = listOf("icons/old_icon.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/old_icon.png" to fakePngBytes(96, 96, marker = 10)
            )
        )
        assertTrue(importZip(v1Zip, importedRoot, cacheDir).isSuccess)

        val v2Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/new_icon.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/new_icon.png" to fakePngBytes(128, 128, marker = 20)
            )
        )
        val v2Result = importZip(v2Zip, importedRoot, cacheDir)
        assertTrue(v2Result.isSuccess)

        val installDir = v2Result.getOrThrow().installDir
        assertFalse(File(installDir, "icons/old_icon.png").exists())
        assertTrue(File(installDir, "icons/new_icon.png").isFile)
        val manifest = JSONObject(File(installDir, "manifest.json").readText(Charsets.UTF_8))
        assertEquals("2.0.0", manifest.getString("version"))

        val leftoverTemp = importedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".staging_") || it.name.startsWith(".backup_")
        }
        assertTrue(leftoverTemp.isEmpty())
    }

    @Test
    fun rejectsCorruptedArchiveOrMalformedManifestWithoutTouchingExistingPack() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val v1Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "1.0.0",
                    files = listOf("icons/phone.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/phone.png" to fakePngBytes(64, 64, marker = 7)
            )
        )
        val installDir = importZip(v1Zip, importedRoot, cacheDir).getOrThrow().installDir

        // 1) Non-ZIP bytes
        val garbageResult = importZip(
            "CORRUPT_ZIP_PAYLOAD".toByteArray(Charsets.UTF_8),
            importedRoot,
            cacheDir
        )
        assertTrue(garbageResult.isFailure)

        // 2) Valid ZIP with corrupted manifest.json
        val brokenManifestZip = buildZipBytes(
            mapOf(
                "manifest.json" to "{ invalid json".toByteArray(Charsets.UTF_8),
                "icons/phone.png" to fakePngBytes(64, 64, marker = 99)
            )
        )
        assertTrue(importZip(brokenManifestZip, importedRoot, cacheDir).isFailure)

        // 3) Manifest referencing nonexistent icon file
        val missingRefZip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/missing.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/other.png" to fakePngBytes(64, 64, marker = 88)
            )
        )
        assertTrue(importZip(missingRefZip, importedRoot, cacheDir).isFailure)

        // Original v1 pack must remain completely intact
        assertEquals(7.toByte(), File(installDir, "icons/phone.png").readBytes().last())
        val manifest = JSONObject(File(installDir, "manifest.json").readText(Charsets.UTF_8))
        assertEquals("1.0.0", manifest.getString("version"))
    }

    @Test
    fun rejectsCorruptedOrOversizedImagesAndPreservesExistingPack() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val v1Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "1.0.0",
                    files = listOf("icons/phone.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/phone.png" to fakePngBytes(64, 64, marker = 3)
            )
        )
        val installDir = importZip(v1Zip, importedRoot, cacheDir).getOrThrow().installDir

        // 1) Corrupted PNG header
        val badPngZip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/phone.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/phone.png" to "NOT_A_PNG".toByteArray(Charsets.UTF_8)
            )
        )
        assertTrue(importZip(badPngZip, importedRoot, cacheDir).isFailure)

        // 2) Corrupted WebP header
        val badWebpZip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/music.webp")
                ).toByteArray(Charsets.UTF_8),
                "icons/music.webp" to "RIFF0000NOTWEBP".toByteArray(Charsets.UTF_8)
            )
        )
        assertTrue(importZip(badWebpZip, importedRoot, cacheDir).isFailure)

        // 3) Image exceeding MAX_IMAGE_DIMENSION_PX (2048px)
        val oversizedZip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/phone.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/phone.png" to fakePngBytes(4096, 4096)
            )
        )
        assertTrue(importZip(oversizedZip, importedRoot, cacheDir).isFailure)

        assertEquals(3.toByte(), File(installDir, "icons/phone.png").readBytes().last())
        assertEquals("1.0.0", JSONObject(File(installDir, "manifest.json").readText()).getString("version"))
    }

    @Test
    fun rejectsZipSlipAndExceedingEntryCountLimit() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val zipSlipBytes = buildZipBytes(
            mapOf(
                "../evil.png" to fakePngBytes(64, 64),
                "icons/ok.png" to fakePngBytes(64, 64)
            )
        )
        assertTrue(importZip(zipSlipBytes, importedRoot, cacheDir, displayName = "ZipSlip").isFailure)
        assertFalse(File(importedRoot, "zipslip").exists())

        val tooManyEntries = LinkedHashMap<String, ByteArray>()
        val samplePng = fakePngBytes(32, 32)
        for (i in 0..IconPackPackageValidator.MAX_ENTRY_COUNT) {
            tooManyEntries["icons/icon_$i.png"] = samplePng
        }
        val limitZipBytes = buildZipBytes(tooManyEntries)
        assertTrue(importZip(limitZipBytes, importedRoot, cacheDir, displayName = "TooMany").isFailure)
        assertFalse(File(importedRoot, "toomany").exists())
    }

    @Test
    fun failureDuringFileCopyPreservesExistingPackIntact() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val v1Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "1.0.0",
                    files = listOf("icons/a.png", "icons/b.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/a.png" to fakePngBytes(64, 64, marker = 12),
                "icons/b.png" to fakePngBytes(64, 64, marker = 13)
            )
        )
        val installDir = importZip(v1Zip, importedRoot, cacheDir).getOrThrow().installDir

        val v2Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/a.png", "icons/b.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/a.png" to fakePngBytes(64, 64, marker = 91),
                "icons/b.png" to fakePngBytes(64, 64, marker = 92)
            )
        )
        var copies = 0
        val failedCopyResult = importZip(
            zipBytes = v2Zip,
            importedRootDir = importedRoot,
            cacheDir = cacheDir,
            fileCopier = { src, dst ->
                copies++
                if (copies == 2) {
                    throw IOException("Simulated error while copying second icon into staging")
                }
                src.copyTo(dst, overwrite = true)
            }
        )
        assertTrue(failedCopyResult.isFailure)
        assertEquals(12.toByte(), File(installDir, "icons/a.png").readBytes().last())
        assertEquals(13.toByte(), File(installDir, "icons/b.png").readBytes().last())
        assertEquals("1.0.0", JSONObject(File(installDir, "manifest.json").readText()).getString("version"))

        val leftoverTemp = importedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".staging_") || it.name.startsWith(".backup_")
        }
        assertTrue(leftoverTemp.isEmpty())
    }

    @Test
    fun failureDuringDirectoryReplacementRollsBackPreviousIconPackAutomatically() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        val v1Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "1.0.0",
                    files = listOf("icons/camera.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/camera.png" to fakePngBytes(64, 64, marker = 41)
            )
        )
        val installDir = importZip(v1Zip, importedRoot, cacheDir).getOrThrow().installDir

        val v2Zip = buildZipBytes(
            mapOf(
                "manifest.json" to validManifestJson(
                    version = "2.0.0",
                    files = listOf("icons/camera.png")
                ).toByteArray(Charsets.UTF_8),
                "icons/camera.png" to fakePngBytes(128, 128, marker = 82)
            )
        )

        val failingSwapOps = CoreSkinPackageValidator.DirectorySwapOps(
            moveDir = { src, dst ->
                if (src.name.startsWith(".staging_") && dst == installDir) {
                    false
                } else {
                    src.renameTo(dst)
                }
            },
            copyDir = { src, dst ->
                if (src.name.startsWith(".staging_") && dst == installDir) {
                    dst.mkdirs()
                    File(dst, "half_installed.png").writeText("corrupt")
                    throw IOException("Simulated error while replacing icon pack directory")
                }
                src.copyRecursively(dst, overwrite = true)
            }
        )

        val failedSwapResult = importZip(
            zipBytes = v2Zip,
            importedRootDir = importedRoot,
            cacheDir = cacheDir,
            swapOps = failingSwapOps
        )
        assertTrue(failedSwapResult.isFailure)

        assertFalse(File(installDir, "half_installed.png").exists())
        assertEquals(41.toByte(), File(installDir, "icons/camera.png").readBytes().last())
        assertEquals("1.0.0", JSONObject(File(installDir, "manifest.json").readText()).getString("version"))

        val leftoverTemp = importedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".staging_") || it.name.startsWith(".backup_")
        }
        assertTrue(leftoverTemp.isEmpty())
    }

    @Test
    fun legacyCompatiblePacksWithoutManifestOrWithMetadataOnlyManifestImportCleanly() {
        val importedRoot = File(tempFolder.root, "imported_icon_packs")
        val cacheDir = File(tempFolder.root, "cache")

        // 1) ZIP without manifest.json (plain icon folder + __MACOSX noise)
        val noManifestZip = buildZipBytes(
            mapOf(
                "__MACOSX/._camera.png" to byteArrayOf(1, 2, 3),
                "camera.png" to fakePngBytes(96, 96),
                "nested/gallery.webp" to fakeWebpVp8lBytes(96, 96)
            )
        )
        val legacyRes1 = importZip(
            zipBytes = noManifestZip,
            importedRootDir = importedRoot,
            cacheDir = cacheDir,
            displayName = "Legacy Raw Icons"
        )
        assertTrue(legacyRes1.isSuccess)
        val out1 = legacyRes1.getOrThrow()
        assertEquals("legacy_raw_icons", out1.packId)
        assertEquals(2, out1.iconCount)
        assertTrue(File(out1.installDir, "icons/camera.png").isFile)
        assertTrue(File(out1.installDir, "icons/gallery.webp").isFile)

        // 2) ZIP with metadata-only manifest.json (no "icons" array)
        val metaOnlyManifest = JSONObject().apply {
            put("id", "retro_pack")
            put("title", "Retro Pack")
            put("author", "Community")
        }.toString()
        val metaOnlyZip = buildZipBytes(
            mapOf(
                "manifest.json" to metaOnlyManifest.toByteArray(Charsets.UTF_8),
                "settings.png" to fakePngBytes(64, 64)
            )
        )
        val legacyRes2 = importZip(
            zipBytes = metaOnlyZip,
            importedRootDir = importedRoot,
            cacheDir = cacheDir,
            displayName = "Ignored Name"
        )
        assertTrue(legacyRes2.isSuccess)
        val out2 = legacyRes2.getOrThrow()
        assertEquals("retro_pack", out2.packId)
        assertEquals(1, out2.iconCount)
        val generatedManifest = JSONObject(File(out2.installDir, "manifest.json").readText(Charsets.UTF_8))
        assertEquals("Retro Pack", generatedManifest.getString("title"))
        assertEquals(1, generatedManifest.getJSONArray("icons").length())
    }
}
