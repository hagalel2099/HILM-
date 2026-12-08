package com.nossouniverso.launcher.data

import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure pixel-processing engine for silhouette extraction, minimum-contrast enforcement,
 * and high-contrast luminance + edge-aware shading used by Heartbeat Pulse · IRIUNAYA
 * and the silhouette extractor pipeline.
 *
 * Kept free of android.graphics.* calls so all contrast, visibility, ECG placement,
 * and micro-heart invariants can be verified in fast JVM unit tests.
 */
internal object SilhouetteExtractionEngine {

    const val COLOR_OBSIDIAN_WINE = 0x1A0B12
    const val COLOR_ROSE_SILVER = 0xFFD6E0
    const val COLOR_NEON_RUBY = 0xFF1E56
    const val COLOR_ILLUMINATED_PLUM = 0x4A2536

    const val HEARTBEAT_MAX_MICRO_HEARTS = 3

    data class ContrastMetrics(
        val totalPixels: Int,
        val opaqueCount: Int,
        val opaqueRatio: Float,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int,
        val minLuma: Float,
        val maxLuma: Float,
        val avgLuma: Float,
        val lumaRange: Float,
        val isTooTransparent: Boolean,
        val isTooDarkOrFlatDark: Boolean,
        val isNearlyFlat: Boolean
    )

    data class EcgLayout(
        val baselineY: Float,
        val maxPeakUpwardAmplitude: Float,
        val highestPeakY: Float,
        val glowStrokeWidth: Float,
        val coreStrokeWidth: Float
    )

    fun colorDistanceRgb(c1: Int, c2: Int): Int {
        val dr = abs(((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF))
        val dg = abs(((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF))
        val db = abs((c1 and 0xFF) - (c2 and 0xFF))
        return dr + dg + db
    }

    fun pixelLuma(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    fun analyzeContrast(pixels: IntArray, w: Int, h: Int): ContrastMetrics {
        val total = (w * h).coerceAtLeast(1)
        var opaqueCount = 0
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        var minLuma = 1f
        var maxLuma = 0f
        var sumLuma = 0f

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val px = pixels[row + x]
                val a = (px ushr 24) and 0xFF
                if (a >= 32) {
                    opaqueCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    val l = pixelLuma(px)
                    sumLuma += l
                    if (l < minLuma) minLuma = l
                    if (l > maxLuma) maxLuma = l
                }
            }
        }

        if (opaqueCount == 0) {
            minLuma = 0f
            maxLuma = 0f
        }
        val opaqueRatio = opaqueCount.toFloat() / total.toFloat()
        val avgLuma = if (opaqueCount > 0) sumLuma / opaqueCount.toFloat() else 0f
        val lumaRange = (maxLuma - minLuma).coerceAtLeast(0f)
        val spanW = if (maxX >= minX) (maxX - minX + 1).toFloat() / w.toFloat() else 0f
        val spanH = if (maxY >= minY) (maxY - minY + 1).toFloat() / h.toFloat() else 0f

        val isTooTransparent = opaqueRatio < 0.015f || (spanW < 0.10f && spanH < 0.10f)
        val isNearlyFlat = opaqueCount == 0 || lumaRange < 0.16f
        val isTooDarkOrFlatDark = !isTooTransparent && (
            maxLuma < 0.24f ||
                (avgLuma < 0.17f && lumaRange < 0.18f)
            )

        return ContrastMetrics(
            totalPixels = total,
            opaqueCount = opaqueCount,
            opaqueRatio = opaqueRatio,
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            minLuma = minLuma,
            maxLuma = maxLuma,
            avgLuma = avgLuma,
            lumaRange = lumaRange,
            isTooTransparent = isTooTransparent,
            isTooDarkOrFlatDark = isTooDarkOrFlatDark,
            isNearlyFlat = isNearlyFlat
        )
    }

    fun hasUsableSilhouettePixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        minOpaqueRatio: Float = 0.022f,
        maxOpaqueRatio: Float = 0.90f,
        minSpanRatio: Float = 0.16f
    ): Boolean {
        val m = analyzeContrast(pixels, w, h)
        if (m.opaqueRatio < minOpaqueRatio || m.opaqueRatio > maxOpaqueRatio) return false
        if (m.maxX < m.minX || m.maxY < m.minY) return false
        val spanW = (m.maxX - m.minX + 1).toFloat() / w.toFloat()
        val spanH = (m.maxY - m.minY + 1).toFloat() / h.toFloat()
        return max(spanW, spanH) >= minSpanRatio
    }

