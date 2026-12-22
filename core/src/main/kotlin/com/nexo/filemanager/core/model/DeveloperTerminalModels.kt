package com.nexo.filemanager.core.model

import kotlinx.serialization.Serializable

/**
 * Accent phosphor palette variants for the unlockable Hacker theme.
 */
enum class HackerAccentVariant(val storageToken: String, val label: String) {
    GREEN("Green", "Phosphor Green"),
    AMBER("Amber", "Amber CRT"),
    CYAN("Cyan", "Cyber Cyan"),
    ;

    companion object {
        fun fromToken(token: String?): HackerAccentVariant =
            entries.firstOrNull { it.storageToken.equals(token?.trim(), ignoreCase = true) } ?: GREEN
    }
}

/**
 * Execution backend for the embedded developer terminal.
 */
enum class ShellExecutionMode {
    SHIZUKU_SHELL,
    APP_SANDBOX,
}

/**
 * Logcat priority filter flags matching Android `logcat` CLI syntax.
 */
enum class ShellLogcatLevel(val flag: String, val label: String) {
    ALL("V", "All"),
    VERBOSE("V", "V"),
    DEBUG("D", "D"),
    INFO("I", "I"),
    WARN("W", "W"),
    ERROR("E", "E"),
}

/**
 * Installed app metadata used to filter Logcat output by application UID/package.
 */
data class AppLogTarget(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
)

/**
 * Capture duration mode for per-app Logcat.
 */
enum class AppLogcatCaptureMode {
    DUMP_ALL,
    CONTINUOUS,
}

/**
 * Output destination for per-app Logcat captures.
 */
enum class AppLogcatOutputMode {
    TERMINAL,
    TXT_FILE,
}

/**
 * Preloaded aShell-style command preset categorized for quick access.
 */
data class ShellCommandPreset(
    val id: String,
    val title: String,
    val command: String,
    val category: String,
    val description: String,
    val isStreaming: Boolean = false,
)

/**
 * User-defined multi-command script run sequentially inside the developer terminal.
 */
@Serializable
data class ShellMacro(
    val id: String,
    val name: String,
    val commands: List<String>,
)

/**
 * Live diagnostic snapshot for the hidden Developer Console inspector tab.
 */
data class DeveloperInspectorSnapshot(
    val nativeLoaded: Boolean = false,
    val abi: String = "",
    val appVersion: String = "",
    val androidSdk: Int = 0,
    val deviceModel: String = "",
    val ramSummary: String = "",
    val shizukuUid: Int? = null,
    val shizukuActive: Boolean = false,
    val dbPath: String = "",
    val dbSizeBytes: Long = 0L,
    val indexedEntriesCount: Long = 0L,
    val ftsEntriesCount: Long = 0L,
    val filesDir: String = "",
    val cacheDir: String = "",
    val isLoading: Boolean = false,
)

/**
 * Curated ADB/shell presets and safety helpers inspired by aShell (`in.sunilpaulmathew.ashell`).
 */
object DeveloperShellCatalog {
    const val MAX_HISTORY_ITEMS = 40
    const val MAX_TERMINAL_LINES = 1500
    const val MAX_LOGCAT_LINES = 800

    val categories: List<String> = listOf(
        "System",
        "Storage",
        "Packages",
        "Logcat",
        "Network",
        "Memory",
    )

