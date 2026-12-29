package com.openclaw.android

import com.google.gson.Gson
import java.net.URI

/**
 * Allow-lists for everything the WebView may ask the native side to run or open.
 * The WebView is untrusted input: it names an ID, native code owns the command behind it.
 */
internal object BridgeGuard {
    data class Executable(
        val executable: String,
        val args: List<String> = emptyList(),
        val firstLineOnly: Boolean = false,
    )

    const val DEFAULT_PLATFORM = "openclaw"

    /** The probes every build has. */
    internal val fixedVersionCommands: Map<String, Executable> =
        mapOf(
            "nodeVersion" to Executable("node", listOf("-v")),
            "gitVersion" to Executable("git", listOf("--version")),
            "openclawVersion" to Executable("openclaw", listOf("--version")),
            "oaVersion" to Executable("oa", listOf("--version"), firstLineOnly = true),
        )

    /**
     * Read-only version probes behind `runProbeAsync`: the fixed ones, plus [DebugProbes] — empty in a
     * release build, which does not even contain them (source set `src/debug` only).
     */
    val versionCommands: Map<String, Executable> = fixedVersionCommands + DebugProbes.versionCommands

    /**
     * Read-only "does it run" check per installed tool (`--version` style). The file being on disk
     * proves nothing: a launcher can stay after a broken install, or break later outside the app.
     * `playwright` is a library (no launcher) and most terminal-only tools are not checked.
     * `code-server` is terminal-only (its npm install fails here) but a copy installed from the
     * terminal is checked like any other, so a broken one never reads as "installed".
     */
    val toolVerifyCommands: Map<String, Executable> =
        mapOf(
            "tmux" to Executable("tmux", listOf("-V")),
            "ttyd" to Executable("ttyd", listOf("--version")),
            "dufs" to Executable("dufs", listOf("--version")),
            "android-tools" to Executable("adb", listOf("--version")),
            "code-server" to Executable("code-server", listOf("--version")),
            "claude-code" to Executable("claude", listOf("--version")),
            "gemini-cli" to Executable("gemini", listOf("--version")),
            "codex-cli" to Executable("codex", listOf("--version")),
        )

    /** Commands the dashboard may type into the terminal (no newline — the user presses Enter). */
    val terminalCommands: Map<String, String> =
        mapOf(
            "openclawGateway" to "openclaw gateway",
            "openclawStatus" to "openclaw status",
            "openclawOnboard" to "openclaw onboard",
            "openclawLogs" to "openclaw logs --follow",
            "oaUpdate" to "oa --update",
            "oaInstall" to "oa --install",
        )

    /** Known platform ids (value: the npm package the install scripts manage). */
    val platformPackages: Map<String, String> = mapOf(DEFAULT_PLATFORM to "openclaw")

    /** Tool ids shown in Settings → Tools. Keep in sync with `android/www/src/screens/SettingsTools.tsx`. */
    val toolIds: Set<String> =
        setOf(
            "tmux",
            "ttyd",
            "dufs",
            "openssh-server",
            "android-tools",
            "chromium",
            "playwright",
            "code-server",
            "claude-code",
            "gemini-cli",
            "codex-cli",
            "opencode",
        )

    /**
     * Tools the app cannot install itself yet: they have no signed install chain, and the
     * apt route is dead (dpkg's hardcoded paths — it reports success without installing). The
     * UI shows them as "can't be installed from the app yet" instead of a false "installed".
     */
    val terminalOnlyTools: Set<String> = setOf("openssh-server", "opencode", "chromium", "code-server")

    /**
     * App tool id → the id `post-setup.sh --tools-only` takes (its `OA_TOOL_IDS`). Every tool the
     * app can install is here; anything else is [terminalOnlyTools] or unknown.
     */
    val toolInstallIds: Map<String, String> =
        listOf(
            "tmux",
            "ttyd",
            "dufs",
            "android-tools",
            "playwright",
            "claude-code",
            "gemini-cli",
            "codex-cli",
        ).associateWith { it }

    /**
     * Keys the setup wizard may save: exactly the variables `post-setup.sh` reads from
     * `tool-selections.conf` (INSTALL_TMUX … INSTALL_CODEX_CLI). The script ignores anything else
     * with a warning, so the app refuses it up front. `playwright` has no UI toggle but the
     * script recognizes it. Keep in sync with the `[7/7] Optional Tools` block in post-setup.sh.
     */
    val toolSelectionIds: Set<String> =
        setOf("tmux", "ttyd", "dufs", "code-server", "playwright", "claude-code", "gemini-cli", "codex-cli")

    /** Managed runs the page may start by kind (`startRun`); the command behind each is in [RunKinds]. */
    val runKinds: Set<String> = setOf(RunKinds.UPDATE, RunKinds.SETUP)

