package com.nossouniverso.launcher.data

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import com.nossouniverso.launcher.model.AppCategory
import com.nossouniverso.launcher.model.AppInfo

data class AppShortcutItem(
    val id: String,
    val shortLabel: String,
    val longLabel: String,
    val packageName: String,
    val icon: Drawable?
)

class AppRepository(
    private val context: Context,
    private val iconPackManager: IconPackManager
) {
    private val packageManager: PackageManager = context.packageManager

    fun loadInstalledApps(): List<AppInfo> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveList: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        val ownPackage = context.packageName
        return resolveList
            .filter { it.activityInfo.packageName != ownPackage }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val act = info.activityInfo.name
                val label = info.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                    .ifEmpty { pkg }
                val rawIcon = info.loadIcon(packageManager)
                val styledIcon = iconPackManager.resolveAppIcon(pkg, act, rawIcon)
                val category = classifyApp(info.activityInfo.applicationInfo, pkg, label)
                AppInfo(
                    packageName = pkg,
                    activityName = act,
                    label = label,
                    icon = styledIcon,
                    category = category
                )
            }
            .sortedBy { it.label.lowercase(java.util.Locale.getDefault()) }
    }

    private fun classifyApp(
        appInfo: ApplicationInfo?,
        packageName: String,
        label: String
    ): AppCategory {
        val pkgLower = packageName.lowercase(java.util.Locale.US)
        val labelLower = label.lowercase(java.util.Locale.getDefault())

        // Explicit package/domain/title heuristics for banks, messaging, media & tools (PT/EN/ES)
        if (pkgLower.contains("whatsapp") || pkgLower.contains("telegram") ||
            pkgLower.contains("discord") || pkgLower.contains("instagram") ||
            pkgLower.contains("facebook") || pkgLower.contains("messenger") ||
            pkgLower.contains("twitter") || pkgLower.contains("threads") ||
            pkgLower.contains("snapchat") || pkgLower.contains("signal") ||
            pkgLower.contains("tiktok") || pkgLower.contains("reddit") ||
            pkgLower.contains("slack") || pkgLower.contains("teams") ||
            pkgLower.contains("gmail") || pkgLower.contains("outlook") ||
            pkgLower.contains("dialer") || pkgLower.contains("messaging") ||
            pkgLower.contains("contacts") ||
            labelLower.contains("mensag") || labelLower.contains("message") ||
            labelLower.contains("chat") || labelLower.contains("correo") ||
            labelLower.contains("telefono") || labelLower.contains("teléfono") ||
            labelLower.contains("phone") || labelLower.contains("contactos") ||
            labelLower.contains("contatos")
        ) {
            return AppCategory.COMMUNICATION
        }

        if (pkgLower.contains("nubank") || pkgLower.contains("nu.production") ||
            pkgLower.contains("inter") || pkgLower.contains("itau") ||
            pkgLower.contains("bradesco") || pkgLower.contains("santander") ||
            pkgLower.contains("caixa") || pkgLower.contains("picpay") ||
            pkgLower.contains("mercadopago") || pkgLower.contains("c6bank") ||
            pkgLower.contains("bb.com") || pkgLower.contains("bank") ||
            pkgLower.contains("wallet") || pkgLower.contains("paypal") ||
            pkgLower.contains("docs") || pkgLower.contains("sheets") ||
            pkgLower.contains("drive") || pkgLower.contains("office") ||
            pkgLower.contains("notion") || pkgLower.contains("keep") ||
            pkgLower.contains("notes") || pkgLower.contains("calendar") ||
            pkgLower.contains("trello") || pkgLower.contains("pdf") ||
            labelLower.contains("banco") || labelLower.contains("bank") ||
            labelLower.contains("pix") || labelLower.contains("wallet") ||
            labelLower.contains("carteira") || labelLower.contains("notas") ||
            labelLower.contains("calendario") || labelLower.contains("calendário")
        ) {
            return AppCategory.PRODUCTIVITY
        }

        if (pkgLower.contains("spotify") || pkgLower.contains("youtube") ||
            pkgLower.contains("netflix") || pkgLower.contains("primevideo") ||
            pkgLower.contains("disney") || pkgLower.contains("twitch") ||
            pkgLower.contains("deezer") || pkgLower.contains("tidal") ||
            pkgLower.contains("camera") || pkgLower.contains("gallery") ||
            pkgLower.contains("photos") || pkgLower.contains("game") ||
            pkgLower.contains("supercell") || pkgLower.contains("roblox") ||
            pkgLower.contains("minecraft") ||
            labelLower.contains("música") || labelLower.contains("musica") ||
            labelLower.contains("music") || labelLower.contains("cámara") ||
            labelLower.contains("câmera") || labelLower.contains("galería") ||
            labelLower.contains("galeria") || labelLower.contains("fotos")
        ) {
            return AppCategory.MEDIA
        }

        if (pkgLower.contains("settings") || pkgLower.contains("vending") ||
            pkgLower.contains("systemui") || pkgLower.contains("packageinstaller") ||
            pkgLower.contains("security") || pkgLower.contains("playstore") ||
            pkgLower.contains("fdroid") || pkgLower.contains("aurora") ||
            pkgLower.contains("simtoolkit") ||
            labelLower == "configurações" || labelLower == "configuracoes" ||
            labelLower == "ajustes" || labelLower == "settings" ||
            labelLower == "configuración" || labelLower == "configuracion"
        ) {
            return AppCategory.SYSTEM
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.COMMUNICATION
                ApplicationInfo.CATEGORY_GAME,
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.MEDIA
                ApplicationInfo.CATEGORY_PRODUCTIVITY,
                ApplicationInfo.CATEGORY_NEWS -> return AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_MAPS,
                ApplicationInfo.CATEGORY_ACCESSIBILITY -> return AppCategory.UTILITIES
            }
        }

        val isSystemFlag = appInfo != null &&
            (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        if (isSystemFlag && (pkgLower.startsWith("com.android.") || pkgLower.startsWith("com.sec.") || pkgLower.startsWith("com.miui."))) {
            return AppCategory.SYSTEM
        }

        return AppCategory.UTILITIES
    }

    fun loadAppShortcuts(packageName: String, maxCount: Int = 5): List<AppShortcutItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return emptyList()
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return emptyList()
            if (!launcherApps.hasShortcutHostPermission()) return emptyList()
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            val list: List<ShortcutInfo> = launcherApps.getShortcuts(query, Process.myUserHandle())
                .orEmpty()
            val densityDpi = context.resources.displayMetrics.densityDpi
            list.filter { it.isEnabled }
                .sortedBy { it.rank }
                .take(maxCount)
                .map { info ->
                    val shortLbl = info.shortLabel?.toString()?.trim().orEmpty()
                    val longLbl = info.longLabel?.toString()?.trim().orEmpty()
                    val displayShort = shortLbl.ifEmpty { longLbl.ifEmpty { info.id } }
                    val displayLong = longLbl.ifEmpty { displayShort }
                    val icon = try {
                        launcherApps.getShortcutIconDrawable(info, densityDpi)
                    } catch (_: Exception) {
                        null
                    }
                    AppShortcutItem(
                        id = info.id,
                        shortLabel = displayShort,
                        longLabel = displayLong,
                        packageName = info.`package`,
                        icon = icon
                    )
                }
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun launchAppShortcut(item: AppShortcutItem, launchOptions: Bundle? = null): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return false
            launcherApps.startShortcut(
                item.packageName,
                item.id,
                null,
                launchOptions,
                Process.myUserHandle()
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchApp(
        packageName: String,
        activityName: String? = null,
        launchOptions: Bundle? = null,
        callerContext: Context? = null
    ): Boolean {
        return try {
            val intent = if (!activityName.isNullOrBlank()) {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(packageName, activityName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                }
            } else {
                packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } ?: return false

            val launchCtx = callerContext ?: context
            if (launchOptions != null) {
                try {
                    launchCtx.startActivity(intent, launchOptions)
                } catch (_: Exception) {
                    launchCtx.startActivity(intent)
                }
            } else {
                launchCtx.startActivity(intent)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isDefaultLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.activityInfo?.packageName == context.packageName
    }

    fun createDefaultLauncherIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    fun registerPackageReceiver(onPackagesChanged: () -> Unit): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                onPackagesChanged()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter)
        return receiver
    }
}
