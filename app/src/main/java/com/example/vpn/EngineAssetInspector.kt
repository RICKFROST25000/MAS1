package com.example.vpn

import com.example.core.config.AbiSelector
import com.example.core.model.EngineAvailability
import com.example.core.model.UpstreamPins
import java.io.File
import java.io.RandomAccessFile
import android.content.Context
import android.os.Build

/**
 * Verifies real native engine artifacts without ever renaming executables to .so
 * or silently falling back to fake engines.
 */
class EngineAssetInspector(private val context: Context) {

    fun inspect(): EngineAvailability {
        val deviceAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val selectedAbi = AbiSelector.selectBestAbi(deviceAbis)

        val (masterDnsOk, masterDnsDetail) = inspectMasterDns(selectedAbi)
        val (hevOk, hevDetail) = inspectHev(selectedAbi)

        return EngineAvailability(
            selectedAbi = selectedAbi,
            supportedDeviceAbis = deviceAbis,
            masterDnsAvailable = masterDnsOk,
            masterDnsDetail = masterDnsDetail,
            hevAvailable = hevOk,
            hevDetail = hevDetail
        )
    }

    private fun inspectMasterDns(selectedAbi: String?): Pair<Boolean, String> {
        if (selectedAbi != "armeabi-v7a") {
            return false to "This build supports armeabi-v7a only; selected ABI was $selectedAbi"
        }
        val result = MasterDnsNative.ensureLoaded()
        return if (result.isSuccess) {
            true to "MasterDnsVPN JNI bridge loaded successfully (armeabi-v7a)"
        } else {
            false to "MasterDnsVPN JNI bridge failed to load: ${result.exceptionOrNull()?.message}"
        }
    }

    private fun inspectHev(selectedAbi: String?): Pair<Boolean, String> {
        if (selectedAbi != "armeabi-v7a") {
            return false to "This build supports armeabi-v7a only; selected ABI was $selectedAbi"
        }
        val result = HevTunnelBridge().ensureLoaded()
        return if (result.isSuccess) {
            true to "HEV JNI class and native library loaded successfully (armeabi-v7a)"
        } else {
            false to "HEV native loading failed: ${result.exceptionOrNull()?.message}"
        }
    }

    /** Checks ELF magic bytes and e_type == ET_DYN (3) for genuine shared libraries. */
    private fun isValidElfSharedObject(file: File): Boolean = readElfType(file) == 3

    /** Checks ELF magic bytes and e_type == ET_EXEC (2) or ET_DYN (3, PIE executable). */
    private fun isValidElfExecutable(file: File): Boolean = readElfType(file) in setOf(2, 3)

    private fun readElfType(file: File): Int? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 20) return null
            val header = ByteArray(18)
            raf.readFully(header)
            val isElf = header[0] == 0x7F.toByte() &&
                header[1] == 'E'.code.toByte() &&
                header[2] == 'L'.code.toByte() &&
                header[3] == 'F'.code.toByte()
            if (!isElf) return null
            val littleEndian = header[5].toInt() == 1
            if (littleEndian) {
                (header[16].toInt() and 0xFF) or ((header[17].toInt() and 0xFF) shl 8)
            } else {
                ((header[16].toInt() and 0xFF) shl 8) or (header[17].toInt() and 0xFF)
            }
        }
    }.getOrNull()
}
