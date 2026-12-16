package com.nossouniverso.launcher.model

import androidx.annotation.DrawableRes

data class LauncherWallpaperSpec(
    val id: String,
    val title: String,
    val category: String,
    @DrawableRes val drawableResId: Int
)
