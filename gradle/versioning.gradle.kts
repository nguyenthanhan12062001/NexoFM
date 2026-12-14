import groovy.json.JsonSlurper
import java.io.ByteArrayOutputStream

/**
 * Centralized application versioning, Git history validation, changelog generation,
 * and workflow validation tasks backed by root version.json.
 */
object VersionConfig {
    data class ChannelVersion(
        val versionName: String,
        val versionCode: Int,
        val minimumSupportedVersionCode: Int,
        val releaseDate: String,
        val tag: String,
        val apkName: String,
        val sha256: String,
    )

    data class AppVersionManifest(
        val repository: String,
        val defaultChannel: String,
        val stable: ChannelVersion,
        val beta: ChannelVersion,
    )
    fun loadVersionManifest(rootProjectDir: File): AppVersionManifest {
        val versionFile = File(rootProjectDir, "version.json")
        if (!versionFile.exists()) {
            throw GradleException("Missing version.json at ${versionFile.absolutePath}")
        }
        @Suppress("UNCHECKED_CAST")
        val json = JsonSlurper().parse(versionFile) as Map<String, Any>

        fun parseChannel(key: String): ChannelVersion {
            @Suppress("UNCHECKED_CAST")
            val map = json[key] as? Map<String, Any>
                ?: throw GradleException("version.json missing '$key' block")
            return ChannelVersion(
                versionName = map["versionName"].toString(),
                versionCode = (map["versionCode"] as Number).toInt(),
                minimumSupportedVersionCode = (map["minimumSupportedVersionCode"] as Number).toInt(),
                releaseDate = map["releaseDate"].toString(),
                tag = map["tag"].toString(),
                apkName = map["apkName"].toString(),
                sha256 = map["sha256"]?.toString().orEmpty(),
            )
        }

        return AppVersionManifest(
            repository = json["repository"]?.toString() ?: "nguyenthanhan12062001/NexoFM",
            defaultChannel = json["defaultChannel"]?.toString() ?: "stable",
            stable = parseChannel("stable"),
            beta = parseChannel("beta"),
        )
    }

    fun runGitCommand(workingDir: File, vararg args: String): Pair<Int, String> {
        val stdout = ByteArrayOutputStream()
        val process = ProcessBuilder(listOf("git") + args)
            .directory(workingDir)
            .redirectErrorStream(true)
            .start()
        process.inputStream.copyTo(stdout)
        val exitCode = process.waitFor()
        return exitCode to stdout.toString("UTF-8").trim()
    }
}

extra["loadVersionManifest"] = { dir: File -> VersionConfig.loadVersionManifest(dir) }

val versioningRepoRootPath: String = rootDir.absolutePath
val versioningStrictGit: Boolean = (findProperty("strictGitHistory")?.toString()?.toBoolean()) ?: false

