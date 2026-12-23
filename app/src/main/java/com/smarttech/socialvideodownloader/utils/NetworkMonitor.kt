package com.smarttech.socialvideodownloader.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

interface NetworkChecker {
    fun isNetworkAvailable(): Boolean
}

class AndroidNetworkChecker(context: Context) : NetworkChecker {
    private val appContext = context.applicationContext

    override fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
