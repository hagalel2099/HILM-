package com.nossouniverso.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

class SilhouetteExtractionEngineTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun buildDistanceAndNormals(
        pixels: IntArray,
        w: Int
    ): Triple<FloatArray, List<Pair<Int, Int>>, Triple<FloatArray, FloatArray, FloatArray>> {
        val n = w * w
        val dist = FloatArray(n)
        val luma = FloatArray(n)
        val nx = FloatArray(n)
        val ny = FloatArray(n)
        val nz = FloatArray(n)
        val perimeter = ArrayList<Pair<Int, Int>>()

        for (y in 0 until w) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val px = pixels[idx]
                val a = (px ushr 24) and 0xFF
                if (a >= 32) {
                    dist[idx] = 18f
                    luma[idx] = SilhouetteExtractionEngine.pixelLuma(px)
                }
                if (a >= 48) {
                    val isEdge = x == 0 || x == w - 1 || y == 0 || y == w - 1 ||
                        ((pixels[row + x - 1] ushr 24) and 0xFF) < 32 ||
                        ((pixels[row + x + 1] ushr 24) and 0xFF) < 32 ||
                        ((pixels[(y - 1) * w + x] ushr 24) and 0xFF) < 32 ||
                        ((pixels[(y + 1) * w + x] ushr 24) and 0xFF) < 32
                    if (isEdge) perimeter.add(x to y)
                }
                nz[idx] = 1f
            }
        }
        for (y in 1 until w - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                if (dist[idx] > 0f) {
                    dist[idx] = min(dist[idx], min(dist[idx - w] + 1f, dist[idx - 1] + 1f))
                }
            }
        }
        for (y in w - 2 downTo 1) {
            for (x in w - 2 downTo 1) {
                val idx = y * w + x
                if (dist[idx] > 0f) {
                    dist[idx] = min(dist[idx], min(dist[idx + w] + 1f, dist[idx + 1] + 1f))
                }
            }
        }
        return Triple(dist, perimeter, Triple(nx, ny, nz))
    }

    @Test
    fun preservesInternalLuminanceAndEdgeDetailsForDarkAndLightRegions() {
        val w = 64
        val pixels = IntArray(w * w)
        val cx = w / 2f
        val cy = w / 2f

        // Dark icon body (#121212) with bright inner cross/letter (#F8F8F8)
        for (y in 0 until w) {
            for (x in 0 until w) {
                val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                if (r <= 24f) {
                    val isInnerGlyph = (abs(x - cx) <= 3f && abs(y - cy) <= 13f) ||
                        (abs(y - cy) <= 3f && abs(x - cx) <= 13f)
                    pixels[y * w + x] = if (isInnerGlyph) {
                        argb(255, 248, 248, 248)
                    } else {
                        argb(255, 18, 18, 18)
                    }
                }
            }
        }

        val luma = FloatArray(w * w) { SilhouetteExtractionEngine.pixelLuma(pixels[it]) }
        val (dist, perimeter, normals) = buildDistanceAndNormals(pixels, w)
        val out = SilhouetteExtractionEngine.shadeHeartbeatPulsePixels(
            srcPx = pixels,
            w = w,
            dist = dist,
            luma = luma,
            nx = normals.first,
            ny = normals.second,
            nz = normals.third,
            perimeterPoints = perimeter
        )

        // Bright center glyph must shine in luminous crimson-ruby (#C9184A range) without washing out into pink
        val centerPx = out[32 * w + 32]
        val centerRed = (centerPx ushr 16) and 0xFF
        val centerGreen = (centerPx ushr 8) and 0xFF
        val centerLuma = SilhouetteExtractionEngine.pixelLuma(centerPx)
        // Dark interior body (away from rim & glyph) must stay deep obsidian-ruby (#20060F..#580A20 range)
        val darkPx = out[20 * w + 20]
        val darkRed = (darkPx ushr 16) and 0xFF
        val darkBodyLuma = SilhouetteExtractionEngine.pixelLuma(darkPx)
        assertTrue("Expected bright internal detail ($centerLuma) >> dark body ($darkBodyLuma)", centerLuma - darkBodyLuma > 0.25f)
        assertTrue("Expected crimson-ruby highlight red >= 185, was $centerRed", centerRed >= 185)
        assertTrue("Expected dominant ruby over pastel pink (R - G >= 130), was ${centerRed - centerGreen}", centerRed - centerGreen >= 130)
        assertTrue("Expected deep ruby recess red <= 80, was $darkRed", darkRed <= 80)
        assertTrue("Expected obsidian-wine dark area <= 0.16, was $darkBodyLuma", darkBodyLuma <= 0.16f)

        // Perimeter pixel must carry neon red (#FF2A5F)
        val (px, py) = perimeter.first()
        val rimRgb = out[py * w + px] and 0x00FFFFFF
        assertEquals(SilhouetteExtractionEngine.COLOR_NEON_RUBY, rimRgb)
    }

    @Test
    fun stripsSnapchatStyleYellowPlateWhilePreservingWhiteGhostAndDarkEyes() {
        val w = 64
        val pixels = IntArray(w * w)
        val cx = w / 2f
        val cy = w / 2f
        val yellowPlate = argb(255, 255, 252, 0)
        val whiteGhost = argb(255, 255, 255, 255)
        val darkEye = argb(255, 15, 15, 15)

        for (y in 0 until w) {
            for (x in 0 until w) {
                val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                if (r <= 14f) {
                    val inLeftEye = sqrt((x - 27f) * (x - 27f) + (y - 29f) * (y - 29f)) <= 2.2f
                    val inRightEye = sqrt((x - 37f) * (x - 37f) + (y - 29f) * (y - 29f)) <= 2.2f
                    pixels[y * w + x] = if (inLeftEye || inRightEye) darkEye else whiteGhost
                } else {
                    pixels[y * w + x] = yellowPlate
                }
            }
        }

        val stripped = SilhouetteExtractionEngine.stripOuterPlatePixels(pixels, w, w)
        assertNotNull(stripped)
        val extracted = stripped!!

        // Outer border must be transparent, center ghost must stay opaque white, eyes must stay dark
        assertEquals(0, (extracted[2 * w + 2] ushr 24) and 0xFF)
        assertTrue(((extracted[32 * w + 32] ushr 24) and 0xFF) > 200)
        assertTrue(SilhouetteExtractionEngine.pixelLuma(extracted[29 * w + 27]) < 0.2f)
    }

    @Test
    fun forcesIlluminatedMetallicFallbackOnTooDarkOrEmptyIcons() {
        val w = 64

        // 1) Totally black icon foreground (#000000 on transparent, e.g. dark vector logo)
        val allBlackShape = IntArray(w * w)
        val cx = w / 2f
        val cy = w / 2f
        for (y in 0 until w) {
            for (x in 0 until w) {
                val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                if (r <= 20f) {
                    allBlackShape[y * w + x] = argb(255, 0, 0, 0)
                }
            }
        }
        val darkMetrics = SilhouetteExtractionEngine.analyzeContrast(allBlackShape, w, w)
        assertTrue(darkMetrics.isTooDarkOrFlatDark)

        val luma = FloatArray(w * w)
        val (dist, perimeter, normals) = buildDistanceAndNormals(allBlackShape, w)
        val shadedDark = SilhouetteExtractionEngine.shadeHeartbeatPulsePixels(
            srcPx = allBlackShape,
            w = w,
            dist = dist,
            luma = luma,
            nx = normals.first,
            ny = normals.second,
            nz = normals.third,
            perimeterPoints = perimeter
        )
        val interiorColor = shadedDark[32 * w + 32]
        val redCh = (interiorColor ushr 16) and 0xFF
        val greenCh = (interiorColor ushr 8) and 0xFF
        val blueCh = interiorColor and 0xFF
        // Illuminated dark ruby base (#800F2F -> #C9184A) must be enforced, never invisible obsidian
        assertTrue("Expected illuminated ruby base R >= 120, got $redCh", redCh >= 120)
        assertTrue("Expected ruby saturation B >= 42, got $blueCh", blueCh >= 42)
        assertTrue("Expected deep ruby tone (R > G * 4), got R=$redCh G=$greenCh", redCh > greenCh * 4)

        // 2) Totally transparent input -> must generate fallback emblem (never invisible)
        val emptyPixels = IntArray(w * w)
        val emptyMetrics = SilhouetteExtractionEngine.analyzeContrast(emptyPixels, w, w)
        assertTrue(emptyMetrics.isTooTransparent)
        val shadedEmpty = SilhouetteExtractionEngine.shadeHeartbeatPulsePixels(
            srcPx = emptyPixels,
            w = w,
            dist = FloatArray(w * w),
            luma = FloatArray(w * w),
            nx = FloatArray(w * w),
            ny = FloatArray(w * w),
            nz = FloatArray(w * w) { 1f },
            perimeterPoints = emptyList()
        )
        val opaqueOut = shadedEmpty.count { ((it ushr 24) and 0xFF) >= 128 }
        assertTrue("Fallback emblem should have clear opaque area, got $opaqueOut", opaqueOut > 500)
        assertTrue(shadedEmpty.any { (it and 0x00FFFFFF) == SilhouetteExtractionEngine.COLOR_NEON_RUBY })
    }

    @Test
    fun reinforcesThinHairlineStrokesAndCapsMicroHeartsAndEcgNonOverlap() {
        // Thin hairline vector strokes (SmartThings / Smart Switch style)
        val thinPixels = IntArray(64 * 64)
        for (x in 12 until 52) {
            thinPixels[32 * 64 + x] = argb(90, 220, 240, 255)
        }
        val boosted = SilhouetteExtractionEngine.reinforceFaintStrokes(thinPixels)
        val boostedAlpha = (boosted[32 * 64 + 32] ushr 24) and 0xFF
        assertTrue("Expected faint stroke alpha boosted > 90, got $boostedAlpha", boostedAlpha > 130)

        // Max 2 discrete micro-hearts enforced
        assertEquals(2, SilhouetteExtractionEngine.HEARTBEAT_MAX_MICRO_HEARTS)

        // Static ECG line & R-peak must sit strictly below iconBottomY
        val iconBottomY = 145f // ~0.755 * 192
        val staticEcg = SilhouetteExtractionEngine.computeStaticEcgLayout(
            canvasSize = 192,
            iconBottomY = iconBottomY
        )
        assertTrue(
            "Static ECG highest peak (${staticEcg.highestPeakY}) must sit below icon bottom ($iconBottomY)",
            staticEcg.highestPeakY > iconBottomY
        )
        assertTrue(staticEcg.coreStrokeWidth <= 1.25f)

        // Dynamic ECG highest peak at rest must stay below icon bottom (cy + 0.52 * R)
        val cy = 100f
        val r = 48f
        val dynamicEcg = SilhouetteExtractionEngine.computeDynamicEcgLayout(
            cy = cy,
            baseIconRadius = r,
            scaleFactor = 1f,
            density = 2f,
            beatPulse = 1f,
            chargeLevel = 0f,
            overloadSpike = 0f
        )
        val iconBottomDynamicY = cy + r * 0.52f
        assertTrue(
            "Dynamic ECG peak (${dynamicEcg.highestPeakY}) must stay below icon bottom ($iconBottomDynamicY)",
            dynamicEcg.highestPeakY > iconBottomDynamicY
        )
    }
}
