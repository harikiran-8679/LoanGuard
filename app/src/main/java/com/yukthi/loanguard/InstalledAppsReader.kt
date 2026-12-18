package com.yukthi.loanguard

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.yukthi.loanguard.core.InstalledApp
import com.yukthi.loanguard.core.RbiDirectory
import com.yukthi.loanguard.core.loadWithFallback

/** Reads ONLY metadata the OS exposes: package name, label, install source, requested/granted permissions. */
object InstalledAppsReader {
    @Suppress("DEPRECATION")
    fun read(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val packages = loadWithFallback(
            all = { pm.getInstalledPackages(PackageManager.GET_PERMISSIONS) },
            names = { pm.getInstalledApplications(0).map { it.packageName } },
            one = { pm.getPackageInfo(it, PackageManager.GET_PERMISSIONS) }
        )
        val out = ArrayList<InstalledApp>()
        for (pi in packages) {
            val ai = pi.applicationInfo ?: continue
            if (pi.packageName == context.packageName) continue
            val reqArr: Array<String>? = pi.requestedPermissions
            val flagArr: IntArray? = pi.requestedPermissionsFlags
            val requested = reqArr?.toSet() ?: emptySet()
            val granted = HashSet<String>()
            if (reqArr != null && flagArr != null) {
                for (i in reqArr.indices) {
                    if (i < flagArr.size && (flagArr[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                        granted.add(reqArr[i])
                    }
                }
            }
            val installer: String? = try {
                if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pi.packageName).installingPackageName
                else pm.getInstallerPackageName(pi.packageName)
            } catch (e: Exception) {
                null
            }
            out.add(
                InstalledApp(
                    packageName = pi.packageName,
                    label = label(pm, ai, pi.packageName),
                    installer = installer,
                    isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    requested = requested,
                    granted = granted
                )
            )
        }
        return out
    }

    private fun label(pm: PackageManager, info: ApplicationInfo, packageName: String): String = try {
        info.loadLabel(pm).toString().trim().ifEmpty { packageName }
    } catch (e: Exception) {
        packageName
    }
}

/** Loads the bundled RBI directory snapshot from assets/rbi_dla.csv. */
object DirectoryLoader {
    fun load(context: Context): RbiDirectory = try {
        val text = context.assets.open("rbi_dla.csv").bufferedReader(Charsets.UTF_8).use { it.readText() }
        RbiDirectory.parseCsv(text)
    } catch (e: Exception) {
        RbiDirectory(emptyList())
    }
}
