/*
 * -------------------------------------------------------------------
 *
 * Copyright (c) 2026 Workday, Inc.
 *
 * This file is provided to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License.  You may obtain
 * a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * -------------------------------------------------------------------
 */

package org.openriak.riak.client.cli;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;
import java.util.Map;

/**
 * Read-only MCP server exposing Riak query tools over stdio transport.
 */
public class RiakMcpServer {

    private static final McpSchema.JsonSchema EMPTY_INPUT_SCHEMA = new McpSchema.JsonSchema(
        "object",
        Map.of(),
        List.of(),
        false,
        null,
        null
    );

    private static final McpSchema.JsonSchema BUCKET_AND_KEY_INPUT_SCHEMA = new McpSchema.JsonSchema(
        "object",
        Map.of(
            "bucket", Map.of("type", "string", "description", "Riak bucket name"),
            "key", Map.of("type", "string", "description", "Riak object key")
        ),
        List.of("bucket", "key"),
        false,
        null,
        null
    );

    private static final McpSchema.JsonSchema BUCKET_INPUT_SCHEMA = new McpSchema.JsonSchema(
        "object",
        Map.of(
            "bucket", Map.of("type", "string", "description", "Riak bucket name")
        ),
        List.of("bucket"),
        false,
        null,
        null
    );

    private final RiakOperationsService operationsService;
    private final RiakHttpStatsService httpStatsService;
    private final RiakLocalCliService localCliService;
    private McpSyncServer server;

    public RiakMcpServer(
        RiakOperationsService operationsService,
        RiakHttpStatsService httpStatsService,
        RiakLocalCliService localCliService
    ) {
        this.operationsService = operationsService;
        this.httpStatsService = httpStatsService;
        this.localCliService = localCliService;
    }

    public void serve() {
        StdioServerTransportProvider transportProvider =
            new StdioServerTransportProvider(McpJsonDefaults.getMapper());

        McpServer.SyncSpecification<McpServer.SingleSessionSyncSpecification> builder =
            McpServer.sync(transportProvider)
            .serverInfo("riak-mcp", "1.0.0")
            .capabilities(McpSchema.ServerCapabilities.builder().tools(true).logging().build())
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_ping")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Check Riak connectivity")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> operationsService.ping()))
            )
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_get")
                    .inputSchema(BUCKET_AND_KEY_INPUT_SCHEMA)
                    .description("Fetch Riak value by bucket and key")
                    .build(),
                (exchange, request) -> {
                    String bucket = requireStringArg(request.arguments(), "bucket");
                    String key = requireStringArg(request.arguments(), "key");
                    return toCallToolResult(handle(() -> operationsService.get(bucket, key)));
                }
            )
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_head")
                    .inputSchema(BUCKET_AND_KEY_INPUT_SCHEMA)
                    .description("Fetch Riak object metadata by bucket and key")
                    .build(),
                (exchange, request) -> {
                    String bucket = requireStringArg(request.arguments(), "bucket");
                    String key = requireStringArg(request.arguments(), "key");
                    return toCallToolResult(handle(() -> operationsService.head(bucket, key)));
                }
            )
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_list_buckets")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("List Riak buckets in the default bucket type")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> operationsService.listBuckets()))
            )
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_list_keys")
                    .inputSchema(BUCKET_INPUT_SCHEMA)
                    .description("List keys for a Riak bucket")
                    .build(),
                (exchange, request) -> {
                    String bucket = requireStringArg(request.arguments(), "bucket");
                    return toCallToolResult(handle(() -> operationsService.listKeys(bucket)));
                }
            )
            .toolCall(
                McpSchema.Tool.builder()
                    .name("riak_http_stats")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Fetch Riak /stats from HTTP(S) endpoint")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> httpStatsService.fetchStats()))
            )
            ;

        if (localCliService != null && localCliService.isAvailable()) {
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_cli_ping")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak ping'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_cli_ping")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_cluster_status")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin cluster status'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_cluster_status")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_security_status")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin security status'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_security_status")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_security_print_users")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin security print-users'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_security_print_users")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_security_print_sources")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin security print-sources'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_security_print_sources")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_ring_status")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin ring-status'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_ring_status")))
            );
            builder = builder.toolCall(
                McpSchema.Tool.builder()
                    .name("riak_admin_member_status")
                    .inputSchema(EMPTY_INPUT_SCHEMA)
                    .description("Run local 'riak admin member-status'")
                    .build(),
                (exchange, request) -> toCallToolResult(handle(() -> localCliService.runAllowedTool("riak_admin_member_status")))
            );
        }

        server = builder.build();
    }

    public void close() {
        if (server != null) {
            server.closeGracefully();
        }
    }

    private RiakOperationResult handle(OperationSupplier operationSupplier) {
        try {
            return operationSupplier.get();
        } catch (IllegalArgumentException e) {
            return RiakOperationResult.error(e.getMessage(), "INVALID_ARGUMENT");
        } catch (Exception e) {
            return RiakOperationResult.error(e.getMessage(), "RIAK_OPERATION_FAILED");
        }
    }

    private McpSchema.CallToolResult toCallToolResult(RiakOperationResult result) {
        return McpSchema.CallToolResult.builder()
            .addTextContent(result.getMessage())
            .structuredContent(result.toMap())
            .isError(!result.isSuccess())
            .build();
    }

    private String requireStringArg(Map<String, Object> args, String key) {
        if (args == null || !args.containsKey(key)) {
            throw new IllegalArgumentException("Missing required argument: " + key);
        }
        Object value = args.get(key);
        if (!(value instanceof String)) {
            throw new IllegalArgumentException("Argument must be a string: " + key);
        }
        String text = ((String) value).trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Argument must not be empty: " + key);
        }
        if (text.length() > 1024) {
            throw new IllegalArgumentException("Argument too long: " + key);
        }
        return text;
    }

    @FunctionalInterface
    private interface OperationSupplier {
        RiakOperationResult get() throws Exception;
    }
}
