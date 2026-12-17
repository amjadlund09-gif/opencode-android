package com.opencode.android

/**
 * Data model and the free/open-source catalog for the MCP server manager.
 *
 * The config schema is OpenCode v2's: `mcp.servers.<name>` with `type: local|remote`,
 * `command`, `environment`, `headers` and `disabled` (there is no `enabled` field).
 */

internal enum class McpTransport(val wire: String) {
    LOCAL("local"),
    REMOTE("remote"),
}

internal enum class InstallKind { NONE, NPM, PIP }

internal data class McpEnvField(
    val key: String,
    val label: String,
    val required: Boolean,
    val secret: Boolean = true,
    val hint: String = "",
)

internal data class McpInstallSpec(
    val kind: InstallKind,
    val packages: List<String> = emptyList(),
)

internal data class McpCatalogEntry(
    val id: String,
    val name: String,
    val description: String,
    val tags: List<String>,
    val free: Boolean,
    val needsAccount: Boolean,
    val transport: McpTransport,
    val packageName: String,
    val command: List<String> = emptyList(),
    val remoteUrl: String = "",
    val envFields: List<McpEnvField> = emptyList(),
    val install: McpInstallSpec = McpInstallSpec(InstallKind.NONE),
    val docsUrl: String = "",
    val notes: String = "",
    val chromium: Boolean = false,
    val defaultName: String,
) {
    fun spec(name: String): McpServerSpec = McpServerSpec(
        name = name,
        transport = transport,
        command = command,
        url = remoteUrl,
        environment = envFields.associate { it.key to "" },
        disabled = false,
        source = id,
        description = description,
    )
}

internal data class McpServerSpec(
    val name: String,
    val transport: McpTransport,
    val command: List<String> = emptyList(),
    val cwd: String = "/workspace",
    val url: String = "",
    val environment: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
    val disabled: Boolean = false,
    val codemode: Boolean = true,
    val source: String = "custom",
    val description: String = "",
) {
    fun commandLine(): String = when (transport) {
        McpTransport.LOCAL -> command.joinToString(" ")
        McpTransport.REMOTE -> url
    }

    fun isSecretValue(value: String): Boolean = value.startsWith("{env:")
}

internal enum class McpConn { UNKNOWN, CONNECTED, FAILED, NEEDS_AUTH, DISABLED }

internal data class McpToolInfo(
    val name: String,
    val description: String,
)

internal data class McpRuntime(
    val conn: McpConn = McpConn.UNKNOWN,
    val detail: String = "",
    val tools: List<McpToolInfo> = emptyList(),
    val checkedAt: Long = 0L,
    val source: String = "",
    val openCodeStatus: String = "",
    val openCodeRaw: String = "",
    val processAlive: Boolean = false,
    val probing: Boolean = false,
)

internal object McpCatalog {
    private val context7 = McpCatalogEntry(
        id = "context7",
        name = "Context7",
        description = "Up-to-date library documentation and code examples from the Context7 index.",
        tags = listOf("docs", "remote", "free"),
        free = true,
        needsAccount = false,
        transport = McpTransport.REMOTE,
        packageName = "@upstash/context7-mcp",
        remoteUrl = "https://mcp.context7.com/mcp",
        envFields = listOf(
            McpEnvField(
                key = "CONTEXT7_API_KEY",
                label = "API key (optional)",
                required = false,
                hint = "Only needed for higher rate limits. Leave empty for the free public endpoint.",
            ),
        ),
        install = McpInstallSpec(InstallKind.NONE),
        docsUrl = "https://github.com/upstash/context7",
        notes = "Free public endpoint. Sign-in may be requested by the server; the optional key raises limits.",
        defaultName = "context7",
    )

    private val filesystem = McpCatalogEntry(
        id = "filesystem",
        name = "Filesystem",
        description = "Read and write files inside the Ubuntu workspace (/workspace).",
        tags = listOf("local", "npm", "free"),
        free = true,
        needsAccount = false,
        transport = McpTransport.LOCAL,
        packageName = "@modelcontextprotocol/server-filesystem",
        command = listOf("npx", "-y", "@modelcontextprotocol/server-filesystem", "/workspace"),
        install = McpInstallSpec(InstallKind.NPM, listOf("@modelcontextprotocol/server-filesystem")),
        docsUrl = "https://github.com/modelcontextprotocol/servers/tree/main/src/filesystem",
        notes = "No API key. Only /workspace is exposed, not the whole phone.",
        defaultName = "filesystem",
    )

