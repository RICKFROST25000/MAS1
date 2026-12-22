package com.example.core.config

import android.os.Build
import com.example.core.model.UpstreamPins

object AbiSelector {
    /**
     * Selects the highest-priority supported ABI from the device ABI list.
     * Only arm64-v8a and armeabi-v7a are accepted for packaged engine builds.
     */
    fun selectBestAbi(deviceAbis: List<String> = Build.SUPPORTED_ABIS.toList()): String? {
        return deviceAbis.firstOrNull { abi ->
            UpstreamPins.SUPPORTED_ABIS.any { it.equals(abi, ignoreCase = true) }
        }
    }

    fun isSupportedAbi(abi: String): Boolean {
        return UpstreamPins.SUPPORTED_ABIS.any { it.equals(abi, ignoreCase = true) }
    }
}
