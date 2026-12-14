package com.nossouniverso.launcher.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
 * Hybrid raster + procedural ECG monitor renderer for the built-in BATIMENTO CARDÍACO skin.
 *
 * - Renders the high-resolution translucent 3D glass heart (R.drawable.core_skin_batimento_cardiaco)
 *   using BlendMode.SCREEN / PorterDuff.Mode.SCREEN after softening/cropping the lateral ends of
 *   the image's static waveform so the animated edge-to-edge ECG trace dominates cleanly.
 * - Applies the rhythmic double heartbeat scale curve ("tum-tum": 1.0f -> 1.06f -> 0.99f -> 1.04f -> 1.0f).
 * - Draws a real-time scrolling ECG wave across the entire component width with a glowing #FFFFFF
 *   phosphor core, #FF2A5F neon aura, sweeping beam head synced to each beat, tachycardia tap
 *   burst, real-time voiceAmplitude response, and clean pause handling via HilmCoreView's clock.
 */
internal class BatimentoCardiacoCoreRenderer(context: Context) : CoreRepresentationRenderer {
    override val rendererId: String = CoreRendererIds.BATIMENTO_CARDIACO_ENTITY
    override val usesOrbitalSystem: Boolean = false

    private data class CrimsonSparkSeed(
        val angleRad: Float,
        val radialStart: Float,
        val radialEnd: Float,
        val speed: Float,
        val phase: Float,
        val sizeRatio: Float,
        val isWhiteHot: Boolean
    )

    private val sparkSeeds = List(20) { i ->
        val angle = (i * 2.3999632f)
        CrimsonSparkSeed(
            angleRad = angle,
            radialStart = 0.36f + (i % 4) * 0.05f,
            radialEnd = 0.86f + (i % 3) * 0.08f,
            speed = 0.24f + (i % 5) * 0.055f,
            phase = (i * 0.137f) % 1f,
            sizeRatio = (i % 6) / 5f,
            isWhiteHot = i % 4 == 0
        )
    }

    private val appContext: Context = context.applicationContext
    private var processedHeartBitmap: Bitmap? = null
    private var processedTargetPx: Int = 0
    private var viewWidthPx: Float = 0f

    private val heartDestRect = RectF()
    private val batteryRect = RectF()
    private val ecgPath = Path()
    private val sweepTailPath = Path()