    val presets: List<ShellCommandPreset> = listOf(
        // System
        ShellCommandPreset("sys_id", "UID / Context", "id", "System", "Show current shell or sandbox UID/GID"),
        ShellCommandPreset("sys_uname", "Kernel Version", "uname -a", "System", "Print kernel version and architecture"),
        ShellCommandPreset("sys_prop", "Device Model & SDK", "getprop ro.product.manufacturer && getprop ro.product.model && getprop ro.build.version.release && getprop ro.build.version.sdk", "System", "Print manufacturer, model, Android version, and API"),
        ShellCommandPreset("sys_uptime", "Uptime & Load", "uptime", "System", "Show uptime and load average"),
        ShellCommandPreset("sys_wm", "Display Size", "wm size && wm density", "System", "Show physical screen resolution and DPI"),
        ShellCommandPreset("sys_top", "Top Processes", "top -n 1 -b | head -n 30", "System", "One-shot snapshot of top CPU processes"),
        // Storage
        ShellCommandPreset("stg_df", "Disk Usage", "df -h", "Storage", "Show mounted partitions and free space"),
        ShellCommandPreset("stg_ls", "List /sdcard", "ls -la /sdcard", "Storage", "List primary shared storage root"),
        ShellCommandPreset("stg_du", "Downloads Size", "du -sh /sdcard/Download/* 2>/dev/null | head -n 30", "Storage", "Summarize top items in Downloads"),
        ShellCommandPreset("stg_mount", "Mount Points", "mount | grep -E 'fuse|sdcardfs|ext4|f2fs' | head -n 25", "Storage", "Inspect storage filesystem mounts"),
        // Packages
        ShellCommandPreset("pkg_3p", "Third-party Apps", "pm list packages -3 | sort", "Packages", "List user-installed packages"),
        ShellCommandPreset("pkg_sys", "System Packages", "pm list packages -s | head -n 50", "Packages", "List first 50 system packages"),
        ShellCommandPreset("pkg_nexo", "NexoFM Package Info", "dumpsys package com.nexo.filemanager.app | head -n 45", "Packages", "Inspect NexoFM version and flags"),
        ShellCommandPreset("pkg_path", "NexoFM APK Path", "pm path com.nexo.filemanager.app", "Packages", "Locate installed NexoFM APK path"),
        // Logcat
        ShellCommandPreset("log_err", "Errors Only (Dump)", "logcat -d *:E | tail -n 120", "Logcat", "Dump last 120 error lines from logcat"),
        ShellCommandPreset("log_warn", "Warnings & Errors", "logcat -d *:W | tail -n 120", "Logcat", "Dump last 120 warning/error lines"),
        ShellCommandPreset("log_stream", "Live Logcat Stream", "logcat -v time *:I", "Logcat", "Stream live info-level logcat output", isStreaming = true),
        ShellCommandPreset("log_dmesg", "Kernel Messages", "dmesg | tail -n 80", "Logcat", "Show recent kernel ring buffer messages"),
        // Network
        ShellCommandPreset("net_ip", "IP Interfaces", "ip addr show | grep -E '^[0-9]+:|inet '", "Network", "Show active network interfaces and IP addresses"),
        ShellCommandPreset("net_ping", "Ping 1.1.1.1", "ping -c 4 1.1.1.1", "Network", "Check basic IP connectivity (4 packets)"),
        ShellCommandPreset("net_ports", "Listening Ports", "ss -tuln 2>/dev/null || netstat -tuln 2>/dev/null", "Network", "List listening TCP/UDP sockets"),
        ShellCommandPreset("net_wifi", "Wi-Fi Summary", "dumpsys wifi | grep -E 'Wi-Fi is|mWifiInfo|SSID' | head -n 15", "Network", "Inspect current Wi-Fi state"),
        // Memory & Battery
        ShellCommandPreset("mem_info", "Memory Info", "cat /proc/meminfo | head -n 15", "Memory", "Read kernel RAM counters"),
        ShellCommandPreset("mem_nexo", "NexoFM Memory", "dumpsys meminfo com.nexo.filemanager.app | head -n 35", "Memory", "Inspect NexoFM PSS/heap usage"),
        ShellCommandPreset("mem_bat", "Battery Status", "dumpsys battery", "Memory", "Show battery level, temp, and charging state"),
    )

    val autocompleteCommands: List<String> = listOf(
        "id",
        "ls -la",
        "pwd",
        "cd ",
        "df -h",
        "du -sh ",
        "cat ",
        "grep ",
        "find ",
        "uname -a",
        "uptime",
        "getprop",
        "setprop ",
        "settings list global",
        "settings list system",
        "settings list secure",
        "pm list packages -3",
        "pm path ",
        "pm clear ",
        "pm uninstall ",
        "am force-stop ",
        "am start ",
        "dumpsys battery",
        "dumpsys meminfo ",
        "dumpsys package ",
        "dumpsys wifi",
        "dumpsys activity top",
        "wm size",
        "wm density",
        "logcat -d *:E",
        "logcat -v time",
        "top -n 1 -b",
        "ps -A",
        "ip addr show",
        "ping -c 4 1.1.1.1",
        "netstat -tuln",
        "ss -tuln",
        "dmesg",
        "date",
        "whoami",
    )

