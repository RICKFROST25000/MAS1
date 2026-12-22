package com.example.vpn

/**
 * JNI facade for the MasterDnsVPN Go client built with -buildmode=c-shared.
 */
internal object MasterDnsNative {
    @Volatile
    private var loadFailure: Throwable? = null

    @Volatile
    private var loadAttempted = false

    @Synchronized
    fun ensureLoaded(): Result<Unit> {
        if (!loadAttempted) {
            loadAttempted = true
            runCatching { System.loadLibrary("masterdns_bridge") }
                .onFailure { loadFailure = it }
        }
        val error = loadFailure
        return if (error == null) Result.success(Unit)
        else Result.failure(IllegalStateException("MasterDnsVPN JNI bridge could not load: ${error.message}", error))
    }

    @JvmStatic
    private external fun nativeStart(configPath: String, logPath: String): Int

    @JvmStatic
    private external fun nativeStop(): Int

    @JvmStatic
    private external fun nativeIsRunning(): Boolean

    fun start(configPath: String, logPath: String): Result<Unit> {
        val loaded = ensureLoaded()
        if (loaded.isFailure) return loaded
        return runCatching {
            val result = nativeStart(configPath, logPath)
            check(result == 0 || result == 1) {
                "MasterDnsVPN native start failed (code $result). Check profile configuration and engine logs."
            }
        }
    }

    fun stop(): Result<Unit> {
        val loaded = ensureLoaded()
        if (loaded.isFailure) return Result.success(Unit)
        return runCatching {
            val result = nativeStop()
            check(result == 0) { "MasterDnsVPN did not stop cleanly (code $result)." }
        }
    }

    fun isRunning(): Boolean {
        if (ensureLoaded().isFailure) return false
        return runCatching { nativeIsRunning() }.getOrDefault(false)
    }
}
