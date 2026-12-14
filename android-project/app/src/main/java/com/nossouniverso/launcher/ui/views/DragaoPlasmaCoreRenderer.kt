package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSkinSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hybrid raster + articulated mesh renderer for the built-in DRAGÃO BEBÊ DE PLASMA core skin.
 *
 * Uses the high-resolution reference artwork (R.drawable.core_skin_dragao_plasma) centered
 * across 88% of the component's useful area (with zero circular clipPath), pre-processed via
 * black-to-alpha keying and rendered with BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER onto
 * a 16x16 articulated drawBitmapMesh so:
 * - Head and central torso (x in 0.34..0.66, y in 0.15..0.72) remain 100% rigid
 * - Wings (x < 0.34 or x > 0.66, y < 0.65) perform continuous sinusoidal wingbeats + subtle
 *   inward horizontal contraction proportional to abs(x - 0.5)
 * - Tail (y > 0.72) performs continuous sinusoidal horizontal pendulum undulation
 * - "Sobrecarga de Plasma" tap reaction (650ms): 80ms scale recoil (0.94f) -> -18dp jump &
 *   scale 1.07f apex with 2 fast wide wingbeats and tail whip, apex white-cyan orb flash
 *   (#FFFFFF -> #00F5D4), 4 curved cyan/violet electric bolts around claws and wingtips,
 *   and a smooth expanding shockwave ring fading cleanly back to levitation.
 */
internal class DragaoPlasmaCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.DRAGAO_PLASMA_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class StellarSparkSeed(
        val angleRad: Float,
        val radialRatio: Float,
        val driftSpeed: Float,
        val twinkleSpeed: Float,
        val phase: Float,
        val sizeScale: Float,
        val tintKind: Int // 0 = cyan, 1 = violet, 2 = white-cyan
    )

    private val density: Float = context.resources.displayMetrics.density.coerceAtLeast(1f)

    private val stellarSparks = List(22) { i ->
        StellarSparkSeed(
            angleRad = i * 2.3999632f,
            radialRatio = 0.48f + ((i * 5) % 11) * 0.048f,
            driftSpeed = 0.24f + (i % 5) * 0.08f,
            twinkleSpeed = 1.5f + (i % 4) * 0.55f,
            phase = (i * 0.157f) % 1f,
            sizeScale = 0.65f + (i % 4) * 0.22f,
            tintKind = when {
                i % 4 == 0 -> 2
                i % 2 == 1 -> 1
                else -> 0
            }
        )
    }

    private val sourceBitmap: Bitmap? = decodeSourceArtwork(context)
    private var processedDragonBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0

    // Pre-allocated 16x16 articulated mesh vertex buffer (17 * 17 * 2 = 578 floats, zero per-frame alloc)
    private val meshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private val tipWork = FloatArray(2)
    private val boltPaths = Array(BOLT_COUNT) { Path() }

    private val dragonDestRect = RectF()
    private val batteryRect = RectF()

    private val dragonBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SRC_OVER
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
        }
    }

    private val orbHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val orbCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val orbFlashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val pulseRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val boltGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val boltCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val batteryArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedOrbCx: Float = -1f
    private var cachedOrbCy: Float = -1f
    private var cachedOrbR: Float = -1f
    private var cachedCyan: Int = 0
    private var cachedViolet: Int = 0

    private var plasmaAuraShader: RadialGradient? = null
    private var plasmaCoreShader: RadialGradient? = null
    private var plasmaFlashShader: RadialGradient? = null

    private var lastElapsedMs: Float = -1f
    private var flightPhaseSec: Float = 0f

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        cachedOrbR = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedCyan = 0
        lastElapsedMs = -1f
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.18f, cy + coreR * 1.18f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.88f
    }

    private fun decodeSourceArtwork(context: Context): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.core_skin_dragao_plasma,
                opts
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts pure black (#000000) background pixels to clean alpha transparency (convertBlackToAlpha)
     * with a soft outer border feather mask so BlendMode.SRC_OVER renders solid obsidian scales and
     * vibrant plasma over any wallpaper without rectangular seams or washed-out opacity.
     */
    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedDragonBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val src = sourceBitmap?.takeIf { !it.isRecycled } ?: return
        val scaled = Bitmap.createScaledBitmap(src, targetPx, targetPx, true)
        val total = targetPx * targetPx
        val pixels = IntArray(total)
        scaled.getPixels(pixels, 0, targetPx, 0, 0, targetPx, targetPx)

        val center = (targetPx - 1) * 0.5f
        val invHalf = 1f / max(1f, targetPx * 0.5f)
        val featherStart = 0.940f
        val featherEnd = 0.998f
        val featherSpan = featherEnd - featherStart

        for (y in 0 until targetPx) {
            val dy = (y - center) * invHalf
            val absDy = abs(dy)
            val rowOffset = y * targetPx
            for (x in 0 until targetPx) {
                val dx = (x - center) * invHalf
                val absDx = abs(dx)
                val boxEdge = max(absDx, absDy)
                val radial = sqrt(dx * dx + dy * dy)
                val edgeMetric = max(boxEdge, radial * 0.86f)

                val edgeMask = when {
                    edgeMetric >= featherEnd -> 0f
                    edgeMetric <= featherStart -> 1f
                    else -> {
                        val t = (edgeMetric - featherStart) / featherSpan
                        0.5f + 0.5f * cos(t * PI.toFloat())
                    }
                }

                if (edgeMask <= 0.002f) {
                    pixels[rowOffset + x] = 0
                    continue
                }

                val c = pixels[rowOffset + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val peak = max(r, max(g, b)) / 255f
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val energy = max(peak * 0.92f, luma)

                // Clean black-to-alpha extraction: #000000 -> 0 alpha, obsidian scales -> solid 255
                val lumAlpha = when {
                    energy <= 0.022f -> 0f
                    energy >= 0.132f -> 1f
                    else -> {
                        val u = (energy - 0.022f) / (0.132f - 0.022f)
                        (u * u * (3f - 2f * u)).pow(0.64f)
                    }
                }

                val finalAlpha = (255f * edgeMask * lumAlpha).toInt().coerceIn(0, 255)
                if (finalAlpha <= 1) {
                    pixels[rowOffset + x] = 0
                } else {
                    val boost = if (lumAlpha in 0.06f..0.98f) {
                        min(1.28f, 1f / lumAlpha.pow(0.22f))
                    } else {
                        1f
                    }
                    val outR = (r * boost).toInt().coerceIn(0, 255)
                    val outG = (g * boost).toInt().coerceIn(0, 255)
                    val outB = (b * boost).toInt().coerceIn(0, 255)
                    pixels[rowOffset + x] = (finalAlpha shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, targetPx, 0, 0, targetPx, targetPx)
        if (scaled !== src) {
            scaled.recycle()
        }
        processedDragonBitmap?.recycle()
        processedDragonBitmap = outBitmap
        processedTargetPx = targetPx
    }

    private fun ensurePlasmaShaders(
        orbCx: Float,
        orbCy: Float,
        orbR: Float,
        cyan: Int,
        violet: Int
    ) {
        if (cachedOrbCx == orbCx &&
            cachedOrbCy == orbCy &&
            cachedOrbR == orbR &&
            cachedCyan == cyan &&
            cachedViolet == violet
        ) {
            return
        }
        cachedOrbCx = orbCx
        cachedOrbCy = orbCy
        cachedOrbR = orbR
        cachedCyan = cyan
        cachedViolet = violet

        plasmaAuraShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 2.55f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 195),
                withColorAlpha(cyan, 190),
                withColorAlpha(violet, 140),
                withColorAlpha(violet, 45),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.24f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )

        plasmaCoreShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 1.15f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 235),
                withColorAlpha(cyan, 200),
                withColorAlpha(violet, 115),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )

        plasmaFlashShader = RadialGradient(
            orbCx,
            orbCy,
            max(1f, orbR * 2.40f),
            intArrayOf(
                withColorAlpha(Color.WHITE, 255),
                withColorAlpha(Color.WHITE, 230),
                withColorAlpha(cyan, 225),
                withColorAlpha(violet, 110),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.20f, 0.48f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val minDim = state.minDim
        if (minDim <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val pulse = state.pulse
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth
        val cfg = spec.dragaoPlasmaBodyOrDefault()

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
        if (processedDragonBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val dragonBmp = processedDragonBitmap ?: return

        val cyan = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.plasmaCyanColor
        }
        val violet = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.plasmaVioletColor
        }

        val isLowBattery = state.batteryLevelPercent < 20 && !state.isCharging
        val motionSpeedMul = if (isLowBattery) 0.45f else 1.0f
        val energyBatteryMul = if (isLowBattery) 0.55f else 1.0f

        if (!staticFrame) {
            if (lastElapsedMs < 0f || elapsedMs < lastElapsedMs) {
                lastElapsedMs = elapsedMs
            } else {
                val deltaSec = ((elapsedMs - lastElapsedMs).coerceIn(0f, 100f)) / 1000f
                lastElapsedMs = elapsedMs
                flightPhaseSec = (flightPhaseSec + deltaSec * motionSpeedMul) % 3600f
            }
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul * energyBatteryMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val tSec = elapsedMs / 1000f

        // 88% of component's useful area, zero circular clipPath
        val drawHalf = minDim * 0.44f
        val drawSize = drawHalf * 2f
        val destLeft = cx - drawHalf
        val destTop = cy - drawHalf
        dragonDestRect.set(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        // Normalized center of the plasma sphere held between the claws: (0.409, 0.599)
        val orbCx = cx - drawHalf * 0.182f
        val orbCy = cy + drawHalf * 0.198f
        val orbR = drawHalf * 0.195f

        ensurePlasmaShaders(orbCx, orbCy, orbR, cyan, violet)

        // "Sobrecarga de Plasma" click reaction (650ms)
        val tapElapsed = state.tapBurstElapsedMs
        val hasOverload = !staticFrame && tapElapsed >= 0f && tapElapsed < CLICK_OVERLOAD_DURATION_MS

        var clickScale = 1f
        var clickOffsetY = 0f
        var jumpApexEnv = 0f
        var burstActive = false
        var burstProgress = 0f
        var burstFlapEnv = 0f
        var warpedJump = 0f

        if (hasOverload) {
            if (tapElapsed <= RECOIL_DURATION_MS) {
                // First 80ms: elastic recoil down to scale = 0.94f
                val p1 = (tapElapsed / RECOIL_DURATION_MS).coerceIn(0f, 1f)
                val s1 = 0.5f - 0.5f * cos(p1 * PI.toFloat())
                clickScale = 1.0f - 0.06f * s1
            } else {
                // 80ms..650ms: explosive upward leap (-18dp, scale = 1.07f at apex) + smooth settle
                burstActive = true
                burstProgress = ((tapElapsed - RECOIL_DURATION_MS) /
                    (CLICK_OVERLOAD_DURATION_MS - RECOIL_DURATION_MS)).coerceIn(0f, 1f)
                warpedJump = 1f - (1f - burstProgress).pow(1.65f)
                jumpApexEnv = 0.5f - 0.5f * cos(warpedJump * (2.0 * PI).toFloat())
                burstFlapEnv = sin(burstProgress * PI.toFloat()).coerceIn(0f, 1f)
                clickOffsetY = -18f * density * jumpApexEnv
                clickScale = if (warpedJump <= 0.5f) {
                    val k = 0.5f - 0.5f * cos((warpedJump / 0.5f) * PI.toFloat())
                    0.94f + (1.07f - 0.94f) * k
                } else {
                    val k = 0.5f - 0.5f * cos(((warpedJump - 0.5f) / 0.5f) * PI.toFloat())
                    1.07f - (1.07f - 1.00f) * k
                }
            }
        }

        // Smooth ambient levitation & micro-tilt (slows smoothly when battery < 20%)
        val levPeriodSec = max(1.4f, cfg.levitationPeriodMs / 1000f)
        val levWave = if (staticFrame) 0f else sin((flightPhaseSec / levPeriodSec) * (2.0 * PI).toFloat())
        val tiltWave = if (staticFrame) {
            0f
        } else {
            sin((flightPhaseSec / (levPeriodSec * 1.32f)) * (2.0 * PI).toFloat() + 0.65f)
        }
        val levOffsetY = -levWave * drawHalf * 0.036f + clickOffsetY
        val tiltDeg = tiltWave * 2.1f + jumpApexEnv * 1.8f

        val breathWave = if (staticFrame) {
            0f
        } else {
            sin((flightPhaseSec / max(1.8f, spec.breathPeriodMs / 1000f)) * (2.0 * PI).toFloat())
        }
        val breathScale = 1.0f + 0.014f * breathWave
        val pressScale = if (state.isPressed && !hasOverload) 0.955f else 1f
        val totalScale = breathScale * pressScale * clickScale

        // Compute articulated 16x16 wing/tail mesh with rigid head & torso
        val ambientFlapPhase = flightPhaseSec * 3.25f
        val ambientTailPhase = flightPhaseSec * 2.55f
        updateArticulatedMesh(
            left = destLeft,
            top = destTop,
            drawSize = drawSize,
            staticFrame = staticFrame,
            ambientFlapPhase = ambientFlapPhase,
            ambientTailPhase = ambientTailPhase,
            burstActive = burstActive,
            burstFlapEnv = burstFlapEnv,
            burstProgress = burstProgress
        )

        // Peak flash & lightning intensity concentrated at the jump apex
        val apexFlashIntensity = if (burstActive) {
            val d = (warpedJump - 0.49f) / 0.17f
            (exp(-d * d) * jumpApexEnv.pow(0.45f)).coerceIn(0f, 1f)
        } else {
            0f
        }

        // 1. Floating Dragon Transform (Levitation + Impulse Scale + Rigid Body Mesh)
        canvas.save()
        canvas.translate(0f, levOffsetY)
        canvas.rotate(tiltDeg, cx, cy)
        canvas.scale(totalScale, totalScale, cx, cy)

        // 1a. Soft plasma aura behind claws' sphere
        val backGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((80f + 44f * pulse + 125f * voiceAmp + 105f * apexFlashIntensity) * glowFactor)
                .toInt()
                .coerceIn(22, 245),
            stealth
        )
        if (backGlowAlpha > 3) {
            orbHaloPaint.shader = plasmaAuraShader
            orbHaloPaint.alpha = backGlowAlpha
            val haloR = orbR * (2.05f + 0.34f * pulse + 0.65f * voiceAmp + 0.72f * apexFlashIntensity)
            canvas.drawCircle(orbCx, orbCy, haloR, orbHaloPaint)
            orbHaloPaint.shader = null
        }

        // 1b. Articulated 16x16 Dragon Bitmap Mesh via BlendMode.SRC_OVER / PorterDuff.Mode.SRC_OVER
        dragonBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        dragonBitmapPaint.alpha = if (stealth) 205 else 255
        canvas.drawBitmapMesh(
            dragonBmp,
            MESH_COLS,
            MESH_ROWS,
            meshVerts,
            0,
            null,
            0,
            dragonBitmapPaint
        )

        // 1c. Dynamic cyan & violet energy pulsing directly over the claws' sphere
        val coreGlowAlpha = StealthVisualPalette.scaleAlpha(
            ((78f + 54f * pulse + 145f * voiceAmp + 115f * apexFlashIntensity) * glowFactor)
                .toInt()
                .coerceIn(20, 255),
            stealth
        )
        if (coreGlowAlpha > 3) {
            orbCorePaint.shader = plasmaCoreShader
            orbCorePaint.alpha = coreGlowAlpha
            val coreGlowR = orbR * (0.98f + 0.14f * pulse + 0.36f * voiceAmp + 0.42f * apexFlashIntensity)
            canvas.drawCircle(orbCx, orbCy, coreGlowR, orbCorePaint)
            orbCorePaint.shader = null
        }

        // 1d. Apex Overload Discharge: intense white-cyan flash (#FFFFFF -> #00F5D4) + 4 curved electric bolts + shockwave
        if (burstActive) {
            if (apexFlashIntensity > 0.02f) {
                val flashAlpha = (255f * apexFlashIntensity * min(1.2f, glowFactor)).toInt().coerceIn(0, 255)
                if (flashAlpha > 3) {
                    orbFlashPaint.shader = plasmaFlashShader
                    orbFlashPaint.alpha = flashAlpha
                    val flashR = orbR * (1.20f + 1.18f * warpedJump)
                    canvas.drawCircle(orbCx, orbCy, flashR, orbFlashPaint)
                    orbFlashPaint.shader = null
                }

                // Compute animated wingtip world positions so wingtip lightning follows the flapping tips
                sampleArticulatedPoint(
                    u = LEFT_WINGTIP_U,
                    v = LEFT_WINGTIP_V,
                    left = destLeft,
                    top = destTop,
                    drawSize = drawSize,
                    staticFrame = staticFrame,
                    ambientFlapPhase = ambientFlapPhase,
                    ambientTailPhase = ambientTailPhase,
                    burstActive = burstActive,
                    burstFlapEnv = burstFlapEnv,
                    burstProgress = burstProgress,
                    outXY = tipWork
                )
                val leftTipX = tipWork[0]
                val leftTipY = tipWork[1]

                sampleArticulatedPoint(
                    u = RIGHT_WINGTIP_U,
                    v = RIGHT_WINGTIP_V,
                    left = destLeft,
                    top = destTop,
                    drawSize = drawSize,
                    staticFrame = staticFrame,
                    ambientFlapPhase = ambientFlapPhase,
                    ambientTailPhase = ambientTailPhase,
                    burstActive = burstActive,
                    burstFlapEnv = burstFlapEnv,
                    burstProgress = burstProgress,
                    outXY = tipWork
                )
                val rightTipX = tipWork[0]
                val rightTipY = tipWork[1]

                drawOverloadElectricBolts(
                    canvas = canvas,
                    orbCx = orbCx,
                    orbCy = orbCy,
                    orbR = orbR,
                    leftTipX = leftTipX,
                    leftTipY = leftTipY,
                    rightTipX = rightTipX,
                    rightTipY = rightTipY,
                    drawHalf = drawHalf,
                    tapElapsedMs = tapElapsed,
                    tapSeed = state.tapSequenceCount,
                    intensity = apexFlashIntensity,
                    cyan = cyan,
                    violet = violet,
                    glowFactor = glowFactor
                )
            }

            // Smooth circular shockwave ring fading cleanly outward from apex to end of 650ms burst
            if (warpedJump > 0.24f) {
                val shockP = ((warpedJump - 0.24f) / 0.76f).coerceIn(0f, 1f)
                val ease = 1f - (1f - shockP).pow(2.25f)
                val fade = (1f - shockP).pow(1.42f)
                val ringR = orbR * (0.95f + 3.45f * ease)
                val ringColor = lerpRgb(cyan, Color.WHITE, 0.35f * (1f - shockP))
                pulseRingPaint.strokeWidth = max(1.6f, minDim * 0.017f * (1f - 0.55f * shockP))
                pulseRingPaint.color = withColorAlpha(ringColor, (238f * fade).toInt().coerceIn(0, 255))
                canvas.drawCircle(orbCx, orbCy, ringR, pulseRingPaint)

                val secondaryRingR = orbR * (0.72f + 2.45f * ease)
                pulseRingPaint.strokeWidth = max(1.0f, minDim * 0.0085f)
                pulseRingPaint.color = withColorAlpha(violet, (195f * fade).toInt().coerceIn(0, 255))
                canvas.drawCircle(orbCx, orbCy, secondaryRingR, pulseRingPaint)
            }
        }

        canvas.restore()

        // 2. Floating cyan & violet stellar sparks around the dragon
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawFloatingStellarSparks(
                canvas = canvas,
                cx = cx,
                cy = cy + levOffsetY * 0.45f,
                half = drawHalf,
                tSec = tSec,
                cyan = cyan,
                violet = violet,
                overloadBoost = apexFlashIntensity,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 3. Discreet Battery Telemetry Arc
        if (state.isCharging || isLowBattery) {
            val arcR = minDim * 0.445f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 74 + (44 * pulse).toInt() else 66 + (38 * pulse).toInt()
            batteryArcPaint.strokeWidth = max(1.4f, minDim * 0.0085f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun sampleArticulatedPoint(
        u: Float,
        v: Float,
        left: Float,
        top: Float,
        drawSize: Float,
        staticFrame: Boolean,
        ambientFlapPhase: Float,
        ambientTailPhase: Float,
        burstActive: Boolean,
        burstFlapEnv: Float,
        burstProgress: Float,
        outXY: FloatArray
    ) {
        val baseX = left + u * drawSize
        val baseY = top + v * drawSize
        if (staticFrame) {
            outXY[0] = baseX
            outXY[1] = baseY
            return
        }

        var dx = 0f
        var dy = 0f

        // Wing region: lateral regions (u < 0.34 or u > 0.66) with v < 0.65.
        // Strictly 0 across central head/torso (u in 0.34..0.66, v in 0.15..0.72).
        if ((u < 0.34f || u > 0.66f) && v < 0.65f) {
            val distFromCenter = abs(u - 0.5f)
            val wingSpan = ((distFromCenter - 0.16f) / 0.34f).coerceIn(0f, 1f)
            val wingVertMask = smoothstep(0.65f, 0.48f, v)
            val wingInfluence = wingVertMask * wingSpan.pow(1.12f)
            if (wingInfluence > 0f) {
                val tipLag = wingSpan * 0.58f
                val ambientFlap = sin(ambientFlapPhase - tipLag)
                val burstWave = if (burstActive) {
                    sin(burstProgress * 4f * PI.toFloat() - tipLag * 0.65f)
                } else {
                    0f
                }
                val burstFlap = burstFlapEnv * burstWave
                dy += drawSize * wingInfluence * (0.044f * ambientFlap + 0.088f * burstFlap)

                val inwardSign = if (u < 0.5f) 1f else -1f
                val contraction = 0.020f * abs(ambientFlap) +
                    if (burstActive) 0.042f * burstFlapEnv * (0.35f + 0.65f * abs(burstWave)) else 0f
                dx += drawSize * wingInfluence * inwardSign * contraction
            }
        }

        // Tail region: bottom region (v > 0.72). Strictly 0 for v <= 0.72.
        if (v > 0.72f) {
            val tailT = ((v - 0.72f) / 0.28f).coerceIn(0f, 1f)
            val tailInfluence = tailT.pow(1.18f)
            val tailLag = tailT * 0.85f
            val ambientTail = sin(ambientTailPhase - tailLag)
            val burstWhip = if (burstActive) {
                burstFlapEnv * sin(burstProgress * 3f * PI.toFloat() - tailLag * 0.75f)
            } else {
                0f
            }
            dx += drawSize * tailInfluence * (0.036f * ambientTail + 0.080f * burstWhip)
        }

        outXY[0] = baseX + dx
        outXY[1] = baseY + dy
    }

    private fun updateArticulatedMesh(
        left: Float,
        top: Float,
        drawSize: Float,
        staticFrame: Boolean,
        ambientFlapPhase: Float,
        ambientTailPhase: Float,
        burstActive: Boolean,
        burstFlapEnv: Float,
        burstProgress: Float
    ) {
        var idx = 0
        for (row in 0..MESH_ROWS) {
            val v = row.toFloat() / MESH_ROWS
            for (col in 0..MESH_COLS) {
                val u = col.toFloat() / MESH_COLS
                sampleArticulatedPoint(
                    u = u,
                    v = v,
                    left = left,
                    top = top,
                    drawSize = drawSize,
                    staticFrame = staticFrame,
                    ambientFlapPhase = ambientFlapPhase,
                    ambientTailPhase = ambientTailPhase,
                    burstActive = burstActive,
                    burstFlapEnv = burstFlapEnv,
                    burstProgress = burstProgress,
                    outXY = tipWork
                )
                meshVerts[idx++] = tipWork[0]
                meshVerts[idx++] = tipWork[1]
            }
        }
    }

    private fun drawOverloadElectricBolts(
        canvas: Canvas,
        orbCx: Float,
        orbCy: Float,
        orbR: Float,
        leftTipX: Float,
        leftTipY: Float,
        rightTipX: Float,
        rightTipY: Float,
        drawHalf: Float,
        tapElapsedMs: Float,
        tapSeed: Int,
        intensity: Float,
        cyan: Int,
        violet: Int,
        glowFactor: Float
    ) {
        val crackleStep = (tapElapsedMs / 36f).toInt()
        val baseSeed = tapSeed * 31 + crackleStep

        // Bolt 0 (Cyan): arc crackling around left/upper side of claws' sphere
        buildCurvedBoltPath(
            path = boltPaths[0],
            x0 = orbCx - orbR * 0.25f,
            y0 = orbCy - orbR * 0.20f,
            cx1 = orbCx - orbR * 1.15f,
            cy1 = orbCy - orbR * 1.18f,
            x1 = orbCx - orbR * 1.62f,
            y1 = orbCy + orbR * 0.12f,
            jitterAmp = orbR * 0.24f,
            seed = baseSeed + 11
        )
        // Bolt 1 (Violet): arc crackling around lower-right claws' sphere
        buildCurvedBoltPath(
            path = boltPaths[1],
            x0 = orbCx + orbR * 0.22f,
            y0 = orbCy + orbR * 0.16f,
            cx1 = orbCx + orbR * 1.22f,
            cy1 = orbCy - orbR * 0.72f,
            x1 = orbCx + orbR * 1.48f,
            y1 = orbCy + orbR * 0.78f,
            jitterAmp = orbR * 0.22f,
            seed = baseSeed + 23
        )
        // Bolt 2 (Cyan): electric discharge arc along the animated left wingtip
        buildCurvedBoltPath(
            path = boltPaths[2],
            x0 = leftTipX + drawHalf * 0.17f,
            y0 = leftTipY - drawHalf * 0.19f,
            cx1 = leftTipX - drawHalf * 0.08f,
            cy1 = leftTipY - drawHalf * 0.06f,
            x1 = leftTipX + drawHalf * 0.07f,
            y1 = leftTipY + drawHalf * 0.21f,
            jitterAmp = orbR * 0.19f,
            seed = baseSeed + 37
        )
        // Bolt 3 (Violet): electric discharge arc along the animated right wingtip
        buildCurvedBoltPath(
            path = boltPaths[3],
            x0 = rightTipX - drawHalf * 0.16f,
            y0 = rightTipY - drawHalf * 0.21f,
            cx1 = rightTipX + drawHalf * 0.09f,
            cy1 = rightTipY - drawHalf * 0.04f,
            x1 = rightTipX - drawHalf * 0.06f,
            y1 = rightTipY + drawHalf * 0.19f,
            jitterAmp = orbR * 0.19f,
            seed = baseSeed + 53
        )

        val glowAlpha = (210f * intensity * min(1.15f, glowFactor)).toInt().coerceIn(0, 255)
        val coreAlpha = (248f * intensity * min(1.15f, glowFactor)).toInt().coerceIn(0, 255)
        if (glowAlpha <= 4) return

        val glowStrokeW = max(2.2f, drawHalf * 0.022f)
        val coreStrokeW = max(1.0f, drawHalf * 0.0085f)

        for (i in 0 until BOLT_COUNT) {
            val boltColor = if (i % 2 == 0) cyan else violet
            boltGlowPaint.strokeWidth = glowStrokeW
            boltGlowPaint.color = withColorAlpha(boltColor, glowAlpha)
            canvas.drawPath(boltPaths[i], boltGlowPaint)

            boltCorePaint.strokeWidth = coreStrokeW
            boltCorePaint.color = withColorAlpha(lerpRgb(boltColor, Color.WHITE, 0.75f), coreAlpha)
            canvas.drawPath(boltPaths[i], boltCorePaint)
        }
    }

    private fun buildCurvedBoltPath(
        path: Path,
        x0: Float,
        y0: Float,
        cx1: Float,
        cy1: Float,
        x1: Float,
        y1: Float,
        jitterAmp: Float,
        seed: Int
    ) {
        path.rewind()
        path.moveTo(x0, y0)
        val segments = 5
        var prevX = x0
        var prevY = y0

        for (s in 1..segments) {
            val t = s.toFloat() / segments
            val inv = 1f - t
            // Quadratic Bezier spine
            var bx = inv * inv * x0 + 2f * inv * t * cx1 + t * t * x1
            var by = inv * inv * y0 + 2f * inv * t * cy1 + t * t * y1
            if (s < segments) {
                val hashA = sin((seed * 17 + s * 43).toFloat())
                val hashB = cos((seed * 29 + s * 61).toFloat())
                bx += hashA * jitterAmp
                by += hashB * jitterAmp
            }
            val midX = (prevX + bx) * 0.5f
            val midY = (prevY + by) * 0.5f
            if (s == 1) {
                path.lineTo(midX, midY)
            } else {
                path.quadTo(prevX, prevY, midX, midY)
            }
            prevX = bx
            prevY = by
        }
        path.lineTo(x1, y1)
    }

    private fun drawFloatingStellarSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        half: Float,
        tSec: Float,
        cyan: Int,
        violet: Int,
        overloadBoost: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        for (i in stellarSparks.indices) {
            val s = stellarSparks[i]
            val cycle = (s.phase + tSec * s.driftSpeed) % 1f
            val riseFade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.45f + 0.55f * sin(tSec * s.twinkleSpeed + s.phase * 6.283f)
            val alpha = ((185f * riseFade * twinkle + 56f * overloadBoost + 36f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(12, 248)

            val ang = s.angleRad + tSec * 0.18f * (if (i % 2 == 0) 1f else -1f)
            val dist = half * (s.radialRatio + 0.045f * sin(tSec * 1.1f + s.phase * 6.283f))
            val px = cx + cos(ang) * dist
            val py = cy + sin(ang) * dist - cycle * half * 0.10f

            val color = when (s.tintKind) {
                1 -> violet
                2 -> lerpRgb(cyan, Color.WHITE, 0.55f)
                else -> cyan
            }
            val rad = max(0.9f, half * 0.015f * s.sizeScale * (0.82f + 0.36f * twinkle))
            sparkPaint.color = withColorAlpha(color, alpha)
            canvas.drawCircle(px, py, rad, sparkPaint)
        }
    }

    private companion object {
        const val MESH_COLS = 16
        const val MESH_ROWS = 16
        const val BOLT_COUNT = 4
        const val CLICK_OVERLOAD_DURATION_MS = 650f
        const val RECOIL_DURATION_MS = 80f
        const val LEFT_WINGTIP_U = 0.036f
        const val LEFT_WINGTIP_V = 0.483f
        const val RIGHT_WINGTIP_U = 0.964f
        const val RIGHT_WINGTIP_V = 0.452f
    }
}
