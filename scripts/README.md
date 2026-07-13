# Scripts

This directory contains utility scripts for the Interactive Riak CLI project.

## setup-mcp-config.sh

Creates starter MCP client configuration files from templates.

### Usage

```bash
./scripts/setup-mcp-config.sh --target cursor --output .cursor/mcp.json
./scripts/setup-mcp-config.sh --target claude --output "$HOME/Library/Application Support/Claude/claude_desktop_config.json" --dry-run
```

Supported targets: `claude`, `cursor`, `copilot`.
