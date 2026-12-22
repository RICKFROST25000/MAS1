package com.example.core.config

import android.os.Build
import com.example.core.model.UpstreamPins

object AbiSelector {
    /**
     * Selects the first device ABI supported by this ARMv7-only build.
     * arm64-v8a is intentionally excluded because both engines are packaged for armeabi-v7a only.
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
