package com.vayro.app

import android.app.Application
import android.os.Build
import android.util.Log
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import java.util.Locale

class VayroApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            val baseDir = filesDir.apply { mkdirs() }
            val workingDir = (getExternalFilesDir(null) ?: filesDir).apply { mkdirs() }
            val tempDir = cacheDir.apply { mkdirs() }
            Libbox.setLocale(Locale.getDefault().toLanguageTag())
            val options = SetupOptions().apply {
                basePath = baseDir.absolutePath
                workingPath = workingDir.absolutePath
                tempPath = tempDir.absolutePath
                debug = BuildConfig.DEBUG
                logMaxLines = 1500
                appVersion = BuildConfig.VERSION_CODE.toString()
                appMarketingVersion = BuildConfig.VERSION_NAME
                platformMetadata = """{"os":"Android","sdk":${Build.VERSION.SDK_INT},"manufacturer":"${Build.MANUFACTURER}","model":"${Build.MODEL}"}"""
            }
            Libbox.setup(options)
            Log.i("VAYRO", "sing-box runtime initialized")
        }.onFailure { Log.e("VAYRO", "Unable to initialize sing-box runtime", it) }
    }
}