    private val destructivePatterns: List<Regex> = listOf(
        Regex("""(^|[;&|\s])rm\s+-[^\n]*r[^\n]*f|(^|[;&|\s])rm\s+-[^\n]*f[^\n]*r""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])rm\s+-rf\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])pm\s+uninstall\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])pm\s+clear\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])pm\s+disable(-user)?\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])settings\s+put\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])settings\s+delete\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])dd\s+""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])mkfs(\.\w+)?\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])format\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])(reboot|shutdown|poweroff)\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])chmod\s+.*-R\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])chown\s+.*-R\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])killall\b""", RegexOption.IGNORE_CASE),
        Regex("""(^|[;&|\s])svc\s+(wifi|data)\s+disable\b""", RegexOption.IGNORE_CASE),
    )

    fun isPotentiallyDestructive(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return false
        return destructivePatterns.any { it.containsMatchIn(trimmed) }
    }

    fun buildLogcatCommand(
        level: ShellLogcatLevel,
        tagFilter: String,
        pidFilter: Int? = null,
    ): String {
        val sb = StringBuilder("logcat -v time")
        if (pidFilter != null && pidFilter > 0) {
            sb.append(" --pid=").append(pidFilter)
        }
        val cleanTag = tagFilter.trim().replace(Regex("""[^A-Za-z0-9._\-]"""), "")
        if (cleanTag.isNotEmpty()) {
            sb.append(' ').append(cleanTag).append(':').append(level.flag).append(" *:S")
        } else if (level != ShellLogcatLevel.ALL) {
            sb.append(" *:").append(level.flag)
        }
        return sb.toString()
    }

    fun buildAppLogcatCommand(
        packageName: String,
        uid: Int?,
        sdkInt: Int,
        level: ShellLogcatLevel,
        captureMode: AppLogcatCaptureMode,
        clearBufferFirst: Boolean = false,
    ): String {
        val cleanPkg = packageName.trim()
            .replace(Regex("""[^A-Za-z0-9._\-]"""), "")
            .ifEmpty { "com.nexo.filemanager.app" }
        val levelArg = if (level == ShellLogcatLevel.ALL) "" else " *:${level.flag}"
        val clearPrefix = if (clearBufferFirst) "logcat -c 2>/dev/null; " else ""
        return if (sdkInt >= 29 && uid != null && uid > 0) {
            val dumpFlag = if (captureMode == AppLogcatCaptureMode.DUMP_ALL) "-d " else ""
            "${clearPrefix}logcat ${dumpFlag}-v time --uid=$uid$levelArg"
        } else {
            when (captureMode) {
                AppLogcatCaptureMode.DUMP_ALL ->
                    "${clearPrefix}PID=\$(pidof -s $cleanPkg 2>/dev/null); if [ -n \"\$PID\" ]; then logcat -d -v time --pid=\"\$PID\"$levelArg; else echo \"[app not running: $cleanPkg]\"; fi"
                AppLogcatCaptureMode.CONTINUOUS ->
                    "${clearPrefix}while true; do PID=\$(pidof -s $cleanPkg 2>/dev/null); if [ -n \"\$PID\" ]; then logcat -v time --pid=\"\$PID\"$levelArg; fi; sleep 1; done"
            }
        }
    }

    fun suggestCommands(input: String, history: List<String>, maxItems: Int = 6): List<String> {
        val q = input.trim()
        if (q.isEmpty()) return emptyList()
        val combined = LinkedHashSet<String>()
        history.asSequence()
            .filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
            .forEach { combined.add(it) }
        autocompleteCommands.asSequence()
            .filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
            .forEach { combined.add(it) }
        presets.asSequence()
            .map { it.command }
            .filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
            .forEach { combined.add(it) }
        return combined.take(maxItems).toList()
    }

    fun formatDeviceInfoSummary(snapshot: DeveloperInspectorSnapshot): String = buildString {
        appendLine("NexoFM Diagnostics Summary")
        appendLine("Version: ${snapshot.appVersion.ifBlank { "unknown" }}")
        appendLine("Device: ${snapshot.deviceModel.ifBlank { "unknown" }}")
        appendLine("Android SDK: ${snapshot.androidSdk}")
        appendLine("ABI: ${snapshot.abi.ifBlank { "unknown" }}")
        appendLine("Native Core Loaded: ${snapshot.nativeLoaded}")
        appendLine("RAM: ${snapshot.ramSummary.ifBlank { "unknown" }}")
        appendLine("Shizuku: ${if (snapshot.shizukuActive) "Active (uid=${snapshot.shizukuUid ?: "?"})" else "Inactive"}")
        appendLine("Index DB entries: ${snapshot.indexedEntriesCount} | FTS5: ${snapshot.ftsEntriesCount}")
        appendLine("Index DB size: ${snapshot.dbSizeBytes} bytes")
    }.trim()
}
