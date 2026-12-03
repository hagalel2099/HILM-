package com.nossouniverso.launcher.model

import androidx.annotation.StringRes
import com.nossouniverso.launcher.R

enum class HilmTransitionEffect(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int
) {
    PORTAL(
        id = "portal",
        titleRes = R.string.transition_effect_portal_title,
        descriptionRes = R.string.transition_effect_portal_desc
    ),
    DIGITAL_DISINTEGRATION(
        id = "digital-disintegration",
        titleRes = R.string.transition_effect_disintegration_title,
        descriptionRes = R.string.transition_effect_disintegration_desc
    ),
    LIGHT_SWEEP(
        id = "light-sweep",
        titleRes = R.string.transition_effect_sweep_title,
        descriptionRes = R.string.transition_effect_sweep_desc
    ),
    DIMENSIONAL_SLIDE(
        id = "dimensional-slide",
        titleRes = R.string.transition_effect_slide_title,
        descriptionRes = R.string.transition_effect_slide_desc
    ),
    ENERGY_DISSOLVE(
        id = "energy-dissolve",
        titleRes = R.string.transition_effect_dissolve_title,
        descriptionRes = R.string.transition_effect_dissolve_desc
    ),
    CLASSIC(
        id = "classic",
        titleRes = R.string.transition_effect_classic_title,
        descriptionRes = R.string.transition_effect_classic_desc
    );

    companion object {
        fun fromId(raw: String?): HilmTransitionEffect {
            return values().firstOrNull { it.id == raw } ?: PORTAL
        }
    }
}

data class HilmTransitionConfig(
    val enabled: Boolean = true,
    val effect: HilmTransitionEffect = HilmTransitionEffect.PORTAL,
    val durationMs: Int = DEFAULT_DURATION_MS
) {
    fun sanitized(): HilmTransitionConfig {
        return copy(durationMs = durationMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS))
    }

    companion object {
        const val MIN_DURATION_MS = 180
        const val MAX_DURATION_MS = 600
        const val DEFAULT_DURATION_MS = 280
    }
}
