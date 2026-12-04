package com.nossouniverso.launcher.data

import android.graphics.BitmapFactory
import android.os.Build
import com.nossouniverso.launcher.model.CoreSkinCommerceInfo
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinPackageManifest
import com.nossouniverso.launcher.model.CoreSkinTier
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

object CoreSkinPackageValidator {

    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_ENTRY_COUNT = 32
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 16L * 1024L * 1024L
    const val MAX_MANIFEST_BYTES = 256 * 1024
    const val MAX_SINGLE_ASSET_BYTES = 4 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION_PX = 2048

    private val SKIN_ID_REGEX = Regex("^[a-z0-9_-]{3,48}$")
    private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")
    private val RESERVED_SKIN_IDS = setOf("auto_theme", "native_maya", "default", "system")

    data class ImageDimensions(val width: Int, val height: Int)

    fun isValidHexColor(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val trimmed = raw.trim()
        if (!trimmed.startsWith('#')) return false
        val hex = trimmed.substring(1)
        if (hex.length != 6 && hex.length != 8) return false
        return hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun parseHexColorInt(raw: String?, fallback: Int): Int {
        if (raw.isNullOrBlank()) return fallback
        val trimmed = raw.trim()
        if (!isValidHexColor(trimmed)) return fallback
        val hex = trimmed.substring(1)
        return try {
            val value = hex.toLong(16)
            if (hex.length == 6) {
                (0xFF000000L or value).toInt()
            } else {
                value.toInt()
            }
        } catch (_: Exception) {
            fallback
        }
    }

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        digest.forEach { b ->
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun isSafeArchiveRelativePath(rawEntryName: String): Boolean {
        if (rawEntryName.isBlank()) return false
        if (rawEntryName.contains('\\') || rawEntryName.startsWith("/") || rawEntryName.contains('\u0000')) {
            return false
        }
        val segments = rawEntryName.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return false
        if (rawEntryName == "manifest.json") return true
        val lower = rawEntryName.lowercase(Locale.US)
        val inAllowedFolder = lower.startsWith("preview/") || lower.startsWith("assets/")
        val hasAllowedExt = lower.endsWith(".png") || lower.endsWith(".webp")
        return inAllowedFolder && hasAllowedExt
    }

    fun isSupportedGeometryType(geometryType: String): Boolean {
        return geometryType in CoreSkinCompatibility.SUPPORTED_GEOMETRY_TYPES
    }

    fun checkCompatibility(
        compatibility: CoreSkinCompatibility,
        appVersionCode: Int,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        if (!isSupportedGeometryType(compatibility.geometryType)) return false
        if (compatibility.minApiLevel > sdkInt) return false
        if (compatibility.minHilmVersionCode > appVersionCode) return false
        val maxVer = compatibility.maxHilmVersionCode
        if (maxVer != null && appVersionCode > maxVer) return false
        return true
    }

    fun validateAndParseManifest(
        rawJson: String,
        appVersionCode: Int = 1,
        sdkInt: Int = Build.VERSION.SDK_INT,
        enforceCompatibility: Boolean = true
    ): Result<CoreSkinPackageManifest> {
        return try {
            val root = JSONObject(rawJson)
            val schemaVersion = root.optInt("schemaVersion", -1)
            if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
                return Result.failure(
                    IllegalArgumentException("Unsupported manifest schemaVersion: $schemaVersion")
                )
            }

            val skinId = root.optString("skinId").trim()
            if (!SKIN_ID_REGEX.matches(skinId) || skinId in RESERVED_SKIN_IDS) {
                return Result.failure(IllegalArgumentException("Invalid or reserved skinId: $skinId"))
            }

            val name = root.optString("name").trim()
            val description = root.optString("description").trim()
            val author = root.optString("author").trim()
            val version = root.optString("version").trim()
            val versionCode = root.optInt("versionCode", 0)
            if (name.isEmpty() || description.isEmpty() || author.isEmpty() || version.isEmpty() || versionCode < 1) {
                return Result.failure(IllegalArgumentException("Missing required skin metadata fields."))
            }

            val localizedNames = parseStringMap(root.optJSONObject("localizedNames"))
            val localizedDescriptions = parseStringMap(root.optJSONObject("localizedDescriptions"))

            val compatObj = root.optJSONObject("compatibility")
                ?: return Result.failure(IllegalArgumentException("Missing compatibility section."))
            val minHilmVer = compatObj.optInt("minHilmVersionCode", 1).coerceAtLeast(1)
            val maxHilmVer = if (compatObj.has("maxHilmVersionCode") && !compatObj.isNull("maxHilmVersionCode")) {
                compatObj.optInt("maxHilmVersionCode", -1).takeIf { it > 0 }
            } else {
                null
            }
            val minApi = compatObj.optInt("minApiLevel", 23)
            val geometry = compatObj.optString("geometryType", "").trim()
            if (geometry.isEmpty()) {
                return Result.failure(IllegalArgumentException("Missing compatibility.geometryType."))
            }
            val compatibility = CoreSkinCompatibility(
                minHilmVersionCode = minHilmVer,
                maxHilmVersionCode = maxHilmVer,
                minApiLevel = minApi,
                geometryType = geometry
            )
            if (enforceCompatibility && !checkCompatibility(compatibility, appVersionCode, sdkInt)) {
                return Result.failure(
                    IllegalStateException(
                        "Incompatible skin package (geometry=$geometry, minApi=$minApi, minHilm=$minHilmVer)."
                    )
                )
            }

            val commerceObj = root.optJSONObject("commerce")
            val commerce = CoreSkinCommerceInfo(
                tier = CoreSkinTier.fromId(commerceObj?.optString("tier")),
                sku = commerceObj?.optString("sku")?.trim().orEmpty(),
                priceLabel = commerceObj?.optString("priceLabel")?.trim().orEmpty(),
                distributionChannel = commerceObj?.optString("distributionChannel")?.trim()
                    .orEmpty().ifEmpty { "catalog" }
            )

            val previewObj = root.optJSONObject("preview")
                ?: return Result.failure(IllegalArgumentException("Missing preview section."))
            val coverImagePath = previewObj.optString("coverImage").trim()
            if (!isSafeArchiveRelativePath(coverImagePath) || !coverImagePath.startsWith("preview/")) {
                return Result.failure(IllegalArgumentException("Invalid preview.coverImage path: $coverImagePath"))
            }

            val integrityObj = root.optJSONObject("integrity")
                ?: return Result.failure(IllegalArgumentException("Missing integrity section."))
            val algorithm = integrityObj.optString("algorithm").trim().uppercase(Locale.US)
            if (algorithm != "SHA-256") {
                return Result.failure(IllegalArgumentException("Unsupported integrity algorithm: $algorithm"))
            }
            val filesObj = integrityObj.optJSONObject("files")
                ?: return Result.failure(IllegalArgumentException("Missing integrity.files checksum map."))
            val checksums = LinkedHashMap<String, String>()
            val keys = filesObj.keys()
            while (keys.hasNext()) {
                val relPath = keys.next().trim()
                val digest = filesObj.optString(relPath).trim().lowercase(Locale.US)
                if (!isSafeArchiveRelativePath(relPath) || relPath == "manifest.json") {
                    return Result.failure(IllegalArgumentException("Invalid file in integrity map: $relPath"))
                }
                if (!SHA256_REGEX.matches(digest)) {
                    return Result.failure(IllegalArgumentException("Malformed SHA-256 checksum for $relPath"))
                }
                checksums[relPath] = digest
            }
            if (!checksums.containsKey(coverImagePath)) {
                return Result.failure(IllegalArgumentException("Cover image checksum missing from integrity.files."))
            }

            val visualObj = root.optJSONObject("visual")
                ?: return Result.failure(IllegalArgumentException("Missing visual configuration section."))
            validateVisualSchemaForGeometry(
                geometryType = compatibility.geometryType,
                visual = visualObj,
                checksums = checksums,
                enforceCompatibility = enforceCompatibility
            )?.let { visualErr ->
                return Result.failure(IllegalArgumentException(visualErr))
            }

            Result.success(
                CoreSkinPackageManifest(
                    schemaVersion = schemaVersion,
                    skinId = skinId,
                    name = name,
                    description = description,
                    localizedNames = localizedNames,
                    localizedDescriptions = localizedDescriptions,
                    author = author,
                    version = version,
                    versionCode = versionCode,
                    compatibility = compatibility,
                    commerce = commerce,
                    coverImagePath = coverImagePath,
                    integrityAlgorithm = algorithm,
                    fileChecksums = checksums,
                    rawVisualJson = visualObj.toString()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun validateVisualSchemaForGeometry(
        geometryType: String,
        visual: JSONObject,
        checksums: Map<String, String>,
        enforceCompatibility: Boolean
    ): String? {
        return when (geometryType) {
            CoreSkinCompatibility.GEOMETRY_SPHERE_V1 -> validateSphereVisualSchema(visual, checksums)
            else -> if (enforceCompatibility) {
                "Unsupported core geometryType: $geometryType"
            } else {
                null
            }
        }
    }

    private fun validateSphereVisualSchema(
        visual: JSONObject,
        checksums: Map<String, String>
    ): String? {
        val material = visual.optJSONObject("material") ?: return "Missing visual.material section."
        listOf("bodyTexture", "emissiveMap", "specularMask").forEach { field ->
            val path = material.optString(field, "").trim()
            if (path.isNotEmpty() && path != "null") {
                if (!isSafeArchiveRelativePath(path) || !path.startsWith("assets/")) {
                    return "Invalid visual.material.$field path: $path"
                }
                if (!checksums.containsKey(path)) {
                    return "Missing SHA-256 integrity entry for $path"
                }
            }
        }
        listOf("metalBaseDark", "metalBaseLight", "rimHighlight").forEach { colorField ->
            val raw = material.optString(colorField, "")
            if (raw.isNotBlank() && !isValidHexColor(raw)) {
                return "Invalid hex color in visual.material.$colorField"
            }
        }

        val colors = visual.optJSONObject("colors") ?: return "Missing visual.colors section."
        listOf("primary", "secondary", "coreTint", "aura", "specular").forEach { colorField ->
            val raw = colors.optString(colorField, "")
            if (raw.isNotBlank() && !isValidHexColor(raw)) {
                return "Invalid hex color in visual.colors.$colorField"
            }
        }

        val orbs = visual.optJSONArray("orbs") ?: return "Missing visual.orbs array."
        if (orbs.length() != 3) {
            return "visual.orbs must declare exactly 3 orbital descriptors."
        }
        for (i in 0 until 3) {
            val orb = orbs.optJSONObject(i) ?: return "visual.orbs[$i] is not a valid object."
            val periodMs = orb.optDouble("periodMs", 0.0)
            if (periodMs < 800.0 || periodMs > 45000.0) {
                return "visual.orbs[$i].periodMs out of range."
            }
            val ecc = orb.optDouble("eccentricity", -1.0)
            if (ecc < 0.0 || ecc >= 0.90) {
                return "visual.orbs[$i].eccentricity out of range."
            }
            listOf("coreColor", "midColor", "edgeColor", "haloColor", "trailColor", "trailCoreColor")
                .forEach { cf ->
                    val raw = orb.optString(cf, "")
                    if (raw.isNotBlank() && !isValidHexColor(raw)) {
                        return "Invalid hex color in visual.orbs[$i].$cf"
                    }
                }
        }
        return null
    }

    private fun parseStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim().lowercase(Locale.US)
            val v = obj.optString(k, "").trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                out[k] = v
            }
        }
        return out
    }

    /**
     * Reads, validates, verifies SHA-256 integrity, and extracts a `.hskin` package atomically
     * into a staging directory before replacing `destinationDir`.
     */
    fun extractAndVerifyPackage(
        streamProvider: () -> InputStream?,
        destinationDir: File,
        appVersionCode: Int = 1,
        sdkInt: Int = Build.VERSION.SDK_INT,
        enforceCompatibility: Boolean = true,
        imageValidator: (ByteArray, String) -> ImageDimensions? = ::decodeAndCheckImageDimensions
    ): Result<CoreSkinPackageManifest> {
        val entriesBytes = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var entryCount = 0

        try {
            val rawStream = streamProvider()
                ?: return Result.failure(IllegalArgumentException("Package stream unavailable."))
            rawStream.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) {
                            zip.closeEntry()
                            continue
                        }
                        entryCount++
                        if (entryCount > MAX_ENTRY_COUNT) {
                            return Result.failure(IllegalArgumentException("Archive exceeds max entry limit ($MAX_ENTRY_COUNT)."))
                        }
                        val relPath = entry.name.trim()
                        if (!isSafeArchiveRelativePath(relPath)) {
                            return Result.failure(SecurityException("Unsafe or disallowed archive entry: $relPath"))
                        }
                        val maxForEntry = if (relPath == "manifest.json") MAX_MANIFEST_BYTES else MAX_SINGLE_ASSET_BYTES
                        val bytes = readBoundedBytes(zip, maxForEntry)
                            ?: return Result.failure(IllegalArgumentException("Entry '$relPath' exceeds size limit."))
                        totalBytes += bytes.size
                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            return Result.failure(IllegalArgumentException("Archive uncompressed total exceeds 16 MB limit."))
                        }
                        if (entriesBytes.containsKey(relPath)) {
                            return Result.failure(IllegalArgumentException("Duplicate archive entry: $relPath"))
                        }
                        entriesBytes[relPath] = bytes
                        zip.closeEntry()
                    }
                }
            }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val manifestRaw = entriesBytes["manifest.json"]
            ?: return Result.failure(IllegalArgumentException("Missing manifest.json at archive root."))
        val manifestResult = validateAndParseManifest(
            rawJson = manifestRaw.toString(Charsets.UTF_8),
            appVersionCode = appVersionCode,
            sdkInt = sdkInt,
            enforceCompatibility = enforceCompatibility
        )
        val manifest = manifestResult.getOrElse { return Result.failure(it) }

        // Verify SHA-256 integrity & decode-bounds for every declared asset/preview
        for ((relPath, expectedDigest) in manifest.fileChecksums) {
            val bytes = entriesBytes[relPath]
                ?: return Result.failure(IllegalArgumentException("Declared package file missing: $relPath"))
            val actualDigest = computeSha256Hex(bytes)
            if (actualDigest != expectedDigest) {
                return Result.failure(SecurityException("Integrity mismatch (SHA-256) for $relPath"))
            }
            val dims = imageValidator(bytes, relPath)
                ?: return Result.failure(IllegalArgumentException("Invalid or corrupted image file: $relPath"))
            if (dims.width !in 1..MAX_IMAGE_DIMENSION_PX || dims.height !in 1..MAX_IMAGE_DIMENSION_PX) {
                return Result.failure(IllegalArgumentException("Image dimensions out of bounds for $relPath"))
            }
        }

        // Write atomically via staging directory so failed writes never corrupt existing state
        val parentDir = destinationDir.parentFile
            ?: return Result.failure(IllegalStateException("Invalid target directory."))
        if (!parentDir.exists()) parentDir.mkdirs()

        val stagingDir = File(parentDir, "${destinationDir.name}.staging_${System.nanoTime()}")
        if (!stagingDir.mkdirs()) {
            return Result.failure(IllegalStateException("Could not create staging directory."))
        }

        return try {
            val canonicalStageRoot = stagingDir.canonicalPath
            val allowedFiles = buildSet {
                add("manifest.json")
                addAll(manifest.fileChecksums.keys)
            }
            for (relPath in allowedFiles) {
                val bytes = entriesBytes[relPath]
                    ?: return Result.failure(IllegalStateException("Missing verified file: $relPath"))
                val outFile = File(stagingDir, relPath)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith("$canonicalStageRoot${File.separator}")) {
                    return Result.failure(SecurityException("Zip-Slip canonical path violation: $relPath"))
                }
                outFile.parentFile?.let { p -> if (!p.exists()) p.mkdirs() }
                FileOutputStream(outFile).use { it.write(bytes) }
            }

            if (destinationDir.exists()) {
                destinationDir.deleteRecursively()
            }
            if (!stagingDir.renameTo(destinationDir)) {
                stagingDir.copyRecursively(destinationDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            Result.success(manifest)
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            Result.failure(e)
        }
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Parses image bounds safely using pure PNG/WebP header inspection first (works in JVM tests
     * and Android runtime), then cross-checks with BitmapFactory when available on Android.
     */
    fun decodeAndCheckImageDimensions(bytes: ByteArray, relPath: String): ImageDimensions? {
        val headerDims = parseImageHeaderDimensions(bytes, relPath) ?: return null
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                ImageDimensions(opts.outWidth, opts.outHeight)
            } else {
                headerDims
            }
        } catch (_: Throwable) {
            // Pure JVM unit test environment where android.graphics.BitmapFactory is stubbed
            headerDims
        }
    }

    private fun parseImageHeaderDimensions(bytes: ByteArray, relPath: String): ImageDimensions? {
        val lower = relPath.lowercase(Locale.US)
        if (lower.endsWith(".png")) {
            if (bytes.size < 24) return null
            // PNG signature: 89 50 4E 47 0D 0A 1A 0A + IHDR chunk
            val isPng = (bytes[0].toInt() and 0xFF) == 0x89 &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'N'.code.toByte() &&
                bytes[3] == 'G'.code.toByte() &&
                bytes[12] == 'I'.code.toByte() &&
                bytes[13] == 'H'.code.toByte() &&
                bytes[14] == 'D'.code.toByte() &&
                bytes[15] == 'R'.code.toByte()
            if (!isPng) return null
            val w = readInt32BE(bytes, 16)
            val h = readInt32BE(bytes, 20)
            return if (w > 0 && h > 0) ImageDimensions(w, h) else null
        }
        if (lower.endsWith(".webp")) {
            if (bytes.size < 30) return null
            val isWebp = bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
            if (!isWebp) return null
            val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
            return when (chunk) {
                "VP8X" -> {
                    val w = 1 + readInt24LE(bytes, 24)
                    val h = 1 + readInt24LE(bytes, 27)
                    if (w > 0 && h > 0) ImageDimensions(w, h) else null
                }
                "VP8L" -> {
                    if (bytes[20] != 0x2F.toByte()) return null
                    val b0 = bytes[21].toInt() and 0xFF
                    val b1 = bytes[22].toInt() and 0xFF
                    val b2 = bytes[23].toInt() and 0xFF
                    val b3 = bytes[24].toInt() and 0xFF
                    val w = 1 + (((b1 and 0x3F) shl 8) or b0)
                    val h = 1 + (((b3 and 0x0F) shl 10) or (b2 shl 2) or ((b1 and 0xC0) ushr 6))
                    if (w > 0 && h > 0) ImageDimensions(w, h) else null
                }
                "VP8 " -> {
                    if ((bytes[23].toInt() and 0xFF) != 0x9D ||
                        (bytes[24].toInt() and 0xFF) != 0x01 ||
                        (bytes[25].toInt() and 0xFF) != 0x2A
                    ) {
                        return null
                    }
                    val rawW = ((bytes[27].toInt() and 0xFF) shl 8) or (bytes[26].toInt() and 0xFF)
                    val rawH = ((bytes[29].toInt() and 0xFF) shl 8) or (bytes[28].toInt() and 0xFF)
                    val w = rawW and 0x3FFF
                    val h = rawH and 0x3FFF
                    if (w > 0 && h > 0) ImageDimensions(w, h) else null
                }
                else -> null
            }
        }
        return null
    }

    private fun readInt32BE(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
    }

    private fun readInt24LE(b: ByteArray, offset: Int): Int {
        return (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16)
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )
}
