package com.nossouniverso.launcher.model

import android.graphics.drawable.Drawable

enum class AppCategory(val id: String, val label: String) {
    ALL("all", "Todos"),
    COMMUNICATION("comm", "Comunicação"),
    MEDIA("media", "Mídia & Jogos"),
    PRODUCTIVITY("prod", "Trabalho & Finanças"),
    UTILITIES("util", "Utilitários"),
    SYSTEM("sys", "Sistema")
}

data class AppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable,
    val category: AppCategory = AppCategory.UTILITIES
)
