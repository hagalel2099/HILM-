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

    const val COLOR_OBSIDIAN_WINE = 0x20060F
    const val COLOR_DARK_RUBY = 0x800F2F
    const val COLOR_CRIMSON_RUBY = 0xC9184A
    const val COLOR_ROSE_SILVER = 0xFFB3C1
    const val COLOR_NEON_RUBY = 0xFF2A5F
    const val COLOR_ILLUMINATED_PLUM = 0x62122B

    const val HEARTBEAT_MAX_MICRO_HEARTS = 2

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
                    val rgb = if (onRing) COLOR_CRIMSON_RUBY else COLOR_DARK_RUBY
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
     * 1. Sculpted dark brushed ruby-red metal (#800F2F -> #C9184A) with deep wine recesses (#20060F),
     *    sharp edge/luminance preservation for internal glyphs, tiny secondary rose specular glints,
     *    and vibrant neon red outer contour (#FF2A5F).
     * 2. Minimum-contrast fallback: if the icon is too transparent or too dark, forces an illuminated
     *    dark ruby metallic base (#62122B -> #800F2F) with crisp #FF2A5F neon contour.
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
                val specKey = (pnx * -0.34f + pny * -0.38f + pnz * 0.86f).coerceAtLeast(0f).pow(24f)
                val fresnel = (1f - pnz).pow(2.1f)

                val diagWave = 0.5f + 0.5f * cos((x * 0.74f + y * 0.46f) * 0.11f)
                val fineBrush = 0.5f + 0.5f * sin((y * 1.18f + x * 0.24f) * 0.54f)
                val brushed = diagWave * 0.76f + fineBrush * 0.24f

                // Razor-crisp neon red contour (#FF2A5F) hugging only the outer bevel
                if (d <= 1.25f) {
                    val rimGlint = (specKey * 0.28f + fresnel * 0.12f).coerceIn(0f, 0.30f)
                    val r = 255
                    val g = (42f + (179f - 42f) * rimGlint).toInt().coerceIn(0, 255)
                    val b = (95f + (193f - 95f) * rimGlint).toInt().coerceIn(0, 255)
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
                    // Fallback minimum-contrast dark ruby metallic base (#62122B -> #C9184A)
                    val t = (0.32f + brushed * 0.16f + diffKey * 0.26f + edgeScore * 0.28f + specKey * 0.34f + fresnel * 0.12f)
                        .coerceIn(0.28f, 0.96f)
                    val baseRgb = interpolateHeartbeatMetallicRgb(t, minFloor = 0.28f)
                    val glint = (specKey * 0.45f).coerceIn(0f, 0.35f)
                    outPixels[idx] = (a shl 24) or blendRoseSpecularGlint(baseRgb, glint)
                } else {
                    val normL = if (metrics.isNearlyFlat) {
                        if (metrics.maxLuma > 0.65f) 0.72f else 0.44f
                    } else {
                        ((luma[idx] - metrics.minLuma) / lumaRange).coerceIn(0f, 1f)
                    }

                    // High-definition ruby contrast curve preserving intricate internal details:
                    // - Dark recesses -> deep obsidian-ruby (#20060F .. #580A20)
                    // - Midtones -> brushed dark ruby (#800F2F)
                    // - Bright internal glyphs & strokes -> luminous crimson ruby (#C9184A .. #EC3B6D)
                    val baseTone = when {
                        normL < 0.26f && signedDetail <= 0.02f -> normL * 0.58f
                        normL > 0.60f || signedDetail > 0.05f -> 0.54f + normL * 0.36f + edgeScore * 0.20f
                        else -> 0.24f + normL * 0.48f + edgeScore * 0.18f
                    }
                    val detailShift = when {
                        signedDetail < -0.04f -> signedDetail * 0.95f
                        signedDetail > 0.04f -> signedDetail * 0.80f
                        else -> edgeScore * 0.12f
                    }
                    val metallicPos = (
                        baseTone +
                            detailShift +
                            (brushed - 0.5f) * 0.11f +
                            diffKey * 0.14f +
                            specKey * 0.30f
                        ).coerceIn(0f, 1f)

                    val baseRgb = interpolateHeartbeatMetallicRgb(metallicPos, minFloor = 0f)
                    // Reserve soft rose tint strictly for crisp specular highlights & raised stroke ridges
                    val secondaryRoseGlint = (
                        specKey * 0.52f +
                            (if (signedDetail > 0.07f && edgeScore > 0.18f) edgeScore * 0.18f else 0f)
                        ).coerceIn(0f, 0.42f)
                    outPixels[idx] = (a shl 24) or blendRoseSpecularGlint(baseRgb, secondaryRoseGlint)
                }
            }
        }

        // Paint razor-sharp neon red (#FF2A5F) strictly on outermost perimeter boundary
        for ((px, py) in perimeterPoints) {
            val idx = py * w + px
            val a = (srcPx[idx] ushr 24) and 0xFF
            if (a >= 48) {
                outPixels[idx] = (a shl 24) or COLOR_NEON_RUBY
            }
        }

        return outPixels
    }

    private fun blendRoseSpecularGlint(baseRgb: Int, factor: Float): Int {
        if (factor <= 0.01f) return baseRgb
        val f = factor.coerceIn(0f, 0.45f)
        val br = (baseRgb ushr 16) and 0xFF
        val bg = (baseRgb ushr 8) and 0xFF
        val bb = baseRgb and 0xFF
        val r = (br + (255 - br) * f).toInt().coerceIn(0, 255)
        val g = (bg + (179 - bg) * f).toInt().coerceIn(0, 255)
        val b = (bb + (193 - bb) * f).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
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
                } else if (rgb == COLOR_CRIMSON_RUBY) {
                    out[idx] = (a shl 24) or COLOR_CRIMSON_RUBY
                } else {
                    val diag = 0.5f + 0.5f * cos((x * 0.74f + y * 0.46f) * 0.11f)
                    val t = (0.30f + diag * 0.18f).coerceIn(0.28f, 0.65f)
                    out[idx] = (a shl 24) or interpolateHeartbeatMetallicRgb(t, minFloor = 0.28f)
                }
            }
        }
        return out
    }

    /**
     * Multi-stop Heartbeat metallic gradient (dark ruby metal core):
     * 0.00 -> #20060F (deep ruby-obsidian groove)
     * 0.30 -> #800F2F (dark brushed ruby steel)
     * 0.75 -> #C9184A (luminous crimson ruby metal)
     * 1.00 -> #EC3B6D (bright ruby specular ridge)
     */
    fun interpolateHeartbeatMetallicRgb(tRaw: Float, minFloor: Float = 0f): Int {
        val t = tRaw.coerceIn(minFloor, 1f)
        val r: Float
        val g: Float
        val b: Float
        when {
            t < 0.30f -> {
                val u = t / 0.30f
                r = 32f + (128f - 32f) * u
                g = 6f + (15f - 6f) * u
                b = 15f + (47f - 15f) * u
            }
            t < 0.75f -> {
                val u = (t - 0.30f) / 0.45f
                r = 128f + (201f - 128f) * u
                g = 15f + (24f - 15f) * u
                b = 47f + (74f - 47f) * u
            }
            else -> {
                val u = (t - 0.75f) / 0.25f
                r = 201f + (236f - 201f) * u
                g = 24f + (59f - 24f) * u
                b = 74f + (109f - 74f) * u
            }
        }
        val ri = r.toInt().coerceIn(0, 255)
        val gi = g.toInt().coerceIn(0, 255)
        val bi = b.toInt().coerceIn(0, 255)
        return (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * Computes thin, subtle ECG geometry strictly in the lower floor band so the waveform peak
     * never overlaps or competes with the bottom edge of the icon silhouette.
     */
    fun computeStaticEcgLayout(
        canvasSize: Int,
        iconBottomY: Float
    ): EcgLayout {
        val s = canvasSize.toFloat()
        val amp = s * 0.030f
        // Ensure even the tallest R-peak (baselineY - amp) stays cleanly below iconBottomY
        val minSafeBaseline = iconBottomY + amp + s * 0.014f
        val baselineY = minSafeBaseline.coerceIn(s * 0.81f, s * 0.88f)
        return EcgLayout(
            baselineY = baselineY,
            maxPeakUpwardAmplitude = amp,
            highestPeakY = baselineY - amp,
            glowStrokeWidth = 1.45f,
            coreStrokeWidth = 0.95f
        )
    }

    /**
     * Computes live animated ECG coordinates for ElectricIconTouchFrame.dispatchDraw
     * so the subtle pulsing hairline tracks the lower floor zone below the icon symbol.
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
        val ecgY = cy + baseIconRadius * 0.74f * scaleFactor
        val ecgAmp = baseIconRadius * (
            0.048f +
                0.038f * beatPulse +
                0.022f * chargeLevel +
                0.062f * overloadSpike
            )
        return EcgLayout(
            baselineY = ecgY,
            maxPeakUpwardAmplitude = ecgAmp,
            highestPeakY = ecgY - ecgAmp,
            glowStrokeWidth = (1.15f + 0.45f * beatPulse + 0.65f * overloadSpike) * density,
            coreStrokeWidth = (0.75f + 0.20f * beatPulse + 0.25f * overloadSpike) * density
        )
    }
}
