package com.nossouniverso.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreParticleSpec
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinPackageManifest
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreTelemetryStyle
import com.nossouniverso.launcher.model.SphereBodyConfig
import org.json.JSONObject
import java.io.File
import kotlin.math.max

object CoreSkinSpecLoader {

    private const val MAX_RUNTIME_TEXTURE_EDGE_PX = 512

    fun loadFromDirectory(
        packageDir: File,
        manifest: CoreSkinPackageManifest,
        localizedTitle: String = manifest.name,
        decodeBitmaps: Boolean = true
    ): Result<CoreSkinSpec> {
        return when (manifest.compatibility.geometryType) {
            CoreSkinCompatibility.GEOMETRY_SPHERE_V1 -> loadSphereV1Spec(
                packageDir = packageDir,
                manifest = manifest,
                localizedTitle = localizedTitle,
                decodeBitmaps = decodeBitmaps
            )
            else -> Result.failure(
                IllegalStateException(
                    "Unsupported core geometryType '${manifest.compatibility.geometryType}'."
                )
            )
        }
    }

    private fun loadSphereV1Spec(
        packageDir: File,
        manifest: CoreSkinPackageManifest,
        localizedTitle: String,
        decodeBitmaps: Boolean
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val material = visual.optJSONObject("material") ?: JSONObject()
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")
            val orbsArr = visual.optJSONArray("orbs")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF22D3EE.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFF59E0B.toInt()
            )
            val coreTintColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("coreTint"),
                0xFFFFFFFF.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val specularColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("specular"),
                0xFFE2E8F0.toInt()
            )

            val metalBaseDark = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("metalBaseDark"),
                0xFF111622.toInt()
            )
            val metalBaseLight = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("metalBaseLight"),
                0xFF334155.toInt()
            )
            val rimHighlight = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("rimHighlight"),
                0xFF94A3B8.toInt()
            )

            val bodyTexRel = material.optString("bodyTexture").trim().takeIf { it.isNotEmpty() && it != "null" }
            val emissiveRel = material.optString("emissiveMap").trim().takeIf { it.isNotEmpty() && it != "null" }
            val specMaskRel = material.optString("specularMask").trim().takeIf { it.isNotEmpty() && it != "null" }

            val bodyTexBmp = if (decodeBitmaps && bodyTexRel != null) {
                decodeAssetBitmap(packageDir, bodyTexRel)
            } else {
                null
            }
            val emissiveBmp = if (decodeBitmaps && emissiveRel != null) {
                decodeAssetBitmap(packageDir, emissiveRel)
            } else {
                null
            }
            val specMaskBmp = if (decodeBitmaps && specMaskRel != null) {
                decodeAssetBitmap(packageDir, specMaskRel)
            } else {
                null
            }

            val defaults = CoreSkinDefaults.classicOrbSpecs()
            val orbSpecs = ArrayList<CoreOrbVisualSpec>(3)
            for (i in 0 until 3) {
                val base = defaults[i]
                val item = orbsArr?.optJSONObject(i)
                if (item == null) {
                    orbSpecs.add(base)
                } else {
                    val mid = CoreSkinPackageValidator.parseHexColorInt(item.optString("midColor"), base.midColor)
                    val trailColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("trailColor"), mid)
                    val trailCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                        item.optString("trailCoreColor"),
                        CoreSkinColorHarmonizer.blend(mid, 0xFFFFFFFF.toInt(), 0.50f)
                    )
                    orbSpecs.add(
                        CoreOrbVisualSpec(
                            periodMs = item.optDouble("periodMs", base.periodMs.toDouble()).toFloat()
                                .coerceIn(800f, 45000f),
                            basePhase = item.optDouble("basePhase", base.basePhase.toDouble()).toFloat(),
                            semiMajorRatio = item.optDouble("semiMajorRatio", base.semiMajorRatio.toDouble())
                                .toFloat().coerceIn(0.18f, 0.36f),
                            eccentricity = item.optDouble("eccentricity", base.eccentricity.toDouble())
                                .toFloat().coerceIn(0f, 0.45f),
                            argPeriapsisRad = item.optDouble("argPeriapsisRad", base.argPeriapsisRad.toDouble()).toFloat(),
                            inclinationDeg = item.optDouble("inclinationDeg", base.inclinationDeg.toDouble()).toFloat(),
                            yawDeg = item.optDouble("yawDeg", base.yawDeg.toDouble()).toFloat(),
                            rollDeg = item.optDouble("rollDeg", base.rollDeg.toDouble()).toFloat(),
                            coreColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("coreColor"), base.coreColor),
                            midColor = mid,
                            edgeColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("edgeColor"), base.edgeColor),
                            haloColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("haloColor"), base.haloColor),
                            trailR = (trailColor ushr 16) and 0xFF,
                            trailG = (trailColor ushr 8) and 0xFF,
                            trailB = trailColor and 0xFF,
                            trailCoreR = (trailCoreColor ushr 16) and 0xFF,
                            trailCoreG = (trailCoreColor ushr 8) and 0xFF,
                            trailCoreB = trailCoreColor and 0xFF,
                            trailThicknessScale = item.optDouble("trailThicknessScale", 1.0)
                                .toFloat().coerceIn(0.35f, 1.50f),
                            trailAlphaScale = item.optDouble("trailAlphaScale", 1.0)
                                .toFloat().coerceIn(0.35f, 1.45f),
                            plasmaStyle = item.optBoolean("plasmaStyle", false)
                        )
                    )
                }
            }

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", false),
                    count = particlesObj.optInt("count", 0).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        primaryColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        secondaryColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.0).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 1.0).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.0).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 1.0).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.72).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(enabled = false)
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        primaryColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        secondaryColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xE8090F1B.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        primaryColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        secondaryColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFFFFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = primaryColor,
                    batteryLowColor = secondaryColor,
                    pillStrokeColor = primaryColor,
                    pillDotColor = secondaryColor
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.SPHERE_PACKAGE,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.0).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.24).toFloat().coerceIn(1.02f, 1.48f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 4000.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.040).toFloat().coerceIn(0f, 0.08f),
                    orbs = orbSpecs,
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    bodyConfig = SphereBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = true,
                        materialFinish = CoreMaterialFinish.fromId(material.optString("finish")),
                        coreTintColor = coreTintColor,
                        specularColor = specularColor,
                        metalBaseDarkColor = metalBaseDark,
                        metalBaseLightColor = metalBaseLight,
                        rimHighlightColor = rimHighlight,
                        rimWidthRatio = material.optDouble("rimWidthRatio", 0.048).toFloat().coerceIn(0.015f, 0.10f),
                        bodyTextureAlpha = material.optDouble("bodyTextureAlpha", 0.50).toFloat().coerceIn(0f, 1f),
                        specularSweepSpeed = lighting.optDouble("specularSweepSpeed", 0.45).toFloat().coerceIn(0f, 2.0f),
                        specularIntensity = lighting.optDouble("specularIntensity", 0.65).toFloat().coerceIn(0f, 1.0f),
                        innerEnergyIntensity = lighting.optDouble("innerEnergyIntensity", 0.80).toFloat().coerceIn(0f, 1.2f),
                        innerRingCount = lighting.optInt("innerRingCount", 2).coerceIn(0, 3),
                        innerRingRotationSpeed = lighting.optDouble("innerRingRotationSpeed", 0.45).toFloat().coerceIn(0f, 2.0f),
                        bodyTextureBitmap = bodyTexBmp,
                        emissiveBitmap = emissiveBmp,
                        specularMaskBitmap = specMaskBmp
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeBoundedBitmap(file: File, maxEdgePx: Int = MAX_RUNTIME_TEXTURE_EDGE_PX): Bitmap? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val srcMax = max(bounds.outWidth, bounds.outHeight)
            if (srcMax <= 0) return null
            var sample = 1
            while (srcMax / sample > maxEdgePx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            if (max(decoded.width, decoded.height) > maxEdgePx) {
                val scale = maxEdgePx.toFloat() / max(decoded.width, decoded.height).toFloat()
                val targetW = max(1, (decoded.width * scale).toInt())
                val targetH = max(1, (decoded.height * scale).toInt())
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeAssetBitmap(packageDir: File, relPath: String): Bitmap? {
        val target = File(packageDir, relPath)
        val rootCanonical = packageDir.canonicalPath
        val targetCanonical = target.canonicalPath
        if (!targetCanonical.startsWith("$rootCanonical${File.separator}")) return null
        return decodeBoundedBitmap(target, MAX_RUNTIME_TEXTURE_EDGE_PX)
    }
}
