package com.nossouniverso.launcher.model

import android.graphics.drawable.Drawable

import androidx.annotation.StringRes
import com.nossouniverso.launcher.R

enum class AppCategory(val id: String, @StringRes val labelRes: Int) {
    ALL("all", R.string.app_category_all),
    COMMUNICATION("comm", R.string.app_category_comm),
    MEDIA("media", R.string.app_category_media),
    PRODUCTIVITY("prod", R.string.app_category_prod),
    UTILITIES("util", R.string.app_category_util),
    SYSTEM("sys", R.string.app_category_sys)
}

data class AppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable,
    val category: AppCategory = AppCategory.UTILITIES
)
