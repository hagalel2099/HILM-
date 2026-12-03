package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreSkinPackageValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakePngBytes(width: Int = 64, height: Int = 64): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x0D))
        out.write("IHDR".toByteArray(Charsets.US_ASCII))
        out.write(ByteBuffer.allocate(4).putInt(width).array())
        out.write(ByteBuffer.allocate(4).putInt(height).array())
        out.write(byteArrayOf(8, 6, 0, 0, 0))
        return out.toByteArray()
    }

    private fun sampleManifestJson(
        coverDigest: String,
        bodyDigest: String,
        geometryType: String = CoreSkinCompatibility.GEOMETRY_SPHERE_V1,
        minApiLevel: Int = 23,
        maxHilmVersionCode: Int? = null,
        allowsHudHarmonize: Boolean = true
    ): String {
        val maxVerValue = maxHilmVersionCode?.toString() ?: "null"
        return """
            {
              "schemaVersion": 1,
              "skinId": "test_reactor",
              "name": "Test Reactor",
              "description": "External unit test package",
              "author": "Test Studio",
              "version": "1.0.0",
              "versionCode": 1,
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
                  "primary": "#F59E0B",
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
}