    private val github = McpCatalogEntry(
        id = "github",
        name = "GitHub",
        description = "Repositories, issues, pull requests and code search through the GitHub API.",
        tags = listOf("local", "npm", "token"),
        free = true,
        needsAccount = true,
        transport = McpTransport.LOCAL,
        packageName = "@modelcontextprotocol/server-github",
        command = listOf("npx", "-y", "@modelcontextprotocol/server-github"),
        envFields = listOf(
            McpEnvField(
                key = "GITHUB_PERSONAL_ACCESS_TOKEN",
                label = "GitHub personal access token",
                required = true,
                hint = "Create a fine-grained token with repo access at github.com/settings/tokens",
            ),
        ),
        install = McpInstallSpec(InstallKind.NPM, listOf("@modelcontextprotocol/server-github")),
        docsUrl = "https://github.com/modelcontextprotocol/servers/tree/main/src/github",
        notes = "Free to use, but needs a GitHub account and a personal access token.",
        defaultName = "github",
    )

    private val playwright = McpCatalogEntry(
        id = "playwright",
        name = "Playwright",
        description = "Drive a headless Chromium: open pages, click, fill forms, take screenshots.",
        tags = listOf("local", "npm", "browser"),
        free = true,
        needsAccount = false,
        transport = McpTransport.LOCAL,
        packageName = "@playwright/mcp",
        command = listOf(
            "npx", "-y", "@playwright/mcp@latest",
            "--headless", "--no-sandbox", "--isolated",
        ),
        install = McpInstallSpec(InstallKind.NPM, listOf("@playwright/mcp")),
        docsUrl = "https://github.com/microsoft/playwright-mcp",
        notes = "Chromium must be downloaded (~150 MB). Browsers can be unstable inside PRoot on some devices.",
        chromium = true,
        defaultName = "playwright",
    )

    private val sqlite = McpCatalogEntry(
        id = "sqlite",
        name = "SQLite",
        description = "Query and modify a SQLite database stored in the workspace.",
        tags = listOf("local", "python", "free"),
        free = true,
        needsAccount = false,
        transport = McpTransport.LOCAL,
        packageName = "mcp-server-sqlite",
        command = listOf("python3", "-m", "mcp_server_sqlite", "--db-path", "/workspace/mcp.sqlite"),
        install = McpInstallSpec(InstallKind.PIP, listOf("mcp-server-sqlite")),
        docsUrl = "https://github.com/modelcontextprotocol/servers/tree/main/src/sqlite",
        notes = "Python server. Requires python3 and pip inside Ubuntu; installed automatically.",
        defaultName = "sqlite",
    )

    private val fetch = McpCatalogEntry(
        id = "fetch",
        name = "Fetch",
        description = "Fetch a URL and convert HTML to Markdown for the agent.",
        tags = listOf("local", "python", "free"),
        free = true,
        needsAccount = false,
        transport = McpTransport.LOCAL,
        packageName = "mcp-server-fetch",
        command = listOf("python3", "-m", "mcp_server_fetch"),
        install = McpInstallSpec(InstallKind.PIP, listOf("mcp-server-fetch")),
        docsUrl = "https://github.com/modelcontextprotocol/servers/tree/main/src/fetch",
        notes = "Python server. Requires python3 and pip inside Ubuntu; installed automatically.",
        defaultName = "fetch",
    )

    private val everything = McpCatalogEntry(
        id = "everything",
        name = "Everything (test server)",
        description = "Reference MCP server with sample tools, prompts and resources. Best for verifying discovery.",
        tags = listOf("local", "npm", "test"),
        free = true,
        needsAccount = false,
        transport = McpTransport.LOCAL,
        packageName = "@modelcontextprotocol/server-everything",
        command = listOf("npx", "-y", "@modelcontextprotocol/server-everything"),
        install = McpInstallSpec(InstallKind.NPM, listOf("@modelcontextprotocol/server-everything")),
        docsUrl = "https://github.com/modelcontextprotocol/servers/tree/main/src/everything",
        notes = "Upstream demo server, no credentials. Useful to confirm that tools reach the agent.",
        defaultName = "everything",
    )

    val entries: List<McpCatalogEntry> = listOf(
        context7, filesystem, github, playwright, sqlite, fetch, everything,
    )

    fun entry(id: String): McpCatalogEntry? = entries.firstOrNull { it.id == id }
}
