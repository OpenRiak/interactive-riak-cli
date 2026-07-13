# Riak MCP Setup

This guide configures `interactive-riak-cli` as a local MCP stdio server using
the `--mcp` mode.

## Prerequisites

- A built CLI artifact available to `interactive-riak-cli.sh`.
- Riak connectivity values (host, port, TLS/auth settings).
- Client restart after config changes.

## Security Notes

- Tools do not mutate Riak key/value data (readonly!!), but some tools expose operational and
  security-sensitive information.
- HTTP stats are fetched from `http(s)://<host>:<stats-port>/stats`.
- Local admin tools run only when the configured host is local and a working
  `riak` executable is detected.
- Prefer TLS and client certificates.
- Avoid storing plaintext passwords in committed config files.

## Config Templates

Use one of the provided templates under `mcp-config/`:

- Claude Desktop: `mcp-config/claude/claude_desktop_config.riak.example.json`
- Cursor: `mcp-config/cursor/mcp.riak.example.json`
- VS Code / GitHub Copilot: `mcp-config/copilot/vscode.mcp.riak.example.json`

Replace placeholders:

- `__RIAK_CLI_SCRIPT__`: absolute path to `interactive-riak-cli.sh`
- `__RIAK_HOST__`: Riak host
- `__RIAK_PORT__`: Riak port
- Optional cert paths and username/password placeholders

## Client Config Destinations

- Claude Desktop (macOS):
  `~/Library/Application Support/Claude/claude_desktop_config.json`
- Cursor (global):
  `~/.cursor/mcp.json`
- Cursor (project):
  `.cursor/mcp.json`
- VS Code / Copilot (project):
  `.vscode/mcp.json`

## Optional Helper Script

Generate a starter config using:

```bash
./scripts/setup-mcp-config.sh --target cursor --output .cursor/mcp.json --dry-run
```

Supported `--target` values: `claude`, `cursor`, `copilot`.

## Verification Checklist

### Build/Test Command Bundle (run locally)

```bash
./gradlew clean test
./gradlew shadowJar
```

1. Confirm CLI starts in MCP mode:
   `./interactive-riak-cli.sh --host <host> --port <port> --mcp`
2. Optional MCP-only flags:
   - `--mcp-stats-port <port>` (default: `8098`)
   - `--mcp-stats-insecure` (skip TLS certificate/hostname verification for HTTPS stats)
   - `--mcp-riak-bin <path>` (explicit `riak` binary path)
3. Restart the client application.
4. Open MCP server/tool list in client UI.
5. Run tool calls:
   - `riak_ping`
   - `riak_http_stats`
   - `riak_get` with test bucket/key

## Cross-Client Smoke Matrix

### Claude Desktop

1. Install config in `claude_desktop_config.json`.
2. Restart Claude Desktop.
3. Ask Claude to call:
   - `riak_ping`
   - `riak_http_stats`
   - `riak_list_buckets`

### Cursor

1. Install config in `.cursor/mcp.json` (project) or `~/.cursor/mcp.json` (global).
2. Restart Cursor.
3. In chat, request:
   - `run riak_ping`
   - `run riak_http_stats`
   - `run riak_head for bucket/key`

### VS Code / GitHub Copilot

1. Install config in `.vscode/mcp.json`.
2. Use `MCP: List Servers` from command palette and confirm `riak` is running.
3. Ask Copilot Chat to call:
   - `riak_ping`
   - `riak_http_stats`
   - `riak_list_keys` for a known bucket

## Local-Only Admin Tools

These tools are registered only when all checks pass:

1. configured host resolves as local host
2. `riak` binary is found (`--mcp-riak-bin` or `PATH`)
3. `riak ping` succeeds at MCP startup

When available, the tool set includes:

- `riak_cli_ping`
- `riak_admin_cluster_status`
- `riak_admin_security_status`
- `riak_admin_security_print_users`
- `riak_admin_security_print_sources`
- `riak_admin_ring_status`
- `riak_admin_member_status`

## Troubleshooting

- If tool discovery fails, ensure no non-MCP output is written to stdout.
- If auth fails, verify cert/username/password flags.
- If command not found, confirm `__RIAK_CLI_SCRIPT__` is absolute and executable.
