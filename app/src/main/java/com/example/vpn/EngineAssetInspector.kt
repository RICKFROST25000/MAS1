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
        if (selectedAbi == null) {
            return false to "Device ABI not in supported list (${UpstreamPins.SUPPORTED_ABIS.joinToString()})"
        }
        // Check for real Go c-shared JNI bridge library (built via -buildmode=c-shared, NOT a renamed binary)
        val nativeDirPath = context.applicationInfo.nativeLibraryDir
        if (!nativeDirPath.isNullOrBlank()) {
            val cSharedLib = File(nativeDirPath, "libmasterdns_bridge.so")
            if (cSharedLib.exists() && isValidElfSharedObject(cSharedLib)) {
                return true to "Go c-shared bridge ready ($selectedAbi): ${cSharedLib.name}"
            }
        }
        // Check for real packaged executable inside app assets or private engine dir
        val extractedBin = File(context.filesDir, "engine/$selectedAbi/masterdnsvpn")
        if (extractedBin.exists() && extractedBin.canExecute() && isValidElfExecutable(extractedBin)) {
            return true to "Executable ready ($selectedAbi): ${extractedBin.name}"
        }
        val assetExists = runCatching {
            context.assets.list("bin/$selectedAbi")?.contains("masterdnsvpn") == true
        }.getOrDefault(false)
        if (assetExists) {
            return false to "Asset found for $selectedAbi, but Android targetSdk ${context.applicationInfo.targetSdkVersion} enforces W^X; build libmasterdns_bridge.so via -buildmode=c-shared in GitHub Actions."
        }
        return false to "Not bundled in this APK ($selectedAbi). Build MasterDnsVPN (${UpstreamPins.MASTERDNS_TAG}) via the GitHub Actions workflow."
    }

    private fun inspectHev(selectedAbi: String?): Pair<Boolean, String> {
        if (selectedAbi == null) {
            return false to "Device ABI not in supported list (${UpstreamPins.SUPPORTED_ABIS.joinToString()})"
        }
        val nativeDirPath = context.applicationInfo.nativeLibraryDir
        val hevSo = if (!nativeDirPath.isNullOrBlank()) File(nativeDirPath, "lib${UpstreamPins.HEV_NATIVE_LIB}.so") else null
        val hevExists = hevSo != null && hevSo.exists()
        val hasJniClass = runCatching {
            Class.forName(UpstreamPins.HEV_JNI_CLASS)
            true
        }.getOrDefault(false)

        return when {
            hevExists && isValidElfSharedObject(hevSo) && hasJniClass ->
                true to "Official ${UpstreamPins.HEV_JNI_CLASS} & ${hevSo.name} verified ($selectedAbi)"
            hevExists && !hasJniClass ->
                false to "${hevSo.name} found, but missing ${UpstreamPins.HEV_JNI_CLASS} class from hev-socks5-tunnel.aar"
            hasJniClass && !hevExists ->
                false to "${UpstreamPins.HEV_JNI_CLASS} found, but lib${UpstreamPins.HEV_NATIVE_LIB}.so missing for $selectedAbi"
            else ->
                false to "Not bundled in this APK ($selectedAbi). Package official hev-socks5-tunnel.aar (${UpstreamPins.HEV_TAG}) via GitHub Actions."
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