    private val heartBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val auraGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val ecgBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val ecgNeonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val ecgCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val sweepHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            blendMode = BlendMode.SCREEN
        } else {
            @Suppress("DEPRECATION")
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
    }

    private val waveRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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

    // Dynamic cardiac physics state (integrated cleanly from elapsedMs so onPause() freezes it)
    private var lastElapsedMs: Float = -1f
    private var beatPhase: Float = 0f
    private var sweepPhase: Float = 0.25f
    private var tachycardiaLevel: Float = 0f
    private var lastTapSequenceCount: Int = 0

    // Cached shaders rebuilt only when dimensions or colors change
    private var cachedCx: Float = -1f
    private var cachedCy: Float = -1f
    private var cachedHalf: Float = -1f
    private var cachedFullWidth: Float = -1f
    private var cachedEcgColor: Int = 0
    private var cachedEcgCoreColor: Int = 0
    private var cachedHeartGlowColor: Int = 0

    private var heartAuraShader: RadialGradient? = null
    private var sweepHeadShader: RadialGradient? = null
    private var ecgHorizontalFadeShader: LinearGradient? = null
    private var ecgCoreFadeShader: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, coreRect: RectF, currentSpec: CoreSkinSpec) {
        viewWidthPx = w.toFloat()
        cachedHalf = -1f
        val targetPx = (min(w, h) * 0.88f).toInt().coerceAtLeast(32)
        ensureProcessedBitmap(targetPx)
    }

    override fun onSpecChanged(spec: CoreSkinSpec, coreRect: RectF) {
        cachedEcgColor = 0
    }

    override fun onHostPaused() {
        lastElapsedMs = -1f
        tachycardiaLevel = 0f
    }

    override fun getTelemetryAnchor(cx: Float, cy: Float, coreRect: RectF, outPoint: PointF) {
        val coreR = coreRect.width() * 0.50f
        outPoint.set(cx + coreR * 1.18f, cy + coreR * 1.18f)
    }

    override fun getOrbitExclusionRadius(coreRect: RectF): Float {
        return coreRect.width() * 0.88f
    }

    /**
     * Decodes R.drawable.core_skin_batimento_cardiaco and softly trims/feathers the lateral wings
     * of the static ECG line outside the heart glass silhouette (|u - 0.5| > 0.250), plus a soft
     * outer vignette so the image blends cleanly with BlendMode.SCREEN and lets the animated
     * full-width ECG trace dominate.
     */
    private fun ensureProcessedBitmap(targetPx: Int) {
        if (targetPx <= 0) return
        val existing = processedHeartBitmap
        if (existing != null && !existing.isRecycled && processedTargetPx == targetPx) {
            return
        }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val decoded = BitmapFactory.decodeResource(
            appContext.resources,
            R.drawable.core_skin_batimento_cardiaco,
            opts
        ) ?: return

        val scaled = if (decoded.width == targetPx && decoded.height == targetPx) {
            decoded
        } else {
            val s = Bitmap.createScaledBitmap(decoded, targetPx, targetPx, true)
            if (s !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            s
        }

        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)

        val invW = 1f / max(1, w - 1)
        val invH = 1f / max(1, h - 1)

        for (y in 0 until h) {
            val v = y * invH
            val dy = v - 0.5f
            val absDy = abs(dy)
            val rowOff = y * w
            for (x in 0 until w) {
                val u = x * invW
                val dx = u - 0.5f
                val absDx = abs(dx)

                val c = pixels[rowOff + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val maxRgb = max(r, max(g, b))
                if (maxRgb <= 5) {
                    pixels[rowOff + x] = 0
                    continue
                }

                // Lateral trim/softening outside the 3D crystal heart (heart lobes span |dx| <= 0.250)
                val lateralMask = if (absDy <= 0.145f) {
                    1f - smoothstep(0.246f, 0.292f, absDx)
                } else {
                    1f - smoothstep(0.275f, 0.395f, absDx)
                }

                // Soft outer radial vignette to prevent any square edges
                val rNorm = sqrt(dx * dx + dy * dy)
                val radialMask = 1f - smoothstep(0.365f, 0.485f, rNorm)

                val mask = (lateralMask * radialMask).coerceIn(0f, 1f)
                if (mask <= 0.004f) {
                    pixels[rowOff + x] = 0
                } else {
                    val outA = (255f * mask).toInt().coerceIn(0, 255)
                    val outR = (r * mask).toInt().coerceIn(0, 255)
                    val outG = (g * mask).toInt().coerceIn(0, 255)
                    val outB = (b * mask).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        val maskedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        maskedBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        if (maskedBitmap !== scaled && !scaled.isRecycled) {
            scaled.recycle()
        }

        val prev = processedHeartBitmap
        if (prev != null && prev !== maskedBitmap && !prev.isRecycled) {
            prev.recycle()
        }
        processedHeartBitmap = maskedBitmap
        processedTargetPx = targetPx
    }

    private fun ensureShaders(
        cx: Float,
        cy: Float,
        half: Float,
        fullWidth: Float,
        ecgColor: Int,
        ecgCoreColor: Int,
        heartGlowColor: Int
    ) {
        if (cachedCx == cx &&
            cachedCy == cy &&
            cachedHalf == half &&
            cachedFullWidth == fullWidth &&
            cachedEcgColor == ecgColor &&
            cachedEcgCoreColor == ecgCoreColor &&
            cachedHeartGlowColor == heartGlowColor
        ) {
            return
        }
        cachedCx = cx
        cachedCy = cy
        cachedHalf = half
        cachedFullWidth = fullWidth
        cachedEcgColor = ecgColor
        cachedEcgCoreColor = ecgCoreColor
        cachedHeartGlowColor = heartGlowColor

        heartAuraShader = RadialGradient(
            cx,
            cy,
            max(1f, half * 1.15f),
            intArrayOf(
                withColorAlpha(heartGlowColor, 185),
                withColorAlpha(ecgColor, 128),
                withColorAlpha(ecgColor, 42),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        sweepHeadShader = RadialGradient(
            0f,
            0f,
            max(1f, half * 0.14f),
            intArrayOf(
                withColorAlpha(ecgCoreColor, 255),
                withColorAlpha(ecgColor, 215),
                withColorAlpha(heartGlowColor, 85),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.24f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )

        val leftX = cx - fullWidth * 0.5f
        val rightX = cx + fullWidth * 0.5f
        ecgHorizontalFadeShader = LinearGradient(
            leftX,
            0f,
            rightX,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(ecgColor, 240),
                withColorAlpha(ecgColor, 255),
                withColorAlpha(ecgColor, 240),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.06f, 0.50f, 0.94f, 1f),
            Shader.TileMode.CLAMP
        )

        ecgCoreFadeShader = LinearGradient(
            leftX,
            0f,
            rightX,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                withColorAlpha(ecgCoreColor, 245),
                withColorAlpha(ecgCoreColor, 255),
                withColorAlpha(ecgCoreColor, 245),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.06f, 0.50f, 0.94f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun drawBody(canvas: Canvas, state: CoreRenderState, spec: CoreSkinSpec) {
        val minDim = state.minDim
        if (minDim <= 0f) return

        val cx = state.cx
        val cy = state.cy
        val elapsedMs = state.elapsedMs
        val stealth = state.isStealthLowPowerMode
        val staticFrame = state.isReducedMotion || stealth
        val cfg = spec.batimentoCardiacoBodyOrDefault()

        val targetPx = (minDim * 0.88f).toInt().coerceAtLeast(32)
        if (processedHeartBitmap == null || processedTargetPx != targetPx) {
            ensureProcessedBitmap(targetPx)
        }
        val heartBmp = processedHeartBitmap ?: return

        val ecgColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
            state.customAccentEnabled -> state.customPrimaryColor
            else -> cfg.ecgColor
        }
        val ecgCoreColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_SOFT
            state.customAccentEnabled -> lerpRgb(state.customPrimaryColor, Color.WHITE, 0.80f)
            else -> cfg.ecgCoreColor
        }
        val heartGlowColor = when {
            stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN_DIM
            state.customAccentEnabled -> state.customSecondaryColor
            else -> cfg.heartGlowColor
        }

        val stealthMul = if (stealth) StealthVisualPalette.GLOW_INTENSITY_FACTOR else 1f
        val glowFactor = spec.glowIntensity * state.customGlowFactor * stealthMul
        val voiceAmp = if (stealth) 0f else state.voiceAmplitude.coerceIn(0f, 1f)
        val drawHalf = minDim * 0.44f
        val fullWidth = max(viewWidthPx, max(cx * 2f, minDim))

        ensureShaders(cx, cy, drawHalf, fullWidth, ecgColor, ecgCoreColor, heartGlowColor)

        // Update cardiac clock, tap-induced tachycardia, and sweeping phosphor beam
        val tapElapsed = state.tapBurstElapsedMs
        val tapShockDurationMs = 740f
        val hasTapShock = !staticFrame && tapElapsed >= 0f && tapElapsed < tapShockDurationMs
        val tapShockP = if (hasTapShock) (tapElapsed / tapShockDurationMs).coerceIn(0f, 1f) else 0f

        if (!staticFrame) {
            if (state.tapSequenceCount != lastTapSequenceCount) {
                lastTapSequenceCount = state.tapSequenceCount
                tachycardiaLevel = (tachycardiaLevel + 0.52f).coerceIn(0f, 1f)
                // Pull beat phase smoothly toward systole when resting so tap feels instant
                if (beatPhase > 0.42f || beatPhase < 0.02f) {
                    beatPhase = 0.025f
                }
            }

            val dtMs = if (lastElapsedMs >= 0f && elapsedMs >= lastElapsedMs) {
                (elapsedMs - lastElapsedMs).coerceIn(0f, 100f)
            } else {
                0f
            }
            lastElapsedMs = elapsedMs
            val dtSec = dtMs / 1000f

            if (dtSec > 0f && tachycardiaLevel > 0f) {
                tachycardiaLevel *= exp(-dtSec / 1.75f)
                if (tachycardiaLevel < 0.004f) tachycardiaLevel = 0f
            }

            val lowBatteryCalm = if (state.batteryLevelPercent <= 15 && !state.isCharging) 1.24f else 1f
            val basePeriodMs = max(520f, cfg.beatPeriodMs) * lowBatteryCalm
            val speedUp = 1f + 1.32f * tachycardiaLevel + 0.28f * voiceAmp
            val effectivePeriodMs = max(340f, basePeriodMs / speedUp)

            beatPhase = (beatPhase + dtMs / effectivePeriodMs) % 1f
            val sweepPeriodMs = max(1100f, effectivePeriodMs * 2.2f)
            sweepPhase = (sweepPhase + dtMs / sweepPeriodMs) % 1f
        } else {
            lastElapsedMs = -1f
            beatPhase = 0.08f
            sweepPhase = 0.50f
            tachycardiaLevel = 0f
        }

        // Exact rhythmic double heartbeat ("tum-tum": 1.0f -> 1.06f -> 0.99f -> 1.04f -> 1.0f)
        val doublePulseScale = if (staticFrame) 1f else computeDoubleBeatScale(beatPhase)
        val systoleKick = if (staticFrame) 0f else computeBeatGlowIntensity(beatPhase)
        val tachyScaleBoost = if (staticFrame) 0f else tachycardiaLevel * 0.024f * systoleKick
        val voiceScaleBoost = voiceAmp * 0.028f
        val pressScale = if (state.isPressed && !hasTapShock) 0.96f else 1f
        val totalScale = (doublePulseScale + tachyScaleBoost + voiceScaleBoost) * pressScale

        // 1. Heart crimson aura behind the 3D crystal heart, synchronized to "tum-tum" + voice
        val auraAlpha = StealthVisualPalette.scaleAlpha(
            ((66f + 84f * systoleKick + 95f * tachycardiaLevel + 125f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(16, 250),
            stealth
        )
        if (auraAlpha > 3) {
            auraGlowPaint.shader = heartAuraShader
            auraGlowPaint.alpha = auraAlpha
            val maxSafeScale = (minDim * 0.492f) / max(1f, drawHalf * 1.15f)
            val auraScale = min(
                maxSafeScale,
                0.88f + 0.10f * systoleKick + 0.14f * tachycardiaLevel + 0.18f * voiceAmp
            )
            canvas.save()
            canvas.scale(auraScale, auraScale, cx, cy)
            canvas.drawCircle(cx, cy, drawHalf * 1.15f, auraGlowPaint)
            canvas.restore()
            auraGlowPaint.shader = null
        }

        // 2. Translucent 3D crystal heart image with BlendMode.SCREEN & rhythmic double pulse
        heartDestRect.set(cx - drawHalf, cy - drawHalf, cx + drawHalf, cy + drawHalf)
        heartBitmapPaint.colorFilter = if (stealth) StealthVisualPalette.STEALTH_ICON_COLOR_FILTER else null
        heartBitmapPaint.alpha = if (stealth) 200 else 255

        canvas.save()
        canvas.scale(totalScale, totalScale, cx, cy)
        canvas.drawBitmap(heartBmp, null, heartDestRect, heartBitmapPaint)
        canvas.restore()

        // 3. Real-time scrolling ECG monitor trace crossing horizontally across the full width
        drawAnimatedEcgMonitor(
            canvas = canvas,
            cx = cx,
            cy = cy,
            drawHalf = drawHalf,
            minDim = minDim,
            fullWidth = fullWidth,
            ecgColor = ecgColor,
            ecgCoreColor = ecgCoreColor,
            systoleKick = systoleKick,
            tachyLevel = tachycardiaLevel,
            voiceAmp = voiceAmp,
            glowFactor = glowFactor,
            stealth = stealth,
            staticFrame = staticFrame,
            tSec = elapsedMs / 1000f
        )

        // 4. Floating crimson/white-hot energy embers rising gently around the heart
        if (!stealth && spec.particles.enabled && spec.particles.count > 0) {
            drawCardiacSparks(
                canvas = canvas,
                cx = cx,
                cy = cy,
                drawHalf = drawHalf,
                minDim = minDim,
                tSec = elapsedMs / 1000f,
                ecgColor = ecgColor,
                ecgCoreColor = ecgCoreColor,
                systoleKick = systoleKick,
                tachyLevel = tachycardiaLevel,
                voiceAmp = voiceAmp,
                glowFactor = glowFactor
            )
        }

        // 5. Tap tachycardia shockwave ring expanding smoothly outward
        if (hasTapShock) {
            val ease = 1f - (1f - tapShockP).pow(2.15f)
            val fade = (1f - tapShockP).pow(1.35f)
            val ringR = drawHalf * (0.30f + 0.78f * ease)
            waveRingPaint.strokeWidth = max(1.8f, minDim * 0.017f * (1f - 0.50f * tapShockP))
            waveRingPaint.color = withColorAlpha(
                lerpRgb(ecgColor, ecgCoreColor, 0.35f),
                (235f * fade).toInt().coerceIn(0, 255)
            )
            canvas.drawCircle(cx, cy, ringR, waveRingPaint)
        }

        // 6. Discreet Battery Telemetry Arc
        if (state.isCharging || state.batteryLevelPercent <= 15) {
            val arcR = minDim * 0.445f
            batteryRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bColor = when {
                stealth && !state.isCharging -> StealthVisualPalette.COLOR_STEALTH_AMBER
                stealth -> StealthVisualPalette.COLOR_STEALTH_CYAN
                state.isCharging -> spec.telemetry.batteryChargingColor
                else -> spec.telemetry.batteryLowColor
            }
            val sweepDeg = 36f + (state.batteryLevelPercent / 100f) * 68f
            val baseA = if (state.isCharging) 78 + (48 * systoleKick).toInt() else 68 + (40 * systoleKick).toInt()
            batteryArcPaint.strokeWidth = max(1.4f, minDim * 0.0085f)
            batteryArcPaint.color = withColorAlpha(bColor, StealthVisualPalette.scaleAlpha(baseA, stealth))
            canvas.drawArc(batteryRect, 90f - sweepDeg * 0.5f, sweepDeg, false, batteryArcPaint)
        }
    }

    private fun drawAnimatedEcgMonitor(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        minDim: Float,
        fullWidth: Float,
        ecgColor: Int,
        ecgCoreColor: Int,
        systoleKick: Float,
        tachyLevel: Float,
        voiceAmp: Float,
        glowFactor: Float,
        stealth: Boolean,
        staticFrame: Boolean,
        tSec: Float
    ) {
        val leftX = cx - fullWidth * 0.5f
        val rightX = cx + fullWidth * 0.5f
        val spanW = max(1f, rightX - leftX)
        val baselineY = cy + drawHalf * 0.006f

        // Two cardiac cycles span the component width so central QRS spike hits (cx, cy) on each "tum"
        val cycleWidthPx = max(1f, spanW * 0.52f)
        val ampGain = (1f + 0.46f * tachyLevel + 0.68f * voiceAmp) * (if (stealth) 0.72f else 1f)
        val maxPeakPx = drawHalf * 0.275f * ampGain

        ecgPath.reset()
        sweepTailPath.reset()

        val sampleCount = 128
        val sweepNorm = if (staticFrame) 0.52f else sweepPhase
        val tailLenNorm = 0.24f
        var sweepStarted = false
        val sweepHeadX = leftX + spanW * sweepNorm
        var sweepHeadY = baselineY

        for (i in 0..sampleCount) {
            val fracX = i.toFloat() / sampleCount
            val x = leftX + spanW * fracX

            // Rightward scrolling cardiac wave anchored so u(cx) == beatPhase
            val rawPhase = beatPhase - (x - cx) / cycleWidthPx
            val u = ((rawPhase % 1f) + 1f) % 1f

            var ecgVal = sampleEcgComplex(u)
            if (voiceAmp > 0.015f && !staticFrame) {
                ecgVal += sin(fracX * 36f - tSec * 22f) * 0.075f * voiceAmp
            }

            val y = baselineY - ecgVal * maxPeakPx
            if (i == 0) {
                ecgPath.moveTo(x, y)
            } else {
                ecgPath.lineTo(x, y)
            }

            // Fresh sweeping phosphor segment behind the moving scan head
            val distBehindHead = ((sweepNorm - fracX) % 1f + 1f) % 1f
            if (!staticFrame && distBehindHead <= tailLenNorm && fracX <= sweepNorm + 0.008f && fracX >= sweepNorm - tailLenNorm) {
                if (!sweepStarted) {
                    sweepTailPath.moveTo(x, y)
                    sweepStarted = true
                } else {
                    sweepTailPath.lineTo(x, y)
                }
            }
        }

        val intensityBoost = (1f + 0.35f * systoleKick + 0.55f * tachyLevel + 0.65f * voiceAmp) * glowFactor

        // Pass 1: Wide neon #FF2A5F bloom aura
        val bloomAlpha = StealthVisualPalette.scaleAlpha(
            (132f * intensityBoost).toInt().coerceIn(32, 235),
            stealth
        )
        ecgBloomPaint.shader = ecgHorizontalFadeShader
        ecgBloomPaint.strokeWidth = max(3.6f, minDim * (0.026f + 0.010f * tachyLevel + 0.012f * voiceAmp))
        ecgBloomPaint.alpha = bloomAlpha
        canvas.drawPath(ecgPath, ecgBloomPaint)
        ecgBloomPaint.shader = null

        // Pass 2: Sharp crimson-pink #FF2A5F neon body
        val neonAlpha = StealthVisualPalette.scaleAlpha(
            (210f * min(1.25f, intensityBoost)).toInt().coerceIn(72, 255),
            stealth
        )
        ecgNeonPaint.shader = ecgHorizontalFadeShader
        ecgNeonPaint.strokeWidth = max(2.0f, minDim * (0.0105f + 0.0035f * tachyLevel + 0.004f * voiceAmp))
        ecgNeonPaint.alpha = neonAlpha
        canvas.drawPath(ecgPath, ecgNeonPaint)
        ecgNeonPaint.shader = null

        // Pass 3: White-hot #FFFFFF inner filament
        val coreAlpha = StealthVisualPalette.scaleAlpha(
            (225f + 30f * systoleKick).toInt().coerceIn(90, 255),
            stealth
        )
        ecgCorePaint.shader = ecgCoreFadeShader
        ecgCorePaint.strokeWidth = max(1.0f, minDim * 0.0046f)
        ecgCorePaint.alpha = coreAlpha
        canvas.drawPath(ecgPath, ecgCorePaint)
        ecgCorePaint.shader = null

        // Pass 4: Luminous sweeping phosphor beam + glowing #FFFFFF scan head
        if (!staticFrame && !stealth) {
            if (sweepStarted) {
                ecgCorePaint.color = withColorAlpha(
                    ecgCoreColor,
                    (235f + 20f * systoleKick).toInt().coerceIn(0, 255)
                )
                ecgCorePaint.strokeWidth = max(1.4f, minDim * 0.0068f)
                canvas.drawPath(sweepTailPath, ecgCorePaint)
            }

            // Recompute exact scan-head Y so the phosphor orb tracks the curve seamlessly
            val headPhase = ((beatPhase - (sweepHeadX - cx) / cycleWidthPx) % 1f + 1f) % 1f
            var headVal = sampleEcgComplex(headPhase)
            if (voiceAmp > 0.015f) {
                headVal += sin(sweepNorm * 36f - tSec * 22f) * 0.075f * voiceAmp
            }
            sweepHeadY = baselineY - headVal * maxPeakPx

            val edgeMarginFade = smoothstep(0.0f, 0.08f, sweepNorm) * (1f - smoothstep(0.92f, 1.0f, sweepNorm))
            val headAlpha = ((205f + 50f * systoleKick + 40f * tachyLevel) * edgeMarginFade)
                .toInt()
                .coerceIn(0, 255)
            if (headAlpha > 6) {
                val headScale = 0.72f + 0.28f * systoleKick + 0.24f * tachyLevel + 0.24f * voiceAmp
                sweepHeadShader?.let { shader ->
                    sweepHeadPaint.shader = shader
                    sweepHeadPaint.alpha = headAlpha
                    canvas.save()
                    canvas.translate(sweepHeadX, sweepHeadY)
                    canvas.scale(headScale, headScale)
                    canvas.drawCircle(0f, 0f, drawHalf * 0.14f, sweepHeadPaint)
                    canvas.restore()
                    sweepHeadPaint.shader = null
                }
            }
        }
    }

    private fun drawCardiacSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawHalf: Float,
        minDim: Float,
        tSec: Float,
        ecgColor: Int,
        ecgCoreColor: Int,
        systoleKick: Float,
        tachyLevel: Float,
        voiceAmp: Float,
        glowFactor: Float
    ) {
        val maxSpan = min(minDim * 0.46f, drawHalf * 1.04f)
        val speedBoost = 1f + 1.15f * tachyLevel + 0.45f * voiceAmp

        for (i in sparkSeeds.indices) {
            val s = sparkSeeds[i]
            val p = (s.phase + tSec * s.speed * speedBoost) % 1f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val twinkle = 0.55f + 0.45f * sin(tSec * 4.4f + i * 1.3f)
            val alpha = ((175f * fade * twinkle + 55f * systoleKick + 55f * tachyLevel + 45f * voiceAmp) * glowFactor)
                .toInt()
                .coerceIn(0, 248)
            if (alpha <= 8) continue

            val radialDist = maxSpan * (s.radialStart + (s.radialEnd - s.radialStart) * p)
            val theta = s.angleRad + sin(p * 4.2f + i) * 0.18f
            val px = cx + cos(theta) * radialDist
            val py = cy + sin(theta) * radialDist
            val radius = max(1.0f, drawHalf * (0.011f + 0.013f * s.sizeRatio) * (0.75f + 0.35f * systoleKick))

            sparkPaint.color = withColorAlpha(if (s.isWhiteHot) ecgCoreColor else ecgColor, alpha)
            canvas.drawCircle(px, py, radius, sparkPaint)
        }
    }

    companion object {
        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun lerp(a: Float, b: Float, t: Float): Float {
            return a + (b - a) * t.coerceIn(0f, 1f)
        }

        /**
         * Rhythmic double pulse ("tum-tum"):
         * 1.0f -> 1.06f (lub) -> 0.99f (recoil) -> 1.04f (dub) -> 1.0f (diastolic rest)
         */
        internal fun computeDoubleBeatScale(phase: Float): Float {
            val p = ((phase % 1f) + 1f) % 1f
            return when {
                p < 0.08f -> {
                    val t = p / 0.08f
                    lerp(1.00f, 1.06f, sin(t * (PI * 0.5).toFloat()))
                }
                p < 0.17f -> {
                    val t = (p - 0.08f) / 0.09f
                    val s = t * t * (3f - 2f * t)
                    lerp(1.06f, 0.99f, s)
                }
                p < 0.25f -> {
                    val t = (p - 0.17f) / 0.08f
                    lerp(0.99f, 1.04f, sin(t * (PI * 0.5).toFloat()))
                }
                p < 0.40f -> {
                    val t = (p - 0.25f) / 0.15f
                    val s = t * t * (3f - 2f * t)
                    lerp(1.04f, 1.00f, s)
                }
                else -> 1.00f
            }
        }

        /**
         * Normalized beat flash envelope (0..1) aligned to Lub (0.08) & Dub (0.25) peaks.
         */
        internal fun computeBeatGlowIntensity(phase: Float): Float {
            val p = ((phase % 1f) + 1f) % 1f
            val lubDist = (p - 0.08f) / 0.055f
            val dubDist = (p - 0.25f) / 0.065f
            val lub = exp(-lubDist * lubDist)
            val dub = 0.72f * exp(-dubDist * dubDist)
            return max(lub, dub).coerceIn(0f, 1f)
        }

        /**
         * Physiological P-QRS-T cardiac waveform centered so the R-spike peaks at u = 0.08
         * (synchronized to the heart's 1.06f "tum" peak) and the T-wave aligns near u = 0.25.
         */
        internal fun sampleEcgComplex(u: Float): Float {
            val dP = wrapSignedDist(u, 0.95f)
            val dQ = wrapSignedDist(u, 0.042f)
            val dR = wrapSignedDist(u, 0.080f)
            val dS = wrapSignedDist(u, 0.118f)
            val dT = wrapSignedDist(u, 0.250f)

            val pWave = 0.16f * exp(-(dP * dP) / (2f * 0.024f * 0.024f))
            val qWave = -0.24f * exp(-(dQ * dQ) / (2f * 0.011f * 0.011f))
            val rPeak = 1.02f * exp(-(dR * dR) / (2f * 0.013f * 0.013f))
            val sWave = -0.44f * exp(-(dS * dS) / (2f * 0.012f * 0.012f))
            val tWave = 0.30f * exp(-(dT * dT) / (2f * 0.036f * 0.036f))

            return pWave + qWave + rPeak + sWave + tWave
        }

        private fun wrapSignedDist(u: Float, center: Float): Float {
            var d = u - center
            if (d > 0.5f) d -= 1f
            if (d < -0.5f) d += 1f
            return d
        }
    }
}
