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

# Riak Client CLI wrapper script
# This script runs the CLI using the OpenRiak Java client library

set -e

# Get the directory where this script is located
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$SCRIPT_DIR"
DEV_FAT_JAR="$PROJECT_ROOT/build/libs/riak-cli-fat.jar"
#OPENRIAK_CLIENT_DIR="$(cd "$PROJECT_ROOT/../riak-java-client" && pwd)"
#RIAK_CLIENT_JAR="$OPENRIAK_CLIENT_DIR/build/libs/riak-client-2.1.1.jar"

# Default values
DEFAULT_HOST="localhost"
DEFAULT_PORT="8087"
DEFAULT_USERNAME=""
DEFAULT_PASSWORD=""
DEFAULT_CLIENT_CERT=""
DEFAULT_CA_CERT=""
DEFAULT_MCP_RIAK_BIN=""
DEFAULT_MCP_STATS_PORT="8098"
DEFAULT_MCP_STATS_INSECURE=false
USE_TLS=false
USE_MCP=false

# Function to print usage
print_usage() {
    cat << EOF
Riak Client CLI Wrapper Script

Usage: $0 [options]

Options:
  -h, --host HOST              Riak host (default: $DEFAULT_HOST)
  -p, --port PORT              Riak port (default: $DEFAULT_PORT)
  -u, --username USERNAME      Username for authentication
  -w, --password PASSWORD      Password for authentication
  --client-cert PATH           Path to client certificate file (PEM)
  --ca-cert PATH               Path to CA certificate file (PEM)
  -s, --tls                    Use TLS connection
  --mcp                        Run as MCP stdio server (no interactive prompt)
  --mcp-riak-bin PATH          MCP mode only: explicit path to riak executable
  --mcp-stats-port PORT        MCP mode only: stats endpoint port (default: $DEFAULT_MCP_STATS_PORT)
  -k, --mcp-stats-insecure     MCP mode only: skip TLS verify for stats endpoint (like curl -k)
  --help                       Show this help message

Examples:
  # Connect to local Riak
  $0

  # Connect to remote cluster with auth
  $0 --host riak.example.com --port 8087 \\
     --username admin --password secret

  # Connect with TLS
  $0 --host riak.example.com --tls

  # Connect with client certificate authentication
  $0 --host riak.example.com --client-cert /path/to/client-cert.pem \\
     --ca-cert /path/to/ca-cert.pem --tls

EOF
}

# Function to check if project is built
check_build() {
    if ! get_fat_jar >/dev/null 2>&1; then
        echo "Error: Fat JAR not found." >&2
        echo "Checked locations:" >&2
        echo "  - $DEV_FAT_JAR" >&2
        echo "" >&2
        echo "Please build/install the CLI first:" >&2
        echo "  ./gradlew shadowJar" >&2
        echo "  or" >&2
        echo "  ./gradlew build" >&2
        exit 1
    fi
}

# Function to get fat JAR path
get_fat_jar() {
    if [[ -f "$DEV_FAT_JAR" ]]; then
        echo "$DEV_FAT_JAR"
        return 0
    fi

    return 1
}

# Parse command line arguments
parse_args() {
    while [[ $# -gt 0 ]]; do
        case $1 in
            -h|--host)
                HOST="$2"
                shift 2
                ;;
            -p|--port)
                PORT="$2"
                shift 2
                ;;
            -u|--username)
                USERNAME="$2"
                shift 2
                ;;
            -w|--password)
                PASSWORD="$2"
                shift 2
                ;;
            --client-cert)
                CLIENT_CERT="$2"
                shift 2
                ;;
            --ca-cert)
                CA_CERT="$2"
                shift 2
                ;;
            -s|--tls)
                USE_TLS=true
                shift
                ;;
            --mcp)
                USE_MCP=true
                shift
                ;;
            --mcp-riak-bin)
                MCP_RIAK_BIN="$2"
                shift 2
                ;;
            --mcp-stats-port)
                MCP_STATS_PORT="$2"
                shift 2
                ;;
            -k|--mcp-stats-insecure)
                MCP_STATS_INSECURE=true
                shift
                ;;
            --help)
                print_usage
                exit 0
                ;;
            *)
                echo "Unknown option: $1"
                print_usage
                exit 1
                ;;
        esac
    done
}

# Main execution
main() {
    # Set default values
    HOST="$DEFAULT_HOST"
    PORT="$DEFAULT_PORT"
    USERNAME="$DEFAULT_USERNAME"
    PASSWORD="$DEFAULT_PASSWORD"
    CLIENT_CERT="$DEFAULT_CLIENT_CERT"
    CA_CERT="$DEFAULT_CA_CERT"
    MCP_RIAK_BIN="$DEFAULT_MCP_RIAK_BIN"
    MCP_STATS_PORT="$DEFAULT_MCP_STATS_PORT"
    MCP_STATS_INSECURE="$DEFAULT_MCP_STATS_INSECURE"
    USE_MCP=false
    
    # Parse arguments
    parse_args "$@"
    
    # Check if project is built
    check_build
    
    # Get fat JAR path
    FAT_JAR="$(get_fat_jar)"
    
    # Build command arguments
    CMD_ARGS=()
    
    if [[ "$HOST" != "$DEFAULT_HOST" ]]; then
        CMD_ARGS+=("--host" "$HOST")
    fi
    
    if [[ "$PORT" != "$DEFAULT_PORT" ]]; then
        CMD_ARGS+=("--port" "$PORT")
    fi
    
    if [[ -n "$USERNAME" ]]; then
        CMD_ARGS+=("--username" "$USERNAME")
    fi
    
    if [[ -n "$PASSWORD" ]]; then
        CMD_ARGS+=("--password" "$PASSWORD")
    fi
    
    if [[ -n "$CLIENT_CERT" ]]; then
        CMD_ARGS+=("--client-cert" "$CLIENT_CERT")
    fi
    
    if [[ -n "$CA_CERT" ]]; then
        CMD_ARGS+=("--ca-cert" "$CA_CERT")
    fi
    
    if [[ "$USE_TLS" == true ]]; then
        CMD_ARGS+=("--tls")
    fi

    if [[ "$USE_MCP" == true ]]; then
        CMD_ARGS+=("--mcp")
        if [[ -n "$MCP_RIAK_BIN" ]]; then
            CMD_ARGS+=("--mcp-riak-bin" "$MCP_RIAK_BIN")
        fi
        if [[ "$MCP_STATS_PORT" != "$DEFAULT_MCP_STATS_PORT" ]]; then
            CMD_ARGS+=("--mcp-stats-port" "$MCP_STATS_PORT")
        fi
        if [[ "$MCP_STATS_INSECURE" == true ]]; then
            CMD_ARGS+=("--mcp-stats-insecure")
        fi
    fi

    # Execute the CLI. In MCP mode, keep stdout clean for JSON-RPC.
    if [[ "$USE_MCP" == true ]]; then
        echo "Running Interactive Riak Client CLI in MCP mode..." >&2
    else
        echo "Running Interactive Riak Client CLI..."
    fi
    
    java -jar "$FAT_JAR" "${CMD_ARGS[@]}"
}

# Run main function with all arguments
main "$@" 
