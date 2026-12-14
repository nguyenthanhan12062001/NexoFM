// Top-level build file where you can add configuration options common to all sub-projects/modules.
import groovy.json.JsonOutput

plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.androidx.baselineprofile) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
}

apply(from = "gradle/versioning.gradle.kts")

tasks.register("verifyModuleArchitecture") {
  group = "verification"
  description = "Verifies module layering rules: feature-* modules never depend on :app; :core remains pure JVM."
  notCompatibleWithConfigurationCache("Inspects module build files dynamically.")

  val rootPath = rootDir.absolutePath
  doLast {
    val root = File(rootPath)
    val violations = mutableListOf<String>()

    root.listFiles { f -> f.isDirectory && f.name.startsWith("feature-") }?.forEach { modDir ->
      val buildFile = File(modDir, "build.gradle.kts")
      if (buildFile.exists()) {
        val text = buildFile.readText()
        if (text.contains("""project(":app")""") || text.contains("""project(':app')""")) {
          violations.add("${modDir.name}/build.gradle.kts must not depend on :app")
        }
        if (text.contains("""project(":benchmark")""") || text.contains("""project(":baselineprofile")""")) {
          violations.add("${modDir.name}/build.gradle.kts must not depend on benchmark/baselineprofile")
        }
      }
    }

    val coreBuild = File(root, "core/build.gradle.kts")
    if (coreBuild.exists()) {
      val text = coreBuild.readText()
      if (text.contains("android.library") || text.contains("android.application")) {
        violations.add("core/build.gradle.kts must stay a pure Kotlin JVM module without Android plugins")
      }
    }
    val coreSrc = File(root, "core/src/main")
    coreSrc.walkTopDown().filter { it.extension == "kt" }.forEach { kt ->
      val content = kt.readText()
      if (Regex("""^\s*import\s+android\.""", RegexOption.MULTILINE).containsMatchIn(content)) {
        violations.add("${kt.relativeTo(root).path} imports android.* inside pure :core module")
      }
    }

    if (violations.isNotEmpty()) {
      throw GradleException("Architecture check failed:\n - " + violations.joinToString("\n - "))
    }
    logger.lifecycle("verifyModuleArchitecture PASSED: feature-* isolation and pure :core verified.")
  }
}

tasks.register("generateOpenSourceLicenses") {
  group = "documentation"
  description = "Generates app/src/main/assets/open_source_licenses.json from gradle/libs.versions.toml."
  notCompatibleWithConfigurationCache("Parses version catalog TOML and writes JSON asset.")

  val rootPath = rootDir.absolutePath
  doLast {
    val root = File(rootPath)
    val toml = File(root, "gradle/libs.versions.toml")
    if (!toml.exists()) throw GradleException("Missing gradle/libs.versions.toml")

    val versions = mutableMapOf<String, String>()
    val entries = mutableListOf<Map<String, String>>()
    var section = ""
    for (rawLine in toml.readLines()) {
      val line = rawLine.trim()
      if (line.isEmpty() || line.startsWith("#")) continue
      if (line.startsWith("[") && line.endsWith("]")) {
        section = line.substring(1, line.length - 1)
        continue
      }
      if (section == "versions") {
        val m = Regex("""^([A-Za-z0-9_-]+)\s*=\s*"([^"]+)"""").matchEntire(line)
        if (m != null) versions[m.groupValues[1]] = m.groupValues[2]
      } else if (section == "libraries") {
        val g = Regex("""group\s*=\s*"([^"]+)"""").find(line)?.groupValues?.get(1) ?: continue
        val n = Regex("""name\s*=\s*"([^"]+)"""").find(line)?.groupValues?.get(1) ?: continue
        val vRef = Regex("""version\.ref\s*=\s*"([^"]+)"""").find(line)?.groupValues?.get(1)
        val vDirect = Regex("""version\s*=\s*"([^"]+)"""").find(line)?.groupValues?.get(1)
        val ver = vDirect ?: (vRef?.let { versions[it] } ?: "BOM")
        val license = when {
          g == "junit" -> "Eclipse Public License 1.0"
          g == "com.github.junrar" -> "LGPL / UnRAR Restriction"
          g == "com.github.mwiede" -> "BSD-style License"
          g == "org.tukaani" -> "Public Domain"
          g.startsWith("org.robolectric") -> "MIT License"
          else -> "Apache License 2.0"
        }
        entries.add(
          linkedMapOf(
            "artifact" to "$g:$n",
            "version" to ver,
            "license" to license,
          )
        )
      }
    }

    val deduped = entries.distinctBy { it["artifact"] }.sortedBy { it["artifact"] }
    val outFile = File(root, "app/src/main/assets/open_source_licenses.json")
    outFile.parentFile.mkdirs()
    outFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(deduped)) + "\n")
    logger.lifecycle("Generated ${outFile.relativeTo(root).path} with ${deduped.size} libraries.")
  }
}
