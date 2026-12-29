package com.openclaw.android

import com.google.gson.Gson
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The Models screen's native side: `getModelConfig` reads the saved OpenCode Zen key and default
 * model from `~/.openclaw/openclaw.json`, `saveModelConfig` writes them (keeping the rest of the
 * config), and both refuse what [BridgeGuard.parseModelConfig] does not accept.
 */
internal class JsBridgeModelConfigTest {
    private lateinit var home: File
    private lateinit var appFiles: File
    private lateinit var bridge: JsBridge

    @BeforeEach
    fun setUp() {
        val root = File("build/tmp/model-config-test").apply { deleteRecursively(); mkdirs() }
        home = File(root, "home").apply { mkdirs() }
        appFiles = File(root, "app-files").apply { mkdirs() }
        val bootstrap = mockk<BootstrapManager>(relaxed = true)
        every { bootstrap.homeDir } returns home
        every { bootstrap.prefixDir } returns File(root, "usr")
        val activity = mockk<MainActivity>(relaxed = true)
        every { activity.filesDir } returns appFiles
        val sessions = mockk<TerminalSessionManager>(relaxed = true)
        bridge = JsBridge(activity, sessions, bootstrap, EventBridge(mockk(relaxed = true)))
    }

    private fun configFile(): File = File(home, ".openclaw/openclaw.json")

    @Suppress("UNCHECKED_CAST")
    private fun json(text: String): Map<String, Any?> = Gson().fromJson(text, Map::class.java) as Map<String, Any?>

    private fun nested(map: Map<*, *>, vararg path: String): Any? {
        var current: Any? = map
        for (key in path) current = (current as Map<*, *>?)?.get(key) ?: return null
        return current
    }

    // ── getModelConfig ──────────────────────────────────────────────────────

