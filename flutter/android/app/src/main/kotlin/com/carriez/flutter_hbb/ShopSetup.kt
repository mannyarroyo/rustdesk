package com.carriez.flutter_hbb

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Shop setup: on a box with debugging turned on, the app sets itself up
 * through the box's own ADB (127.0.0.1:5555) after one "Allow debugging?"
 * prompt. This turns on the accessibility switch even when Android 13+
 * blocks it for apps installed from a file (USB drive, Downloader), and
 * pre-approves screen capture. Customer boxes have debugging off, so
 * nothing happens there.
 */
object ShopSetup {
    private const val TAG = "shop setup"

    @Volatile
    private var running = false

    fun tryRun(context: Context) {
        if (!USTREAMING || InputService.isOpen || running) return
        running = true
        Thread({
            try {
                run(context)
            } catch (e: Exception) {
                Log.e(TAG, "failed: $e")
            } finally {
                running = false
            }
        }, "shop-setup").start()
    }

    private fun run(context: Context) {
        if (!adbPortOpen()) return
        toast(context, "Shop setup: on the prompt, tick \"Always allow\" and press Allow.")
        LocalAdb.start(context)
        val deadline = SystemClock.uptimeMillis() + 90_000
        while (!LocalAdb.ready && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(500)
        }
        if (!LocalAdb.ready) {
            Log.d(TAG, "debugging not allowed")
            return
        }
        val pkg = context.packageName
        val service = "$pkg/${InputService::class.java.name}"
        val current = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        val services = if (current.split(':').contains(service)) current
        else listOf(current, service).filter { it.isNotEmpty() }.joinToString(":")
        val commands = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            commands.add("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        }
        commands.add("appops set $pkg PROJECT_MEDIA allow")
        commands.add("settings put secure enabled_accessibility_services $services")
        commands.add("settings put secure accessibility_enabled 1")
        if (LocalAdb.run(commands.joinToString("; "))) {
            Log.d(TAG, "done")
            toast(context, "Shop setup done.")
        }
    }

    private fun adbPortOpen(): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", 5555), 1000) }
        true
    } catch (e: Exception) {
        false
    }

    private fun toast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}
