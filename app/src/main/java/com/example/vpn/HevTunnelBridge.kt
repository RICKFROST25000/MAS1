package com.example.vpn

import com.example.core.model.UpstreamPins
import java.lang.reflect.Method

data class HevTunnelStats(
    val txPackets: Long,
    val txBytes: Long,
    val rxPackets: Long,
    val rxBytes: Long
)

/**
 * Safe reflection wrapper around the official heiher/hev-socks5-tunnel JNI contract:
 *   package hev.htproxy;
 *   public final class TProxyService {
 *       public static native boolean TProxyStartService(String config_path, int fd);
 *       public static native boolean TProxyStopService();
 *       public static native boolean TProxyIsRunning();
 *       public static native long[] TProxyGetStats();
 *   }
 *
 * Avoids duplicate-class collisions when hev-socks5-tunnel.aar is dropped into app/libs/
 * and prevents UnsatisfiedLinkError crashes when running without native binaries.
 */
class HevTunnelBridge {

    private var startMethod: Method? = null
    private var stopMethod: Method? = null
    private var isRunningMethod: Method? = null
    private var getStatsMethod: Method? = null
    private var initialized = false
    private var loadError: String? = null

    fun ensureLoaded(): Result<Unit> {
        if (initialized) {
            return if (loadError == null) Result.success(Unit) else Result.failure(IllegalStateException(loadError))
        }
        initialized = true
        return runCatching {
            val clazz = Class.forName(UpstreamPins.HEV_JNI_CLASS)
            startMethod = clazz.getMethod("TProxyStartService", String::class.java, Int::class.javaPrimitiveType)
            stopMethod = clazz.getMethod("TProxyStopService")
            isRunningMethod = clazz.getMethod("TProxyIsRunning")
            getStatsMethod = clazz.getMethod("TProxyGetStats")
            loadError = null
        }.onFailure { err ->
            loadError = "Official ${UpstreamPins.HEV_JNI_CLASS} (${UpstreamPins.HEV_TAG}) is not available: ${err.message}"
        }
    }

    fun startService(configPath: String, tunFd: Int): Result<Boolean> {
        val loaded = ensureLoaded()
        if (loaded.isFailure) return Result.failure(loaded.exceptionOrNull()!!)
        return runCatching {
            (startMethod?.invoke(null, configPath, tunFd) as? Boolean) ?: false
        }
    }

    fun stopService(): Result<Boolean> {
        if (!initialized || loadError != null) return Result.success(false)
        return runCatching {
            (stopMethod?.invoke(null) as? Boolean) ?: false
        }
    }

    fun isRunning(): Boolean {
        if (!initialized || loadError != null) return false
        return runCatching {
            (isRunningMethod?.invoke(null) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    fun getStats(): HevTunnelStats? {
        if (!initialized || loadError != null) return null
        return runCatching {
            val raw = getStatsMethod?.invoke(null) as? LongArray ?: return null
            if (raw.size >= 4) {
                HevTunnelStats(
                    txPackets = raw[0],
                    txBytes = raw[1],
                    rxPackets = raw[2],
                    rxBytes = raw[3]
                )
            } else {
                null
            }
        }.getOrNull()
    }
}