    @Test
    fun `getModelConfig reads the saved key and model`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText(
            """{"env":{"vars":{"OPENCODE_API_KEY":"sk-abc"}},"agents":{"defaults":{"model":{"primary":"opencode/kimi-k3"}}}}""",
        )
        val result = json(bridge.getModelConfig())
        assertEquals("sk-abc", result["apiKey"])
        assertEquals("opencode/kimi-k3", result["model"])
        assertEquals(true, result["hasKey"])
    }

    @Test
    fun `getModelConfig with no config file reads as empty`() {
        val result = json(bridge.getModelConfig())
        assertNull(result["apiKey"])
        assertNull(result["model"])
        assertEquals(false, result["hasKey"])
    }

    @Test
    fun `getModelConfig with an unreadable file reads as empty`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText("not json")
        val result = json(bridge.getModelConfig())
        assertNull(result["apiKey"])
        assertEquals(false, result["hasKey"])
    }

    // ── saveModelConfig ─────────────────────────────────────────────────────

    @Test
    fun `saveModelConfig creates the config file with key and model`() {
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        assertEquals("sk-abc", nested(saved, "env", "vars", "OPENCODE_API_KEY"))
        assertEquals("opencode/kimi-k3", nested(saved, "agents", "defaults", "model", "primary"))
    }

    @Test
    fun `saveModelConfig keeps the rest of the config`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText("""{"plugins":{"entries":{"anthropic":{"config":{"x":1}}}}}""")
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        assertEquals(1.0, nested(saved, "plugins", "entries", "anthropic", "config", "x"))
        assertEquals("sk-abc", nested(saved, "env", "vars", "OPENCODE_API_KEY"))
    }

    @Test
    fun `saveModelConfig replaces an existing key and model`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText(
            """{"env":{"vars":{"OPENCODE_API_KEY":"old","OTHER":"keep"}},"agents":{"defaults":{"model":{"primary":"opencode/old"}}}}""",
        )
        val result = json(bridge.saveModelConfig("""{"apiKey":"new","model":"opencode/gpt-5.6-sol"}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        assertEquals("new", nested(saved, "env", "vars", "OPENCODE_API_KEY"))
        assertEquals("keep", nested(saved, "env", "vars", "OTHER"))
        assertEquals("opencode/gpt-5.6-sol", nested(saved, "agents", "defaults", "model", "primary"))
    }

    @Test
    fun `empty values remove the entries`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText(
            """{"env":{"vars":{"OPENCODE_API_KEY":"sk-abc"}},"agents":{"defaults":{"model":{"primary":"opencode/kimi-k3"}}}}""",
        )
        val result = json(bridge.saveModelConfig("""{"apiKey":"","model":""}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        assertNull(nested(saved, "env", "vars", "OPENCODE_API_KEY"))
        assertNull(nested(saved, "agents", "defaults", "model", "primary"))
    }

    @Test
    fun `saveModelConfig refuses an invalid model and an invalid config`() {
        val badModel = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"openai/gpt-5"}"""))
        assertEquals(false, badModel["ok"])
        val badConfig = json(bridge.saveModelConfig("not json"))
        assertEquals(false, badConfig["ok"])
        assertTrue(!configFile().exists(), "a refused save must not write the file")
    }

    @Test
    fun `saveModelConfig refuses to overwrite an unparseable config`() {
        configFile().parentFile?.mkdirs()
        configFile().writeText("not json")
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(false, result["ok"])
        assertEquals("not json", configFile().readText(), "the file must stay as it was")
    }

    @Test
    fun `a saved config reads back through getModelConfig`() {
        json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/glm-5.3"}"""))
        val result = json(bridge.getModelConfig())
        assertEquals("sk-abc", result["apiKey"])
        assertEquals("opencode/glm-5.3", result["model"])
        assertEquals(true, result["hasKey"])
    }

    // ── OpenCode TUI config (~/.config/opencode/opencode.json) ────────────────

    private fun ocConfigFile(): File = File(home, ".config/opencode/opencode.json")

    @Test
    fun `saveModelConfig writes the OpenCode TUI config with key, model and updates off`() {
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(ocConfigFile().readText())
        assertEquals("sk-abc", nested(saved, "provider", "opencode", "options", "apiKey"))
        assertEquals("opencode/kimi-k3", saved["model"])
        assertEquals(false, saved["autoupdate"])
        assertEquals("disable", saved["update"])
    }

    @Test
    fun `saveModelConfig keeps the rest of the OpenCode config`() {
        ocConfigFile().parentFile?.mkdirs()
        ocConfigFile().writeText("""{"theme":"dark","provider":{"anthropic":{"options":{"baseURL":"https://x"}}}}""")
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(ocConfigFile().readText())
        assertEquals("dark", saved["theme"])
        assertEquals("https://x", nested(saved, "provider", "anthropic", "options", "baseURL"))
        assertEquals("sk-abc", nested(saved, "provider", "opencode", "options", "apiKey"))
    }

    @Test
    fun `saveModelConfig refuses an unparseable OpenCode config`() {
        ocConfigFile().parentFile?.mkdirs()
        ocConfigFile().writeText("not json")
        val result = json(bridge.saveModelConfig("""{"apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(false, result["ok"])
        assertEquals("not json", ocConfigFile().readText(), "the file must stay as it was")
    }

    @Test
    fun `empty values remove the OpenCode config entries`() {
        ocConfigFile().parentFile?.mkdirs()
        ocConfigFile().writeText(
            """{"model":"opencode/kimi-k3","provider":{"opencode":{"options":{"apiKey":"sk-abc"}}}}""",
        )
        val result = json(bridge.saveModelConfig("""{"apiKey":"","model":""}"""))
        assertEquals(true, result["ok"])
        val saved = json(ocConfigFile().readText())
        assertNull(saved["model"])
        assertNull(nested(saved, "provider", "opencode", "options", "apiKey"))
    }

    @Test
    fun `getModelConfig falls back to the OpenCode config when OpenClaw has none`() {
        ocConfigFile().parentFile?.mkdirs()
        ocConfigFile().writeText(
            """{"model":"opencode/glm-5.3","provider":{"opencode":{"options":{"apiKey":"sk-oc"}}}}""",
        )
        val result = json(bridge.getModelConfig())
        assertEquals("sk-oc", result["apiKey"])
        assertEquals("opencode/glm-5.3", result["model"])
        assertEquals(true, result["hasKey"])
        assertEquals("opencode", result["provider"])
    }

    // ── Provider (opencode = Zen, opencode-go = the Go subscription) ──────────

    @Test
    fun `saveModelConfig with the Go provider writes the model and the shared key`() {
        val result = json(bridge.saveModelConfig("""{"provider":"opencode-go","apiKey":"sk-abc","model":"opencode-go/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        // the Go endpoints reject a Zen key: the Go key lives in its own var
        assertEquals("sk-abc", nested(saved, "env", "vars", "OPENCODE_GO_API_KEY"))
        assertEquals("opencode-go/kimi-k3", nested(saved, "agents", "defaults", "model", "primary"))
        val oc = json(ocConfigFile().readText())
        assertEquals("opencode-go/kimi-k3", oc["model"])
        assertEquals("sk-abc", nested(oc, "provider", "opencode-go", "options", "apiKey"))
    }

    @Test
    fun `saveModelConfig with the Go provider and no key removes the key entries`() {
        json(bridge.saveModelConfig("""{"provider":"opencode-go","apiKey":"sk-abc","model":"opencode-go/kimi-k3"}"""))
        val result = json(bridge.saveModelConfig("""{"provider":"opencode-go","apiKey":"","model":"opencode-go/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val saved = json(configFile().readText())
        assertNull(nested(saved, "env", "vars", "OPENCODE_GO_API_KEY"))
        val oc = json(ocConfigFile().readText())
        assertNull(nested(oc, "provider", "opencode-go", "options", "apiKey"))
    }

    @Test
    fun `saveModelConfig with the Zen provider writes the key under the opencode provider`() {
        val result = json(bridge.saveModelConfig("""{"provider":"opencode","apiKey":"sk-abc","model":"opencode/kimi-k3"}"""))
        assertEquals(true, result["ok"])
        val oc = json(ocConfigFile().readText())
        assertEquals("sk-abc", nested(oc, "provider", "opencode", "options", "apiKey"))
    }

    @Test
    fun `saveModelConfig refuses an unknown provider`() {
        val result = json(bridge.saveModelConfig("""{"provider":"openai","model":"opencode/kimi-k3"}"""))
        assertEquals(false, result["ok"])
        assertTrue(!configFile().exists(), "a refused save must not write the file")
    }

    @Test
    fun `getModelConfig derives the provider from the model`() {
        json(bridge.saveModelConfig("""{"model":"opencode-go/kimi-k3"}"""))
        assertEquals("opencode-go", json(bridge.getModelConfig())["provider"])
        json(bridge.saveModelConfig("""{"model":"opencode/kimi-k3"}"""))
        assertEquals("opencode", json(bridge.getModelConfig())["provider"])
    }
}