package com.animevoice.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object NetworkUtils {
    private fun manager(context: Context): ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)

    fun isOnline(context: Context): Boolean {
        val cm = manager(context) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** True on mobile data / metered Wi-Fi, so the UI can warn before a large download. */
    fun isMetered(context: Context): Boolean = manager(context)?.isActiveNetworkMetered ?: false
}