tasks.register("validateVersionHistory") {
    group = "verification"
    description = "Validates version.json monotonicity, channel isolation, and Git tag/commit history."
    notCompatibleWithConfigurationCache("Inspects Git commit and tag history dynamically.")

    val repoRootPath = versioningRepoRootPath
    val strictGit = versioningStrictGit

    doLast {
        val repoRoot = File(repoRootPath)
        val manifest = VersionConfig.loadVersionManifest(repoRoot)
        val versionFile = File(repoRoot, "version.json")
        @Suppress("UNCHECKED_CAST")
        val rootJson = JsonSlurper().parse(versionFile) as Map<String, Any>
        @Suppress("UNCHECKED_CAST")
        val history = rootJson["history"] as? List<Map<String, Any>> ?: emptyList()

        // 1. Validate positive versionCodes & minSupported bounds
        if (manifest.stable.versionCode <= 0 || manifest.beta.versionCode <= 0) {
            throw GradleException("versionCode must be > 0 for both stable and beta channels.")
        }
        if (manifest.stable.versionCode == manifest.beta.versionCode) {
            throw GradleException("Stable and Beta cannot share the same versionCode (${manifest.stable.versionCode}).")
        }
        if (manifest.stable.minimumSupportedVersionCode > manifest.stable.versionCode) {
            throw GradleException("stable.minimumSupportedVersionCode cannot exceed stable.versionCode.")
        }

        // 2. Validate monotonic history & immutable versionCode per versionName
        val seenCodes = mutableMapOf<Int, String>()
        val nameToCode = mutableMapOf<String, Int>()
        var maxHistoricalCode = 0
        for (entry in history) {
            val code = (entry["versionCode"] as Number).toInt()
            val name = entry["versionName"].toString()
            if (seenCodes.containsKey(code) && seenCodes[code] != name) {
                throw GradleException("Duplicate versionCode $code found for $name and ${seenCodes[code]}.")
            }
            if (nameToCode.containsKey(name) && nameToCode[name] != code) {
                throw GradleException("Version '$name' changed versionCode (${nameToCode[name]} -> $code).")
            }
            seenCodes[code] = name
            nameToCode[name] = code
            if (code > maxHistoricalCode) maxHistoricalCode = code
        }

        if (manifest.stable.versionCode < maxHistoricalCode &&
            nameToCode[manifest.stable.versionName] != manifest.stable.versionCode
        ) {
            throw GradleException(
                "stable.versionCode (${manifest.stable.versionCode}) is lower than historical max ($maxHistoricalCode)."
            )
        }

        // 3. Git repository history & tag verification
        val (gitCheckCode, isInsideGit) = VersionConfig.runGitCommand(repoRoot, "rev-parse", "--is-inside-work-tree")
        if (gitCheckCode != 0 || isInsideGit != "true") {
            val msg = "Git repository not initialized; skipping Git commit/tag history verification."
            if (strictGit) throw GradleException(msg) else logger.lifecycle("WARN: $msg")
            return@doLast
        }

        val (_, isShallow) = VersionConfig.runGitCommand(repoRoot, "rev-parse", "--is-shallow-repository")
        if (isShallow == "true") {
            val msg = "Shallow Git clone detected. Fetch full history (fetch-depth: 0) to validate version tags."
            if (strictGit) throw GradleException(msg) else logger.lifecycle("WARN: $msg")
        }

        // Inspect historical version.json commits to verify versionCode was never lowered or mutated
        val (logCode, commitsOut) = VersionConfig.runGitCommand(repoRoot, "log", "--format=%H", "--", "version.json")
        if (logCode == 0 && commitsOut.isNotBlank()) {
            val commits = commitsOut.lines().reversed()
            var prevMax = 0
            val releasedNameCode = mutableMapOf<String, Int>()
            for (sha in commits) {
                val (showCode, content) = VersionConfig.runGitCommand(repoRoot, "show", "$sha:version.json")
                if (showCode == 0 && content.isNotBlank()) {
                    @Suppress("UNCHECKED_CAST")
                    val past = JsonSlurper().parseText(content) as Map<String, Any>
                    listOf("stable", "beta").forEach { ch ->
                        @Suppress("UNCHECKED_CAST")
                        val block = past[ch] as? Map<String, Any> ?: return@forEach
                        val vName = block["versionName"].toString()
                        val vCode = (block["versionCode"] as Number).toInt()
                        val prevAssigned = releasedNameCode[vName]
                        if (prevAssigned != null && prevAssigned != vCode) {
                            throw GradleException("Git history violation at $sha: versionName '$vName' changed versionCode $prevAssigned -> $vCode")
                        }
                        releasedNameCode[vName] = vCode
                        if (vCode > prevMax) prevMax = vCode
                    }
                }
            }
            val currentMax = maxOf(manifest.stable.versionCode, manifest.beta.versionCode)
            if (currentMax < prevMax) {
                throw GradleException("Current versionCode ($currentMax) is lower than previous Git history max ($prevMax).")
            }
        }

        // Verify app tags point to valid commits and match version.json at that commit
        val (tagCode, tagLines) = VersionConfig.runGitCommand(repoRoot, "tag", "--list", "v*")
        if (tagCode == 0 && tagLines.isNotBlank()) {
            for (tag in tagLines.lines().filter { it.isNotBlank() }) {
                val (revCode, commitSha) = VersionConfig.runGitCommand(repoRoot, "rev-list", "-n", "1", tag)
                if (revCode != 0 || commitSha.isBlank()) {
                    throw GradleException("Release tag '$tag' does not resolve to a valid commit.")
                }
                val (showCode, jsonAtTag) = VersionConfig.runGitCommand(repoRoot, "show", "$commitSha:version.json")
                if (showCode == 0 && jsonAtTag.isNotBlank()) {
                    @Suppress("UNCHECKED_CAST")
                    val tagManifest = JsonSlurper().parseText(jsonAtTag) as Map<String, Any>
                    val matched = listOf("stable", "beta").any { ch ->
                        @Suppress("UNCHECKED_CAST")
                        val block = tagManifest[ch] as? Map<String, Any>
                        block?.get("tag")?.toString() == tag
                    }
                    if (!matched) {
                        throw GradleException("Tag '$tag' at commit $commitSha does not match version.json tag entry.")
                    }
                }
            }
        }
        logger.lifecycle("validateVersionHistory PASSED: stable=${manifest.stable.versionName}(${manifest.stable.versionCode}), beta=${manifest.beta.versionName}(${manifest.beta.versionCode})")
    }
}

