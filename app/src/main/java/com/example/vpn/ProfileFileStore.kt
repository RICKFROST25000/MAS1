package com.example.vpn

import android.content.Context
import com.example.core.config.HevConfigGenerator
import com.example.core.config.MasterDnsConfigGenerator
import com.example.core.model.ProfileConfigFiles
import com.example.core.model.VpnProfile
import java.io.File

/**
 * Manages strictly isolated per-profile directories and generated engine configuration files:
 *   filesDir/profiles/profile_1/{client_config.toml, resolvers.txt, hev_config.yaml, protect.sock}
 *   filesDir/profiles/profile_2/{...}
 *   filesDir/profiles/profile_3/{...}
 */
class ProfileFileStore(private val context: Context) {

    fun filesForProfile(profileId: Int): ProfileConfigFiles {
        require(profileId in 1..3) { "Profile ID must be 1, 2, or 3" }
        val dir = File(context.filesDir, "profiles/profile_$profileId")
        return ProfileConfigFiles(
            profileDirPath = dir.absolutePath,
            masterDnsConfigPath = File(dir, "client_config.toml").absolutePath,
            resolversFilePath = File(dir, "client_resolvers.txt").absolutePath,
            hevConfigPath = File(dir, "hev_config.yaml").absolutePath,
            protectSocketPath = File(dir, "protect.sock").absolutePath
        )
    }

    fun writeProfileConfigs(profile: VpnProfile): ProfileConfigFiles {
        val files = filesForProfile(profile.id)
        val dir = File(files.profileDirPath)
        dir.mkdirs()

        val resolversContent = MasterDnsConfigGenerator.generateResolversFile(profile)
        val masterDnsToml = MasterDnsConfigGenerator.generateClientConfigToml(profile, files, redactSecret = false)
        val hevYaml = HevConfigGenerator.generateHevConfigYaml(profile)

        File(files.resolversFilePath).writeText(resolversContent, Charsets.UTF_8)
        File(files.masterDnsConfigPath).writeText(masterDnsToml, Charsets.UTF_8)
        File(files.hevConfigPath).writeText(hevYaml, Charsets.UTF_8)

        return files
    }
}
