package com.atlasglobe.app.data

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.atlasglobe.app.notify.AtlasService
import com.atlasglobe.app.sync.ServerSync
import java.io.File

object Session {
    /** Quitte le compte sur ce téléphone : tout ce qui est local est effacé. Le compte reste sur le serveur : e-mail + mot de passe pour revenir. */
    fun logout(ctx: Context) {
        val app = ctx.applicationContext
        runCatching { com.atlasglobe.app.connect.AtlasConnectManager.disconnect() }
        runCatching { ServerSync.stop() }
        runCatching { app.stopService(Intent(app, AtlasService::class.java)) }
        val dir = File(app.applicationInfo.dataDir, "shared_prefs")
        dir.listFiles()?.forEach { f -> runCatching { app.getSharedPreferences(f.name.removeSuffix(".xml"), Context.MODE_PRIVATE).edit().clear().commit() } }
        runCatching { app.filesDir.deleteRecursively(); app.cacheDir.deleteRecursively() }
        val i = app.packageManager.getLaunchIntentForPackage(app.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (i != null) app.startActivity(i)
        Handler(Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 300)
    }
}