    /** Fixed texts the UI may copy to the clipboard, by ID. */
    val clipboardTexts: Map<String, String> =
        mapOf(
            "ppkCommand" to
                "adb shell device_config set_sync_disabled_for_tests activity_manager/max_phantom_processes 2147483647",
        )

    /**
     * Curated OpenCode Zen model ids shown in Settings → Models. The Zen catalog itself is dynamic
     * (fetched from opencode.ai), so the screen also offers a custom id; keep in sync with
     * `android/www/src/screens/SettingsModels.tsx`.
     */
    val opencodeModels: List<String> =
        listOf(
            "opencode/gpt-5.6-sol",
            "opencode/gpt-6.1-sol",
            "opencode/kimi-k3",
            "opencode/deepseek-v4-flash",
            "opencode/claude-opus-4-5",
            "opencode/claude-opus-5",
            "opencode/glm-5.3",
            "opencode/gemini-3.8-flash",
            "opencode/qwen3.8-max",
        )

    /** A model reference the Models screen may save: a known Zen model or a custom `opencode/<id>`. */
    fun isValidModelRef(model: String): Boolean =
        model in opencodeModels ||
            modelRegex.matches(model)

    private val modelRegex = Regex("opencode(?:-go)?/[a-z0-9][a-z0-9.-]{0,63}")

    /**
     * The two providers the Models screen offers. `opencode` is the Zen provider (API key from
     * opencode.ai/zen); `opencode-go` is the Go subscription (no API key: the account signs in through
     * opencode). A model reference starts with its provider id.
     */
    val modelProviders: Set<String> = setOf("opencode", "opencode-go")

    /** The provider a saved model reference belongs to (a reference without a prefix is Zen). */
    fun providerOfModel(model: String?): String =
        if (model != null && model.startsWith("opencode-go/")) "opencode-go" else "opencode"

    /** The Models screen's saved values: an optional provider, API key and default model. */
    data class ModelConfig(
        val apiKey: String?,
        val model: String?,
        val provider: String? = null,
    )

    /**
     * Parse the Models screen's save request. All values are optional (empty removes them); a
     * non-empty model must be a [isValidModelRef] reference, a key must be plain text and a provider
     * must name a [modelProviders] entry (missing means `opencode`, the Zen provider).
     * Returns null when the input is not a map with those string values.
     */
    fun parseModelConfig(json: String): ModelConfig? {
        val parsed =
            try {
                Gson().fromJson(json, Map::class.java)
            } catch (_: Exception) {
                null
            } ?: return null
        var apiKey: String? = null
        var model: String? = null
        var provider: String? = null
        for ((key, value) in parsed) {
            when (key) {
                "apiKey" -> {
                    if (value !is String || value.length > MAX_API_KEY_CHARS || value.any { it.isISOControl() }) return null
                    apiKey = value.trim().ifEmpty { null }
                }
                "model" -> {
                    if (value !is String || value.length > MAX_MODEL_CHARS) return null
                    val trimmed = value.trim()
                    if (trimmed.isNotEmpty() && !isValidModelRef(trimmed)) return null
                    model = trimmed.ifEmpty { null }
                }
                "provider" -> {
                    if (value !is String || value.length > 64) return null
                    val trimmed = value.trim()
                    if (trimmed.isNotEmpty() && trimmed !in modelProviders) return null
                    provider = trimmed.ifEmpty { null }
                }
                else -> return null
            }
        }
        return ModelConfig(apiKey, model, provider)
    }

    internal const val MAX_API_KEY_CHARS = 256
    internal const val MAX_MODEL_CHARS = 128

    fun isPlatform(id: String): Boolean = platformPackages.containsKey(id)

    /** A persisted platform marker is only trusted if it names a known platform. */
    fun sanitizePlatformId(saved: String?): String = saved?.trim()?.takeIf { isPlatform(it) } ?: DEFAULT_PLATFORM

    /**
     * Parse the setup wizard's tool selections. Keys must be in [toolSelectionIds] and values booleans:
     * the result is written into a file `post-setup.sh` reads and acts on, so nothing else may reach it.
     * Returns null when the input is not exactly that.
     */
    fun parseToolSelections(json: String): Map<String, Boolean>? {
        val parsed =
            try {
                Gson().fromJson(json, Map::class.java)
            } catch (_: Exception) {
                null
            } ?: return null
        val result = LinkedHashMap<String, Boolean>()
        for ((key, value) in parsed) {
            if (key !is String || key !in toolSelectionIds || value !is Boolean) return null
            result[key] = value
        }
        return result
    }

    /** Only plain https links may be handed to the system (no file:, content:, intent:, custom schemes). */
    fun isSafeExternalUrl(url: String): Boolean =
        try {
            val uri = URI(url)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty()
        } catch (_: Exception) {
            false
        }
}
