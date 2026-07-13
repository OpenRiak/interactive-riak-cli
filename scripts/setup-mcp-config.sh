#!/bin/bash

# -------------------------------------------------------------------
#
# Copyright (c) 2026 Workday, Inc.
#
# This file is provided to you under the Apache License,
# Version 2.0 (the "License"); you may not use this file
# except in compliance with the License.  You may obtain
# a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
#
# -------------------------------------------------------------------

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

TARGET=""
OUTPUT=""
DRY_RUN=false

print_usage() {
    cat <<EOF
Usage: $0 --target <claude|cursor|copilot> --output <path> [--dry-run]

Copies a template MCP configuration file for the selected client.
You must replace placeholder values in the output file.
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --target)
            TARGET="${2:-}"
            shift 2
            ;;
        --output)
            OUTPUT="${2:-}"
            shift 2
            ;;
        --dry-run)
            DRY_RUN=true
            shift
            ;;
        --help)
            print_usage
            exit 0
            ;;
        *)
            echo "Unknown argument: $1" >&2
            print_usage
            exit 1
            ;;
    esac
done

if [[ -z "$TARGET" || -z "$OUTPUT" ]]; then
    echo "Missing required arguments." >&2
    print_usage
    exit 1
fi

case "$TARGET" in
    claude)
        TEMPLATE="$PROJECT_ROOT/mcp-config/claude/claude_desktop_config.riak.example.json"
        ;;
    cursor)
        TEMPLATE="$PROJECT_ROOT/mcp-config/cursor/mcp.riak.example.json"
        ;;
    copilot)
        TEMPLATE="$PROJECT_ROOT/mcp-config/copilot/vscode.mcp.riak.example.json"
        ;;
    *)
        echo "Invalid target: $TARGET" >&2
        print_usage
        exit 1
        ;;
esac

if [[ ! -f "$TEMPLATE" ]]; then
    echo "Template not found: $TEMPLATE" >&2
    exit 1
fi

echo "Template: $TEMPLATE"
echo "Output:   $OUTPUT"

if [[ "$DRY_RUN" == true ]]; then
    echo "Dry run enabled, no file written."
    exit 0
fi

mkdir -p "$(dirname "$OUTPUT")"
cp "$TEMPLATE" "$OUTPUT"

echo "Wrote MCP config template to: $OUTPUT"
echo "Next step: replace __RIAK_* placeholders."
