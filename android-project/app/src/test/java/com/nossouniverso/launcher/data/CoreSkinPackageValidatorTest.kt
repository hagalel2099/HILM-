package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.model.CoreBodyConfig
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.SphereBodyConfig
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

class CoreSkinPackageValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakePngBytes(width: Int = 64, height: Int = 64, extraMarker: Byte = 0): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x0D))
        out.write("IHDR".toByteArray(Charsets.US_ASCII))
        out.write(ByteBuffer.allocate(4).putInt(width).array())
        out.write(ByteBuffer.allocate(4).putInt(height).array())
        out.write(byteArrayOf(8, 6, 0, 0, extraMarker))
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

    private fun sampleManifestJson(
        coverDigest: String,
        bodyDigest: String,
        geometryType: String = CoreSkinCompatibility.GEOMETRY_SPHERE_V1,
        minApiLevel: Int = 23,
        maxHilmVersionCode: Int? = null,
        allowsHudHarmonize: Boolean = true,
        version: String = "1.0.0",
        versionCode: Int = 1,
        primaryColor: String = "#F59E0B"
    ): String {
        val maxVerValue = maxHilmVersionCode?.toString() ?: "null"
        return """
            {
              "schemaVersion": 1,
              "skinId": "test_reactor",
              "name": "Test Reactor",
              "description": "External unit test package",
              "author": "Test Studio",
              "version": "$version",
              "versionCode": $versionCode,
              "compatibility": {
                "minHilmVersionCode": 1,
                "maxHilmVersionCode": $maxVerValue,
                "minApiLevel": $minApiLevel,
                "geometryType": "$geometryType"
              },
              "commerce": {
                "tier": "commercial",
                "sku": "test_reactor_sku",
                "priceLabel": "R$ 9,90"
              },
              "preview": {
                "coverImage": "preview/cover.png"
              },
              "integrity": {
                "algorithm": "SHA-256",
                "files": {
                  "preview/cover.png": "$coverDigest",
                  "assets/body_texture.png": "$bodyDigest"
                }
              },
              "visual": {
                "allowsHudHarmonize": $allowsHudHarmonize,
                "material": {
                  "finish": "metallic_titanium",
                  "bodyTexture": "assets/body_texture.png"
                },
                "colors": {
                  "primary": "$primaryColor",
                  "secondary": "#FDE047"
                },
                "orbs": [
                  { "periodMs": 4800, "eccentricity": 0.12, "midColor": "#FDE047" },
                  { "periodMs": 6200, "eccentricity": 0.14, "midColor": "#FB923C" },
                  { "periodMs": 7600, "eccentricity": 0.12, "midColor": "#FBBF24" }
                ]
              }
            }
        """.trimIndent()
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

    private fun buildValidSkinArchive(
        version: String = "1.0.0",
        versionCode: Int = 1,
        primaryColor: String = "#F59E0B",
        marker: Byte = 0
    ): ByteArray {
        val cover = fakePngBytes(128, 128, extraMarker = marker)
        val body = fakePngBytes(128, 128, extraMarker = marker)
        val manifestStr = sampleManifestJson(
            coverDigest = CoreSkinPackageValidator.computeSha256Hex(cover),
            bodyDigest = CoreSkinPackageValidator.computeSha256Hex(body),
            version = version,
            versionCode = versionCode,
            primaryColor = primaryColor
        )
        return buildZipBytes(
            mapOf(
                "manifest.json" to manifestStr.toByteArray(Charsets.UTF_8),
                "preview/cover.png" to cover,
                "assets/body_texture.png" to body
            )
        )
    }

    @Test
    fun validExternalPackageExtractsAndLoadsSpecCorrectly() {
        val cover = fakePngBytes(128, 128)
        val body = fakePngBytes(128, 128)
        val manifestStr = sampleManifestJson(
            coverDigest = CoreSkinPackageValidator.computeSha256Hex(cover),
            bodyDigest = CoreSkinPackageValidator.computeSha256Hex(body)
        )
        val zipBytes = buildZipBytes(
            mapOf(
                "manifest.json" to manifestStr.toByteArray(Charsets.UTF_8),
                "preview/cover.png" to cover,
                "assets/body_texture.png" to body
            )
        )

        val destDir = File(tempFolder.root, "installed/test_reactor")
        val result = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(zipBytes) },
            destinationDir = destDir,
            appVersionCode = 3,
            sdkInt = 33
        )
        assertTrue(result.isSuccess)
        val manifest = result.getOrThrow()
        assertEquals("test_reactor", manifest.skinId)
        assertTrue(File(destDir, "preview/cover.png").exists())

        val loaded = CoreSkinSpecLoader.loadFromDirectory(
            packageDir = destDir,
            manifest = manifest,
            localizedTitle = "Test Reactor",
            decodeBitmaps = false
        )
        assertTrue(loaded.isSuccess)
        val spec = loaded.getOrThrow()
        assertEquals(CoreBodyMode.SKIN_PACKAGE, spec.bodyMode)
        assertEquals(CoreSkinCompatibility.GEOMETRY_SPHERE_V1, spec.geometryType)
        assertEquals(CoreRendererIds.SPHERE_PACKAGE, spec.resolveRendererId())
        assertTrue(spec.usesOrbitalSystem)
        assertTrue(spec.bodyConfig is SphereBodyConfig)
        val sphereBody = spec.sphereBodyOrDefault()
        assertEquals(CoreMaterialFinish.METALLIC_TITANIUM, sphereBody.materialFinish)
        assertEquals(3, spec.orbs.size)
        assertEquals(0xFFF59E0B.toInt(), spec.primaryColor)
    }

    @Test
    fun rejectsZipSlipAndDisallowedPaths() {
        val cover = fakePngBytes()
        val body = fakePngBytes()
        val manifestStr = sampleManifestJson(
            coverDigest = CoreSkinPackageValidator.computeSha256Hex(cover),
            bodyDigest = CoreSkinPackageValidator.computeSha256Hex(body)
        )
        val zipBytes = buildZipBytes(
            mapOf(
                "manifest.json" to manifestStr.toByteArray(Charsets.UTF_8),
                "preview/cover.png" to cover,
                "assets/body_texture.png" to body,
                "../outside_evil.png" to cover
            )
        )
        val destDir = File(tempFolder.root, "installed/zipslip")
        val res = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(zipBytes) },
            destinationDir = destDir,
            appVersionCode = 3,
            sdkInt = 33
        )
        assertTrue(res.isFailure)
        assertFalse(destDir.exists())
    }

    @Test
    fun rejectsTamperedAssetChecksum() {
        val cover = fakePngBytes()
        val body = fakePngBytes()
        val manifestStr = sampleManifestJson(
            coverDigest = CoreSkinPackageValidator.computeSha256Hex(cover),
            bodyDigest = "0".repeat(64)
        )
        val zipBytes = buildZipBytes(
            mapOf(
                "manifest.json" to manifestStr.toByteArray(Charsets.UTF_8),
                "preview/cover.png" to cover,
                "assets/body_texture.png" to body
            )
        )
        val destDir = File(tempFolder.root, "installed/tampered")
        val res = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(zipBytes) },
            destinationDir = destDir,
            appVersionCode = 3,
            sdkInt = 33
        )
        assertTrue(res.isFailure)
        assertFalse(destDir.exists())
    }

    @Test
    fun rejectsIncompatibleGeometryOrVersion() {
        val cover = fakePngBytes()
        val body = fakePngBytes()
        val coverSha = CoreSkinPackageValidator.computeSha256Hex(cover)
        val bodySha = CoreSkinPackageValidator.computeSha256Hex(body)

        val badGeom = sampleManifestJson(coverSha, bodySha, geometryType = "polyhedron_v2")
        assertTrue(
            CoreSkinPackageValidator.validateAndParseManifest(badGeom, appVersionCode = 3, sdkInt = 33).isFailure
        )

        val oldHost = sampleManifestJson(coverSha, bodySha, maxHilmVersionCode = 2)
        assertTrue(
            CoreSkinPackageValidator.validateAndParseManifest(oldHost, appVersionCode = 5, sdkInt = 33).isFailure
        )

        val highApi = sampleManifestJson(coverSha, bodySha, minApiLevel = 34)
        assertTrue(
            CoreSkinPackageValidator.validateAndParseManifest(highApi, appVersionCode = 3, sdkInt = 33).isFailure
        )
    }

    @Test
    fun hudHarmonizerRecolorsPackageSpecWhilePreservingOrbitsAndGuard() {
        val spec = CoreSkinDefaults.classicDefaultSpec().copy(
            skinId = "reator_solar",
            bodyMode = CoreBodyMode.SKIN_PACKAGE,
            allowsHudHarmonize = true
        )
        val customPri = 0xFF00E5FF.toInt()
        val customSec = 0xFF8B5CF6.toInt()

        val harmonized = CoreSkinColorHarmonizer.harmonizeWithHud(
            spec = spec,
            hudPrimaryColor = customPri,
            hudSecondaryColor = customSec,
            glowIntensityPercent = 80
        )
        assertEquals(customPri, harmonized.primaryColor)
        assertEquals(customSec, harmonized.secondaryColor)
        assertEquals(customPri, harmonized.orbs[0].midColor)
        assertEquals(customSec, harmonized.orbs[1].midColor)
        assertEquals(spec.orbs[0].periodMs, harmonized.orbs[0].periodMs, 0.001f)

        val lockedSpec = spec.copy(allowsHudHarmonize = false)
        assertEquals(
            lockedSpec,
            CoreSkinColorHarmonizer.harmonizeWithHud(lockedSpec, customPri, customSec, 80)
        )
    }

    @Test
    fun unsupportedGeometryIsSafelyClassifiedAndBlockedFromLoading() {
        val cover = fakePngBytes()
        val body = fakePngBytes()
        val coverSha = CoreSkinPackageValidator.computeSha256Hex(cover)
        val bodySha = CoreSkinPackageValidator.computeSha256Hex(body)
        val mascotManifestRaw = sampleManifestJson(coverSha, bodySha, geometryType = "mascot_v1")

        assertFalse(CoreSkinPackageValidator.isSupportedGeometryType("mascot_v1"))
        assertTrue(CoreSkinPackageValidator.isSupportedGeometryType(CoreSkinCompatibility.GEOMETRY_SPHERE_V1))

        assertTrue(
            CoreSkinPackageValidator.validateAndParseManifest(
                mascotManifestRaw,
                appVersionCode = 3,
                sdkInt = 33,
                enforceCompatibility = true
            ).isFailure
        )

        val catalogScanResult = CoreSkinPackageValidator.validateAndParseManifest(
            mascotManifestRaw,
            appVersionCode = 3,
            sdkInt = 33,
            enforceCompatibility = false
        )
        assertTrue(catalogScanResult.isSuccess)
        val manifest = catalogScanResult.getOrThrow()
        assertFalse(CoreSkinPackageValidator.checkCompatibility(manifest.compatibility, appVersionCode = 3, sdkInt = 33))
        assertEquals("mascot_v1", CoreRendererIds.defaultFor(CoreBodyMode.SKIN_PACKAGE, manifest.compatibility.geometryType))

        val loadResult = CoreSkinSpecLoader.loadFromDirectory(
            packageDir = tempFolder.root,
            manifest = manifest,
            localizedTitle = "Future Mascot",
            decodeBitmaps = false
        )
        assertTrue(loadResult.isFailure)
    }

    @Test
    fun nonOrbitalBodyConfigIsPreservedDuringHudHarmonization() {
        val mascotBody = object : CoreBodyConfig {
            override val geometryType: String = "mascot_v1"
            override val usesOrbitalSystem: Boolean = false
        }
        val mascotSpec = CoreSkinDefaults.classicDefaultSpec().copy(
            skinId = "future_mascot",
            bodyMode = CoreBodyMode.SKIN_PACKAGE,
            geometryType = "mascot_v1",
            rendererId = "mascot_v1",
            orbs = emptyList(),
            allowsHudHarmonize = true,
            bodyConfig = mascotBody
        )

        assertFalse(mascotSpec.usesOrbitalSystem)
        val harmonized = CoreSkinColorHarmonizer.harmonizeWithHud(
            spec = mascotSpec,
            hudPrimaryColor = 0xFF00E5FF.toInt(),
            hudSecondaryColor = 0xFF8B5CF6.toInt(),
            glowIntensityPercent = 80
        )
        assertFalse(harmonized.usesOrbitalSystem)
        assertTrue(harmonized.orbs.isEmpty())
        assertTrue(harmonized.bodyConfig === mascotBody)
    }

    @Test
    fun updatesExistingInstalledSkinAndRemovesBackupAfterSuccess() {
        val installedRoot = File(tempFolder.root, "installed_core_skins")
        val destDir = File(installedRoot, "test_reactor")

        val v1Bytes = buildValidSkinArchive(version = "1.0.0", versionCode = 1, primaryColor = "#F59E0B", marker = 1)
        val v1Result = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(v1Bytes) },
            destinationDir = destDir,
            appVersionCode = 5,
            sdkInt = 33
        )
        assertTrue(v1Result.isSuccess)
        assertEquals(1, v1Result.getOrThrow().versionCode)

        val v2Bytes = buildValidSkinArchive(version = "2.0.0", versionCode = 2, primaryColor = "#22D3EE", marker = 2)
        val v2Result = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(v2Bytes) },
            destinationDir = destDir,
            appVersionCode = 5,
            sdkInt = 33
        )
        assertTrue(v2Result.isSuccess)
        assertEquals(2, v2Result.getOrThrow().versionCode)

        val parsedManifest = CoreSkinPackageValidator.validateAndParseManifest(
            rawJson = File(destDir, "manifest.json").readText(Charsets.UTF_8),
            appVersionCode = 5,
            sdkInt = 33
        ).getOrThrow()
        assertEquals("2.0.0", parsedManifest.version)
        assertEquals(2, parsedManifest.versionCode)

        val bodyBytes = File(destDir, "assets/body_texture.png").readBytes()
        assertEquals(2.toByte(), bodyBytes.last())

        val leftoverTempDirs = installedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".backup_") || it.name.startsWith(".staging_")
        }
        assertTrue(leftoverTempDirs.isEmpty())
    }

    @Test
    fun corruptedArchiveAndMalformedManifestPreservePreviouslyInstalledSkin() {
        val installedRoot = File(tempFolder.root, "installed_corrupt_test")
        val destDir = File(installedRoot, "test_reactor")

        val v1Bytes = buildValidSkinArchive(version = "1.0.0", versionCode = 1, primaryColor = "#F59E0B", marker = 7)
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(v1Bytes) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isSuccess
        )

        val nonZip = "NOT_A_HSKIN_ARCHIVE".toByteArray(Charsets.UTF_8)
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(nonZip) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isFailure
        )

        val badManifestZip = buildZipBytes(
            mapOf(
                "manifest.json" to "{ corrupted json".toByteArray(Charsets.UTF_8),
                "preview/cover.png" to fakePngBytes(64, 64, extraMarker = 9)
            )
        )
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(badManifestZip) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isFailure
        )

        val preserved = CoreSkinPackageValidator.validateAndParseManifest(
            rawJson = File(destDir, "manifest.json").readText(Charsets.UTF_8),
            appVersionCode = 5,
            sdkInt = 33
        ).getOrThrow()
        assertEquals(1, preserved.versionCode)
        assertEquals(7.toByte(), File(destDir, "assets/body_texture.png").readBytes().last())
    }

    @Test
    fun invalidOrOversizedImagePreservesPreviouslyInstalledSkin() {
        val installedRoot = File(tempFolder.root, "installed_bad_image")
        val destDir = File(installedRoot, "test_reactor")

        val v1Bytes = buildValidSkinArchive(version = "1.0.0", versionCode = 1, marker = 5)
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(v1Bytes) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isSuccess
        )

        // 1) Corrupted PNG payload even with valid SHA-256
        val validCover = fakePngBytes(64, 64)
        val corruptBody = "CORRUPT_PNG_BYTES".toByteArray(Charsets.UTF_8)
        val corruptZip = buildZipBytes(
            mapOf(
                "manifest.json" to sampleManifestJson(
                    coverDigest = CoreSkinPackageValidator.computeSha256Hex(validCover),
                    bodyDigest = CoreSkinPackageValidator.computeSha256Hex(corruptBody),
                    versionCode = 2
                ).toByteArray(Charsets.UTF_8),
                "preview/cover.png" to validCover,
                "assets/body_texture.png" to corruptBody
            )
        )
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(corruptZip) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isFailure
        )

        // 2) Oversized (> 2048px) image dimensions with valid SHA-256
        val hugeBody = fakePngBytes(4096, 4096)
        val hugeZip = buildZipBytes(
            mapOf(
                "manifest.json" to sampleManifestJson(
                    coverDigest = CoreSkinPackageValidator.computeSha256Hex(validCover),
                    bodyDigest = CoreSkinPackageValidator.computeSha256Hex(hugeBody),
                    versionCode = 2
                ).toByteArray(Charsets.UTF_8),
                "preview/cover.png" to validCover,
                "assets/body_texture.png" to hugeBody
            )
        )
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(hugeZip) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isFailure
        )

        // Existing v1 installation must still be intact
        val preserved = CoreSkinPackageValidator.validateAndParseManifest(
            rawJson = File(destDir, "manifest.json").readText(Charsets.UTF_8),
            appVersionCode = 5,
            sdkInt = 33
        ).getOrThrow()
        assertEquals(1, preserved.versionCode)
        assertEquals(5.toByte(), File(destDir, "assets/body_texture.png").readBytes().last())
    }

    @Test
    fun failureDuringFileCopyLeavesExistingSkinUntouched() {
        val installedRoot = File(tempFolder.root, "installed_copy_fail")
        val destDir = File(installedRoot, "test_reactor")

        val v1Bytes = buildValidSkinArchive(version = "1.0.0", versionCode = 1, marker = 11)
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(v1Bytes) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isSuccess
        )

        val v2Bytes = buildValidSkinArchive(version = "2.0.0", versionCode = 2, marker = 22)
        var writes = 0
        val failedResult = CoreSkinPackageValidator.extractAndVerifyPackageInternal(
            streamProvider = { ByteArrayInputStream(v2Bytes) },
            destinationDir = destDir,
            appVersionCode = 5,
            sdkInt = 33,
            fileWriter = { file, bytes ->
                writes++
                if (writes >= 2) {
                    throw IOException("Simulated disk error while copying asset")
                }
                file.outputStream().use { it.write(bytes) }
            }
        )
        assertTrue(failedResult.isFailure)

        val preserved = CoreSkinPackageValidator.validateAndParseManifest(
            rawJson = File(destDir, "manifest.json").readText(Charsets.UTF_8),
            appVersionCode = 5,
            sdkInt = 33
        ).getOrThrow()
        assertEquals(1, preserved.versionCode)
        assertEquals(11.toByte(), File(destDir, "assets/body_texture.png").readBytes().last())

        val leftoverDirs = installedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".backup_") || it.name.startsWith(".staging_")
        }
        assertTrue(leftoverDirs.isEmpty())
    }

    @Test
    fun failureDuringDirectoryReplacementRollsBackPreviousSkinAutomatically() {
        val installedRoot = File(tempFolder.root, "installed_swap_rollback")
        val destDir = File(installedRoot, "test_reactor")

        val v1Bytes = buildValidSkinArchive(version = "1.0.0", versionCode = 1, marker = 31)
        assertTrue(
            CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { ByteArrayInputStream(v1Bytes) },
                destinationDir = destDir,
                appVersionCode = 5,
                sdkInt = 33
            ).isSuccess
        )

        val v2Bytes = buildValidSkinArchive(version = "2.0.0", versionCode = 2, marker = 42)
        val failingSwapOps = CoreSkinPackageValidator.DirectorySwapOps(
            moveDir = { src, dst ->
                if (src.name.startsWith(".staging_") && dst == destDir) {
                    false // Force fallback to copyDir during staging promotion
                } else {
                    src.renameTo(dst)
                }
            },
            copyDir = { src, dst ->
                if (src.name.startsWith(".staging_") && dst == destDir) {
                    // Simulate partial write before failing replacement
                    dst.mkdirs()
                    File(dst, "partial_corrupt.tmp").writeText("broken")
                    throw IOException("Simulated I/O failure during directory replacement")
                }
                src.copyRecursively(dst, overwrite = true)
            }
        )

        val failedResult = CoreSkinPackageValidator.extractAndVerifyPackageInternal(
            streamProvider = { ByteArrayInputStream(v2Bytes) },
            destinationDir = destDir,
            appVersionCode = 5,
            sdkInt = 33,
            swapOps = failingSwapOps
        )
        assertTrue(failedResult.isFailure)

        // Automatic rollback must restore v1 intact and remove partial/backup/staging artifacts
        assertFalse(File(destDir, "partial_corrupt.tmp").exists())
        val restored = CoreSkinPackageValidator.validateAndParseManifest(
            rawJson = File(destDir, "manifest.json").readText(Charsets.UTF_8),
            appVersionCode = 5,
            sdkInt = 33
        ).getOrThrow()
        assertEquals(1, restored.versionCode)
        assertEquals(31.toByte(), File(destDir, "assets/body_texture.png").readBytes().last())

        val leftoverDirs = installedRoot.listFiles().orEmpty().filter {
            it.name.startsWith(".backup_") || it.name.startsWith(".staging_")
        }
        assertTrue(leftoverDirs.isEmpty())
    }

    @Test
    fun postSwapVerificationFailureRollsBackPreviousSkin() {
        val root = File(tempFolder.root, "post_verify_rollback")
        val destDir = File(root, "skin_target").apply { mkdirs() }
        File(destDir, "marker.txt").writeText("v1_original")

        val stagingDir = File(root, ".staging_skin_target").apply { mkdirs() }
        File(stagingDir, "marker.txt").writeText("v2_broken")

        val res = CoreSkinPackageValidator.replaceDirectoryAtomically(
            stagingDir = stagingDir,
            destinationDir = destDir,
            verifyDestination = { Result.failure(IllegalStateException("Simulated verification failure")) }
        )
        assertTrue(res.isFailure)
        assertEquals("v1_original", File(destDir, "marker.txt").readText())
        assertFalse(stagingDir.exists())
        val leftoverBackups = root.listFiles().orEmpty().filter { it.name.startsWith(".backup_") }
        assertTrue(leftoverBackups.isEmpty())
    }

    @Test
    fun compatibleMinimalV1WebpSkinImportsCleanly() {
        val cover = fakeWebpVp8lBytes(96, 96)
        val manifestJson = """
            {
              "schemaVersion": 1,
              "skinId": "legacy_v1_minimal",
              "name": "Legacy Minimal V1",
              "description": "Compatible v1 package with minimal visual fields and WebP cover",
              "author": "IRIUNAYA",
              "version": "1.0.0",
              "versionCode": 1,
              "compatibility": {
                "minHilmVersionCode": 1,
                "minApiLevel": 23,
                "geometryType": "sphere_v1"
              },
              "preview": {
                "coverImage": "preview/cover.webp"
              },
              "integrity": {
                "algorithm": "SHA-256",
                "files": {
                  "preview/cover.webp": "${CoreSkinPackageValidator.computeSha256Hex(cover)}"
                }
              },
              "visual": {
                "material": {
                  "finish": "anodized_matte"
                },
                "colors": {
                  "primary": "#0088FF",
                  "secondary": "#66CCFF"
                },
                "orbs": [
                  { "periodMs": 5000, "eccentricity": 0.1 },
                  { "periodMs": 6000, "eccentricity": 0.12 },
                  { "periodMs": 7000, "eccentricity": 0.15 }
                ]
              }
            }
        """.trimIndent()

        val zipBytes = buildZipBytes(
            mapOf(
                "manifest.json" to manifestJson.toByteArray(Charsets.UTF_8),
                "preview/cover.webp" to cover
            )
        )
        val destDir = File(tempFolder.root, "installed/legacy_v1_minimal")
        val res = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { ByteArrayInputStream(zipBytes) },
            destinationDir = destDir,
            appVersionCode = 1,
            sdkInt = 26
        )
        assertTrue(res.isSuccess)
        val loaded = CoreSkinSpecLoader.loadFromDirectory(
            packageDir = destDir,
            manifest = res.getOrThrow(),
            decodeBitmaps = false
        )
        assertTrue(loaded.isSuccess)
    }
}
