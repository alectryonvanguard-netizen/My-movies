package com.mymovie.app

import android.app.Application
import android.content.Intent
import android.os.Process
import android.util.Log
import java.io.File
import kotlin.system.exitProcess
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import androidx.work.*
import com.mymovie.app.work.RefreshWorker
import com.mymovie.app.work.AlertsWorker
import com.mymovie.app.notify.Notifier
import com.mymovie.app.work.FastAlertsService
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MyMovieApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (inCrashProcess()) return
        installCrashHandler()
        container = AppContainer(this)
        Notifier.createChannels(this)
        container.appScope.launch { runCatching { container.news.load("All") } } // warm the news cache so News opens instantly
        if (container.prefs.fastMode) FastAlertsService.start(this)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "alerts", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AlertsWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        )
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "catalog_refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        )
    }

    private fun inCrashProcess(): Boolean =
        runCatching { File("/proc/self/cmdline").readText().trim('\u0000').endsWith(":crash") }.getOrDefault(false)

    /** Instead of closing silently, show the error text so it can be copied and fixed. */
    private fun installCrashHandler() {
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            val trace = Log.getStackTraceString(e)
            runCatching { File(filesDir, "last_crash.txt").writeText(trace) }
            runCatching {
                startActivity(Intent(this, CrashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("trace", trace.take(30000)))
            }
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(300)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(256L * 1024 * 1024)
                .build()
        }
        .build()
}

val Context.appContainer: AppContainer
    get() = (applicationContext as MyMovieApp).container
