package com.vayro.app

import android.app.Application
import android.os.Build
import android.util.Log
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Initializes the bundled sing-box runtime once per app process.
 *
 * This is runtime preparation only: a VPN tunnel is not started here.
 * Tunnel startup must happen only after the user grants Android VPN consent.
 */
class VayroApplication : Application() {

    private val setupExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        setupExecutor.execute {
            runCatching {
                initializeLibbox()
            }.onFailure { error ->
                Log.e(TAG, "Unable to initialize sing-box runtime", error)
            }
        }
    }

    private fun initializeLibbox() {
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
        Log.i(TAG, "sing-box runtime initialized")
    }

    override fun onTerminate() {
        setupExecutor.shutdown()
        super.onTerminate()
    }

    private companion object {
        const val TAG = "VAYRO"
    }
}
