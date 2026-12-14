package com.nexo.filemanager.core.features

enum class FeatureStability {
    STABLE,
    EXPERIMENTAL,
    DISABLED,
}

data class FeatureFlagSpec(
    val id: String,
    val defaultTitle: String,
    val description: String,
    val stability: FeatureStability,
    val defaultEnabled: Boolean,
)

data class FeatureFlagState(
    val spec: FeatureFlagSpec,
    val enabled: Boolean,
)

object NexoFeatureFlagCatalog {
    const val FLAG_ISOLATED_ARCHIVE_PROCESS = "isolated_archive_process"
    const val FLAG_NATURAL_LANGUAGE_SEARCH = "natural_language_search"
    const val FLAG_FILE_OPS_UNDO_JOURNAL = "file_ops_undo_journal"
    const val FLAG_NXVAULT_CONTAINER = "nxvault_encrypted_container"
    const val FLAG_CONFIRMED_CLEANUP = "confirmed_temp_cleanup"

    val all: List<FeatureFlagSpec> = listOf(
        FeatureFlagSpec(
            id = FLAG_CONFIRMED_CLEANUP,
            defaultTitle = "Confirmed Temp & Junk Cleanup",
            description = "Rule-based scanner for .tmp, .log, .bak, stale APK, and empty folders with explicit confirmation before deletion.",
            stability = FeatureStability.STABLE,
            defaultEnabled = true,
        ),
        FeatureFlagSpec(
            id = FLAG_ISOLATED_ARCHIVE_PROCESS,
            defaultTitle = "Isolated :archive Worker Process",
            description = "Parse large or malformed ZIP/7z/TAR/RAR headers inside an isolated Android :archive process via AIDL.",
            stability = FeatureStability.EXPERIMENTAL,
            defaultEnabled = true,
        ),
        FeatureFlagSpec(
            id = FLAG_NATURAL_LANGUAGE_SEARCH,
            defaultTitle = "Natural Language Search Filters",
            description = "Translate English/Vietnamese phrases (e.g. 'large videos', 'ảnh tuần này') into structured FTS5 queries.",
            stability = FeatureStability.EXPERIMENTAL,
            defaultEnabled = true,
        ),
        FeatureFlagSpec(
            id = FLAG_FILE_OPS_UNDO_JOURNAL,
            defaultTitle = "File Operations Undo Journal",
            description = "Record Copy, Move, and Rename history in SQLite and allow safe reverting when targets are unmodified.",
            stability = FeatureStability.EXPERIMENTAL,
            defaultEnabled = true,
        ),
        FeatureFlagSpec(
            id = FLAG_NXVAULT_CONTAINER,
            defaultTitle = "Shareable .nxvault AES-256-GCM",
            description = "Export and decrypt portable password-protected .nxvault encrypted containers.",
            stability = FeatureStability.EXPERIMENTAL,
            defaultEnabled = true,
        ),
    )

    fun resolve(overrides: Map<String, Boolean>): List<FeatureFlagState> {
        return all.map { spec ->
            val effective = when (spec.stability) {
                FeatureStability.DISABLED -> false
                FeatureStability.STABLE, FeatureStability.EXPERIMENTAL ->
                    overrides[spec.id] ?: spec.defaultEnabled
            }
            FeatureFlagState(spec = spec, enabled = effective)
        }
    }

    fun isEnabled(flagId: String, overrides: Map<String, Boolean>): Boolean {
        val spec = all.firstOrNull { it.id == flagId } ?: return false
        if (spec.stability == FeatureStability.DISABLED) return false
        return overrides[flagId] ?: spec.defaultEnabled
    }
}