    /**
     * Reinforces ultra-thin / semi-transparent vector strokes (common in SmartThings / Smart Switch
     * adaptive foreground layers) without altering solid plates or already-opaque shapes.
     */
    fun reinforceFaintStrokes(pixels: IntArray): IntArray {
        var translucentCount = 0
        var solidCount = 0
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a in 20..175) translucentCount++
            else if (a > 175) solidCount++
        }
        if (translucentCount == 0 || solidCount > translucentCount * 2) {
            return pixels
        }
        val out = pixels.clone()
        for (i in out.indices) {
            val px = out[i]
            val a = (px ushr 24) and 0xFF
            if (a in 20..210) {
                val boostedA = (a * 1.65f).toInt().coerceIn(a, 255)
                out[i] = (boostedA shl 24) or (px and 0x00FFFFFF)
            }
        }
        return out
    }

    /**
     * Generates a fallback circular emblem mask when an external drawable yields an empty
     * or completely transparent bitmap, preventing invisible icons on OLED backgrounds.
     */
    fun buildFallbackEmblemPixels(size: Int): IntArray {
        val out = IntArray(size * size)
        val cx = (size - 1) / 2f
        val cy = (size - 1) / 2f
        val outerR = size * 0.42f
        val innerRingR = size * 0.28f
        val ringHalfThick = size * 0.045f

        for (y in 0 until size) {
            val row = y * size
            val dy = y - cy
            for (x in 0 until size) {
                val dx = x - cx
                val r = sqrt(dx * dx + dy * dy)
                if (r <= outerR) {
                    val edgeFeather = ((outerR - r) / 1.4f).coerceIn(0f, 1f)
                    val a = (edgeFeather * 255f).toInt().coerceIn(0, 255)
                    val onRing = abs(r - innerRingR) <= ringHalfThick
                    val rgb = if (onRing) COLOR_ROSE_SILVER else COLOR_ILLUMINATED_PLUM
                    out[row + x] = (a shl 24) or rgb
                }
            }
        }
        return out
    }

    /**
     * Strips uniform-colored outer plates while keeping a strict safeguard against
     * wiping out thin-line symbols or bright white shapes (e.g. Snapchat).
     */
    fun stripOuterPlatePixels(pixels: IntArray, w: Int, h: Int): IntArray? {
        val preOpaqueRatio = pixels.count { ((it ushr 24) and 0xFF) >= 48 }.toFloat() / (w * h).toFloat()
        if (preOpaqueRatio < 0.44f) return null

        val rimColors = mutableListOf<Int>()
        val probeAngles = 12
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val maxR = min(w, h) * 0.5f

        for (i in 0 until probeAngles) {
            val ang = (i.toFloat() / probeAngles) * (Math.PI.toFloat() * 2f)
            val cosA = cos(ang)
            val sinA = sin(ang)
            var step = maxR
            while (step >= maxR * 0.64f) {
                val px = (cx + cosA * step).toInt().coerceIn(0, w - 1)
                val py = (cy + sinA * step).toInt().coerceIn(0, h - 1)
                val c = pixels[py * w + px]
                if (((c ushr 24) and 0xFF) >= 180) {
                    val innerStep = max(0f, step - 4f)
                    val ix = (cx + cosA * innerStep).toInt().coerceIn(0, w - 1)
                    val iy = (cy + sinA * innerStep).toInt().coerceIn(0, h - 1)
                    val cInner = pixels[iy * w + ix]
                    if (((cInner ushr 24) and 0xFF) >= 180 && colorDistanceRgb(c, cInner) <= 64) {
                        rimColors.add(c)
                    }
                    break
                }
                step -= 1.5f
            }
        }
        if (rimColors.size < 6) return null

        var bestRef = rimColors[0]
        var bestMatches = 0
        for (candidate in rimColors) {
            val matches = rimColors.count { colorDistanceRgb(candidate, it) <= 58 }
            if (matches > bestMatches) {
                bestMatches = matches
                bestRef = candidate
            }
        }
        if (bestMatches < (rimColors.size * 0.65f).toInt()) {
            return null
        }

        val out = pixels.clone()
        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>()

        fun canTraverse(idx: Int): Boolean {
            val c = pixels[idx]
            val a = (c ushr 24) and 0xFF
            return a < 48 || colorDistanceRgb(bestRef, c) <= 68
        }

        for (x in 0 until w) {
            val top = x
            val bot = (h - 1) * w + x
            if (!visited[top] && canTraverse(top)) { visited[top] = true; queue.addLast(top) }
            if (!visited[bot] && canTraverse(bot)) { visited[bot] = true; queue.addLast(bot) }
        }
        for (y in 0 until h) {
            val left = y * w
            val right = y * w + (w - 1)
            if (!visited[left] && canTraverse(left)) { visited[left] = true; queue.addLast(left) }
            if (!visited[right] && canTraverse(right)) { visited[right] = true; queue.addLast(right) }
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            out[idx] = 0
            val x = idx % w
            val y = idx / w
            if (x > 0 && !visited[idx - 1] && canTraverse(idx - 1)) {
                visited[idx - 1] = true; queue.addLast(idx - 1)
            }
            if (x < w - 1 && !visited[idx + 1] && canTraverse(idx + 1)) {
                visited[idx + 1] = true; queue.addLast(idx + 1)
            }
            if (y > 0 && !visited[idx - w] && canTraverse(idx - w)) {
                visited[idx - w] = true; queue.addLast(idx - w)
            }
            if (y < h - 1 && !visited[idx + w] && canTraverse(idx + w)) {
                visited[idx + w] = true; queue.addLast(idx + w)
            }
        }

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (!visited[idx]) {
                    val c = out[idx]
                    val a = (c ushr 24) and 0xFF
                    if (a > 40 && (visited[idx - 1] || visited[idx + 1] || visited[idx - w] || visited[idx + w])) {
                        val d = colorDistanceRgb(bestRef, c)
                        if (d in 69..96) {
                            val newA = ((d - 68) / 28f * a).toInt().coerceIn(0, a)
                            out[idx] = (newA shl 24) or (c and 0x00FFFFFF)
                        }
                    }
                }
            }
        }

        if (!hasUsableSilhouettePixels(out, w, h, minOpaqueRatio = 0.024f, maxOpaqueRatio = 0.89f, minSpanRatio = 0.22f)) {
            return null
        }
        return out
    }

    /**
     * Strips angular gradient border plates while ensuring thin inner icons are retained
     * cleanly whenever bounding box span stays meaningful.
     */
    fun stripGradientBorderPixels(pixels: IntArray, w: Int, h: Int): IntArray? {
        val sectors = 16
        val sectorColors = IntArray(sectors)
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val maxR = min(w, h) * 0.49f

        for (s in 0 until sectors) {
            val ang = (s.toFloat() / sectors) * (Math.PI.toFloat() * 2f)
            var found = 0
            var r = maxR
            while (r >= maxR * 0.35f) {
                val px = (cx + cos(ang) * r).toInt().coerceIn(0, w - 1)
                val py = (cy + sin(ang) * r).toInt().coerceIn(0, h - 1)
                val c = pixels[py * w + px]
                if (((c ushr 24) and 0xFF) >= 160) {
                    found = c
                    break
                }
                r -= 1.5f
            }
            sectorColors[s] = found
        }

        val luma = IntArray(w * h)
        for (i in 0 until w * h) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((r * 30 + g * 59 + b * 11) / 100)
        }

        val out = pixels.clone()
        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>()

        fun isBorderGradientBg(idx: Int): Boolean {
            val c = pixels[idx]
            if (((c ushr 24) and 0xFF) < 56) return true
            val x = idx % w
            val y = idx / w
            var ang = atan2((y - cy).toDouble(), (x - cx).toDouble()).toFloat()
            if (ang < 0f) ang += (Math.PI.toFloat() * 2f)
            val s = ((ang / (Math.PI.toFloat() * 2f)) * sectors).toInt().coerceIn(0, sectors - 1)
            val ref = sectorColors[s]
            if (((ref ushr 24) and 0xFF) < 120) return false
            val dist = colorDistanceRgb(c, ref)
            val edge = if (x in 1 until w - 1 && y in 1 until h - 1) {
                max(
                    abs(luma[idx - 1] - luma[idx + 1]),
                    abs(luma[idx - w] - luma[idx + w])
                )
            } else 0
            return dist <= 74 && edge < 28
        }

        for (x in 0 until w) {
            val t = x
            val b = (h - 1) * w + x
            if (!visited[t] && isBorderGradientBg(t)) { visited[t] = true; queue.addLast(t) }
            if (!visited[b] && isBorderGradientBg(b)) { visited[b] = true; queue.addLast(b) }
        }
        for (y in 0 until h) {
            val l = y * w
            val r = y * w + (w - 1)
            if (!visited[l] && isBorderGradientBg(l)) { visited[l] = true; queue.addLast(l) }
            if (!visited[r] && isBorderGradientBg(r)) { visited[r] = true; queue.addLast(r) }
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            out[idx] = 0
            val x = idx % w
            val y = idx / w
            if (x > 0 && !visited[idx - 1] && isBorderGradientBg(idx - 1)) {
                visited[idx - 1] = true; queue.addLast(idx - 1)
            }
            if (x < w - 1 && !visited[idx + 1] && isBorderGradientBg(idx + 1)) {
                visited[idx + 1] = true; queue.addLast(idx + 1)
            }
            if (y > 0 && !visited[idx - w] && isBorderGradientBg(idx - w)) {
                visited[idx - w] = true; queue.addLast(idx - w)
            }
            if (y < h - 1 && !visited[idx + w] && isBorderGradientBg(idx + w)) {
                visited[idx + w] = true; queue.addLast(idx + w)
            }
        }

        if (hasUsableSilhouettePixels(out, w, h, minOpaqueRatio = 0.022f, maxOpaqueRatio = 0.76f, minSpanRatio = 0.20f)) {
            return out
        }
        return null
    }

    /**
     * Renders Heartbeat Pulse · IRIUNAYA metallic pixel buffer with:
     * 1. High-contrast grayscale-to-metallic mapping preserving internal letters, strokes, and edges:
     *    dark recesses -> obsidian/dark wine (#1A0B12), bright strokes/letters/edges -> rose-silver (#FFD6E0),
     *    outer contour -> neon ruby (#FF1E56).
     * 2. Minimum-contrast fallback: if the icon is too transparent or too dark, forces an illuminated
     *    metallic plum base (#4A2536) with bright rose-silver bevel highlights and #FF1E56 neon contour.
     */
    fun shadeHeartbeatPulsePixels(
        srcPx: IntArray,
        w: Int,
        dist: FloatArray,
        luma: FloatArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        perimeterPoints: List<Pair<Int, Int>>
    ): IntArray {
        val metrics = analyzeContrast(srcPx, w, w)
        if (metrics.isTooTransparent) {
            val fallbackSrc = buildFallbackEmblemPixels(w)
            return shadeHeartbeatPulseFallbackEmblem(fallbackSrc, w)
        }

        val outPixels = IntArray(w * w)
        val lumaRange = metrics.lumaRange.coerceAtLeast(0.01f)
        val forceIlluminatedBase = metrics.isTooDarkOrFlatDark

        for (y in 0 until w) {
            val row = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(w - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val a = (srcPx[idx] ushr 24) and 0xFF
                if (a < 8) continue

                val pnx = nx[idx]
                val pny = ny[idx]
                val pnz = nz[idx]
                val d = dist[idx]

                val diffKey = max(0f, pnx * -0.58f + pny * -0.64f + pnz * 0.50f)
                val specKey = (pnx * -0.34f + pny * -0.38f + pnz * 0.86f).coerceAtLeast(0f).pow(20f)
                val fresnel = (1f - pnz).pow(2.0f)

                val diagWave = 0.5f + 0.5f * cos((x * 0.74f + y * 0.46f) * 0.11f)
                val fineBrush = 0.5f + 0.5f * sin((y * 1.18f + x * 0.24f) * 0.54f)
                val brushed = diagWave * 0.76f + fineBrush * 0.24f

                // Keep outer neon contour crisp and thin (~1.3px) so fine internal strokes never turn flat red
                if (d <= 1.32f) {
                    val rimMix = (specKey * 0.35f + fresnel * 0.18f).coerceIn(0f, 0.48f)
                    val r = 255
                    val g = (30f + (214f - 30f) * rimMix).toInt().coerceIn(0, 255)
                    val b = (86f + (224f - 86f) * rimMix).toInt().coerceIn(0, 255)
                    outPixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    continue
                }

                // Internal edge & local contrast detection across luminance and RGB channels
                var edgeScore = 0f
                var signedDetail = 0f
                if (x in 1 until w - 1 && y in 1 until w - 1) {
                    val idxL = row + (x - 1)
                    val idxR = row + (x + 1)
                    val idxU = yUp + x
                    val idxD = yDn + x

                    val aL = (srcPx[idxL] ushr 24) and 0xFF
                    val aR = (srcPx[idxR] ushr 24) and 0xFF
                    val aU = (srcPx[idxU] ushr 24) and 0xFF
                    val aD = (srcPx[idxD] ushr 24) and 0xFF

                    if (aL >= 24 && aR >= 24 && aU >= 24 && aD >= 24) {
                        val gradLuma = max(abs(luma[idxL] - luma[idxR]), abs(luma[idxU] - luma[idxD]))
                        val gradRgb = max(
                            colorDistanceRgb(srcPx[idxL], srcPx[idxR]),
                            colorDistanceRgb(srcPx[idxU], srcPx[idxD])
                        ) / 360f
                        edgeScore = max(gradLuma, gradRgb).coerceIn(0f, 1f)
                        val neighborAvgLuma = (luma[idxL] + luma[idxR] + luma[idxU] + luma[idxD]) * 0.25f
                        signedDetail = (luma[idx] - neighborAvgLuma).coerceIn(-0.5f, 0.5f)
                    }
                }

                if (forceIlluminatedBase) {
                    // Fallback minimum-contrast metallic plum base (#4A2536) -> rose-silver highlight (#FFD6E0)
                    val t = (0.34f + brushed * 0.16f + diffKey * 0.26f + edgeScore * 0.30f + specKey * 0.42f + fresnel * 0.14f)
                        .coerceIn(0.28f, 1f)
                    outPixels[idx] = (a shl 24) or interpolateHeartbeatMetallicRgb(t, minFloor = 0.26f)
                } else {
                    val normL = if (metrics.isNearlyFlat) {
                        if (metrics.maxLuma > 0.65f) 0.78f else 0.45f
                    } else {
                        ((luma[idx] - metrics.minLuma) / lumaRange).coerceIn(0f, 1f)
                    }

                    // High-contrast mapping:
                    // - Dark pixels & dark engraved strokes push toward 0.0 (#1A0B12 obsidian-wine)
                    // - Bright pixels, letters & raised edges push toward 1.0 (#FFD6E0 metallic rose-silver)
                    val baseTone = when {
                        normL < 0.26f && signedDetail <= 0.02f -> normL * 0.55f
                        normL > 0.62f || signedDetail > 0.06f -> (0.58f + normL * 0.42f + edgeScore * 0.24f)
                        else -> 0.18f + normL * 0.54f + edgeScore * 0.22f
                    }
                    val detailShift = when {
                        signedDetail < -0.05f -> signedDetail * 0.90f // sharpen dark internal grooves/eyes
                        signedDetail > 0.04f -> signedDetail * 0.85f  // sharpen bright strokes/letters
                        else -> edgeScore * 0.14f
                    }
                    val metallicPos = (
                        baseTone +
                            detailShift +
                            (brushed - 0.5f) * 0.10f +
                            diffKey * 0.12f +
                            specKey * 0.34f
                        ).coerceIn(0f, 1f)

                    outPixels[idx] = (a shl 24) or interpolateHeartbeatMetallicRgb(metallicPos, minFloor = 0f)
                }
            }
        }

        // Paint razor-sharp neon ruby (#FF1E56) strictly on outermost perimeter boundary
        for ((px, py) in perimeterPoints) {
            val idx = py * w + px
            val a = (srcPx[idx] ushr 24) and 0xFF
            if (a >= 48) {
                outPixels[idx] = (a shl 24) or COLOR_NEON_RUBY
            }
        }

        return outPixels
    }

    private fun shadeHeartbeatPulseFallbackEmblem(fallbackSrc: IntArray, w: Int): IntArray {
        val out = IntArray(w * w)
        for (y in 0 until w) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val px = fallbackSrc[idx]
                val a = (px ushr 24) and 0xFF
                if (a < 8) continue
                val rgb = px and 0x00FFFFFF
                val isEdge = x == 0 || x == w - 1 || y == 0 || y == w - 1 ||
                    ((fallbackSrc[row + x - 1] ushr 24) and 0xFF) < 48 ||
                    ((fallbackSrc[row + x + 1] ushr 24) and 0xFF) < 48 ||
                    ((fallbackSrc[(y - 1) * w + x] ushr 24) and 0xFF) < 48 ||
                    ((fallbackSrc[(y + 1) * w + x] ushr 24) and 0xFF) < 48
                if (isEdge) {
                    out[idx] = (a shl 24) or COLOR_NEON_RUBY
                } else if (rgb == COLOR_ROSE_SILVER) {
                    out[idx] = (a shl 24) or COLOR_ROSE_SILVER
                } else {
                    val diag = 0.5f + 0.5f * cos((x * 0.74f + y * 0.46f) * 0.11f)
                    val t = (0.30f + diag * 0.16f).coerceIn(0.28f, 0.60f)
                    out[idx] = (a shl 24) or interpolateHeartbeatMetallicRgb(t, minFloor = 0.28f)
                }
            }
        }
        return out
    }

    /**
     * Multi-stop Heartbeat metallic gradient:
     * 0.00 -> #1A0B12 (obsidian dark wine)
     * 0.30 -> #4A2536 (illuminated metallic plum)
     * 0.65 -> #B83B68 (brushed ruby metallic midtone)
     * 1.00 -> #FFD6E0 (rose-silver highlight)
     */
    fun interpolateHeartbeatMetallicRgb(tRaw: Float, minFloor: Float = 0f): Int {
        val t = tRaw.coerceIn(minFloor, 1f)
        val r: Float
        val g: Float
        val b: Float
        when {
            t < 0.30f -> {
                val u = t / 0.30f
                r = 26f + (74f - 26f) * u
                g = 11f + (37f - 11f) * u
                b = 18f + (54f - 18f) * u
            }
            t < 0.65f -> {
                val u = (t - 0.30f) / 0.35f
                r = 74f + (184f - 74f) * u
                g = 37f + (59f - 37f) * u
                b = 54f + (104f - 54f) * u
            }
            else -> {
                val u = (t - 0.65f) / 0.35f
                r = 184f + (255f - 184f) * u
                g = 59f + (214f - 59f) * u
                b = 104f + (224f - 104f) * u
            }
        }
        val ri = r.toInt().coerceIn(0, 255)
        val gi = g.toInt().coerceIn(0, 255)
        val bi = b.toInt().coerceIn(0, 255)
        return (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * Computes thin ECG geometry strictly in the lower floor band so the waveform peak
     * never overlaps or erases the bottom edge of the icon silhouette.
     */
    fun computeStaticEcgLayout(
        canvasSize: Int,
        iconBottomY: Float
    ): EcgLayout {
        val s = canvasSize.toFloat()
        val amp = s * 0.036f
        // Ensure even the tallest R-peak (baselineY - amp) stays cleanly below iconBottomY
        val minSafeBaseline = iconBottomY + amp + s * 0.015f
        val baselineY = minSafeBaseline.coerceIn(s * 0.80f, s * 0.875f)
        return EcgLayout(
            baselineY = baselineY,
            maxPeakUpwardAmplitude = amp,
            highestPeakY = baselineY - amp,
            glowStrokeWidth = 2.0f,
            coreStrokeWidth = 1.15f
        )
    }

    /**
     * Computes live animated ECG coordinates for ElectricIconTouchFrame.dispatchDraw
     * so the pulsing line tracks the lower floor zone below the icon symbol.
     */
    fun computeDynamicEcgLayout(
        cy: Float,
        baseIconRadius: Float,
        scaleFactor: Float,
        density: Float,
        beatPulse: Float,
        chargeLevel: Float,
        overloadSpike: Float
    ): EcgLayout {
        val ecgY = cy + baseIconRadius * 0.72f * scaleFactor
        val ecgAmp = baseIconRadius * (
            0.055f +
                0.045f * beatPulse +
                0.025f * chargeLevel +
                0.070f * overloadSpike
            )
        return EcgLayout(
            baselineY = ecgY,
            maxPeakUpwardAmplitude = ecgAmp,
            highestPeakY = ecgY - ecgAmp,
            glowStrokeWidth = (1.55f + 0.65f * beatPulse + 0.90f * overloadSpike) * density,
            coreStrokeWidth = (0.85f + 0.25f * beatPulse + 0.35f * overloadSpike) * density
        )
    }
}