tasks.register("generateChangelog") {
    group = "documentation"
    description = "Generates independent CHANGELOG.md (Stable) and CHANGELOG_BETA.md (Beta) from version.json and Git history."
    notCompatibleWithConfigurationCache("Generates release markdown files directly from version.json.")

    val repoRootPath = versioningRepoRootPath

    doLast {
        val repoRoot = File(repoRootPath)
        val versionFile = File(repoRoot, "version.json")
        @Suppress("UNCHECKED_CAST")
        val rootJson = JsonSlurper().parse(versionFile) as Map<String, Any>
        @Suppress("UNCHECKED_CAST")
        val history = rootJson["history"] as? List<Map<String, Any>> ?: emptyList()

        fun buildMarkdown(channel: String, title: String): String {
            val entries = history.filter { it["channel"]?.toString() == channel }.reversed()
            val sb = StringBuilder()
            sb.appendLine("# $title")
            sb.appendLine()
            sb.appendLine("_Tự động tổng hợp từ `version.json` và lịch sử Git. Kênh `$channel` hoàn toàn tách biệt._")
            sb.appendLine()
            for (entry in entries) {
                val vName = entry["versionName"]
                val vCode = entry["versionCode"]
                val date = entry["releaseDate"]
                val tag = entry["tag"]
                val notes = entry["notes"]
                sb.appendLine("## $vName (Code: $vCode) — $date")
                sb.appendLine("- **Kênh:** `$channel` · **Tag:** `$tag`")
                sb.appendLine("- $notes")
                sb.appendLine()
            }
            return sb.toString()
        }

        File(repoRoot, "CHANGELOG.md").writeText(buildMarkdown("stable", "Nexo File — Stable Changelog"))
        File(repoRoot, "CHANGELOG_BETA.md").writeText(buildMarkdown("beta", "Nexo File — Beta Changelog"))
        logger.lifecycle("Generated CHANGELOG.md and CHANGELOG_BETA.md")
    }
}

tasks.register("validateWorkflows") {
    group = "verification"
    description = "Validates GitHub Actions workflow lifecycle files and metadata."
    notCompatibleWithConfigurationCache("Runs Python workflow lifecycle validation script.")

    val repoRootPath = versioningRepoRootPath

    doLast {
        val repoRoot = File(repoRootPath)
        val wfDir = File(repoRoot, ".github/workflows")
        if (!wfDir.exists()) {
            throw GradleException("Missing .github/workflows directory")
        }
        val script = File(repoRoot, "scripts/ci/workflow_lifecycle.py")
        if (script.exists()) {
            val process = ProcessBuilder("python3", script.absolutePath, "--validate")
                .directory(repoRoot)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            logger.lifecycle(output)
            if (exitCode != 0) {
                throw GradleException("Workflow validation failed with exit code $exitCode")
            }
        }
    }
}

tasks.register("updateManifestChecksums") {
    group = "publishing"
    description = "Computes SHA-256 of built APK (-PapkFile=...) and stamps it into version.json for -Pchannel=stable|beta."
    notCompatibleWithConfigurationCache("Reads APK file and updates version.json.")

    val repoRootPath = versioningRepoRootPath
    val channelArg = (findProperty("channel")?.toString() ?: "stable").lowercase()
    val apkPathArg = findProperty("apkFile")?.toString().orEmpty()

    doLast {
        if (apkPathArg.isBlank()) {
            throw GradleException("Missing required property -PapkFile=<path-to-apk>")
        }
        val apkFile = File(apkPathArg)
        if (!apkFile.isFile) {
            throw GradleException("APK file not found: ${apkFile.absolutePath}")
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        apkFile.inputStream().use { input ->
            val buf = ByteArray(32 * 1024)
            var r: Int
            while (input.read(buf).also { r = it } != -1) {
                digest.update(buf, 0, r)
            }
        }
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        val repoRoot = File(repoRootPath)
        val versionFile = File(repoRoot, "version.json")
        @Suppress("UNCHECKED_CAST")
        val jsonMap = JsonSlurper().parse(versionFile) as MutableMap<String, Any>
        @Suppress("UNCHECKED_CAST")
        val block = jsonMap[channelArg] as? MutableMap<String, Any>
            ?: throw GradleException("Channel '$channelArg' not found in version.json")
        block["sha256"] = shaHex
        val formatted = groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(jsonMap)) + "\n"
        versionFile.writeText(formatted)
        logger.lifecycle("Stamped $channelArg.sha256 = $shaHex into version.json")
    }
}
