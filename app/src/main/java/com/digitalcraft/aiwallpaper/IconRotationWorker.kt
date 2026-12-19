package com.digitalcraft.aiwallpaper

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.work.Worker
import androidx.work.WorkerParameters

class IconRotationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val aliases = listOf(
            ".IconNebulaAlias",
            ".IconEclipseAlias",
            ".IconAuroraAlias"
        )
        val prefs = applicationContext.getSharedPreferences("icon_rotation", Context.MODE_PRIVATE)
        val current = prefs.getInt("current", -1)
        val next = (current + 1) % aliases.size
        val pm = applicationContext.packageManager

        aliases.forEachIndexed { index, alias ->
            val component = ComponentName(applicationContext, applicationContext.packageName + alias)
            pm.setComponentEnabledSetting(
                component,
                if (index == next) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        prefs.edit().putInt("current", next).apply()
        return Result.success()
    }
}
