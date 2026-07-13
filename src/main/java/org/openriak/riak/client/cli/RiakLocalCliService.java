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

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Executes allowlisted local Riak CLI commands when running on a Riak host.
 */
public final class RiakLocalCliService {

    private static final int COMMAND_TIMEOUT_SECONDS = 20;
    private static final int MAX_OUTPUT_CHARS_IN_MESSAGE = 200_000;

    private static final Map<String, List<String>> ALLOWED_TOOL_COMMANDS = Map.of(
        "riak_cli_ping", List.of("ping"),
        "riak_admin_cluster_status", List.of("admin", "cluster", "status"),
        "riak_admin_security_status", List.of("admin", "security", "status"),
        "riak_admin_security_print_users", List.of("admin", "security", "print-users"),
        "riak_admin_security_print_sources", List.of("admin", "security", "print-sources"),
        "riak_admin_ring_status", List.of("admin", "ring-status"),
        "riak_admin_member_status", List.of("admin", "member-status")
    );

    private final String configuredHost;
    private final String configuredRiakBinPath;
    private final boolean available;
    private final String unavailableReason;
    private final Path riakExecutablePath;

    public RiakLocalCliService(String configuredHost, String configuredRiakBinPath) {
        this.configuredHost = configuredHost;
        this.configuredRiakBinPath = configuredRiakBinPath;

        Availability availability = determineAvailability();
        this.available = availability.available;
        this.unavailableReason = availability.unavailableReason;
        this.riakExecutablePath = availability.riakExecutablePath;
    }

    public boolean isAvailable() {
        return available;
    }

    public String getUnavailableReason() {
        return unavailableReason;
    }

    public String getExecutablePath() {
        return riakExecutablePath == null ? "" : riakExecutablePath.toString();
    }

    public Set<String> getAvailableToolNames() {
        if (!available) {
            return Set.of();
        }
        return ALLOWED_TOOL_COMMANDS.keySet();
    }

    public RiakOperationResult runAllowedTool(String toolName) throws Exception {
        if (!available) {
            return RiakOperationResult.error(
                "Local Riak CLI is not available: " + unavailableReason,
                "LOCAL_RIAK_CLI_UNAVAILABLE"
            );
        }

        List<String> commandTokens = ALLOWED_TOOL_COMMANDS.get(toolName);
        if (commandTokens == null) {
            return RiakOperationResult.error("Unsupported local CLI tool: " + toolName, "INVALID_ARGUMENT");
        }

        return runCommand(toolName, commandTokens);
    }

    static boolean isLocalHostName(String host) {
        if (host == null) {
            return false;
        }
        String normalizedHost = normalizeHost(host);
        if (normalizedHost.isEmpty()) {
            return false;
        }

        if (normalizedHost.equals("localhost")
            || normalizedHost.equals("127.0.0.1")
            || normalizedHost.equals("::1")) {
            return true;
        }

        try {
            InetAddress localHost = InetAddress.getLocalHost();
            String localHostName = normalizeHost(localHost.getHostName());
            String localCanonical = normalizeHost(localHost.getCanonicalHostName());

            if (normalizedHost.equals(localHostName)
                || normalizedHost.equals(shortHost(localHostName))
                || normalizedHost.equals(localCanonical)
                || normalizedHost.equals(shortHost(localCanonical))) {
                return true;
            }

            InetAddress[] candidateAddresses = InetAddress.getAllByName(host);
            for (InetAddress candidate : candidateAddresses) {
                if (candidate.isAnyLocalAddress() || candidate.isLoopbackAddress()) {
                    return true;
                }
                if (isLocalInterfaceAddress(candidate)) {
                    return true;
                }
            }
        } catch (Exception e) {
            return false;
        }

        return false;
    }

    static List<String> allowedToolNamesForTest() {
        List<String> names = new ArrayList<>(ALLOWED_TOOL_COMMANDS.keySet());
        Collections.sort(names);
        return names;
    }

    static List<String> commandTokensForToolForTest(String toolName) {
        List<String> tokens = ALLOWED_TOOL_COMMANDS.get(toolName);
        if (tokens == null) {
            return List.of();
        }
        return tokens;
    }

    private Availability determineAvailability() {
        if (!hasExplicitRiakBinPath(configuredRiakBinPath) && !isLocalHostName(configuredHost)) {
            return Availability.unavailable(
                "Configured host is not local: " + String.valueOf(configuredHost)
            );
        }

        Path executablePath = resolveRiakExecutable();
        if (executablePath == null) {
            return Availability.unavailable(
                "Riak executable not found. Set --mcp-riak-bin or ensure 'riak' is in PATH."
            );
        }

        try {
            CommandExecution pingResult = executeTokens(
                executablePath,
                List.of("ping"),
                Duration.ofSeconds(8)
            );
            if (pingResult.exitCode != 0) {
                return Availability.unavailable(
                    "Startup validation failed for '" + executablePath + " ping' (exit "
                        + pingResult.exitCode + ")."
                );
            }
        } catch (Exception e) {
            return Availability.unavailable(
                "Startup validation failed for local riak CLI: " + e.getMessage()
            );
        }

        return Availability.available(executablePath);
    }

    static boolean hasExplicitRiakBinPath(String path) {
        return path != null && !path.trim().isEmpty();
    }

    private RiakOperationResult runCommand(String toolName, List<String> commandTokens) throws Exception {
        CommandExecution result = executeTokens(
            riakExecutablePath,
            commandTokens,
            Duration.ofSeconds(COMMAND_TIMEOUT_SECONDS)
        );
        String joinedArgs = String.join(" ", commandTokens);
        String message = toMessageBody(
            "Command: " + riakExecutablePath + " " + joinedArgs + "\n"
                + "Exit code: " + result.exitCode + "\n"
                + result.output
        );

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tool", toolName);
        data.put("command", riakExecutablePath + " " + joinedArgs);
        data.put("exitCode", result.exitCode);
        data.put("output", result.output);

        if (result.exitCode == 0) {
            return RiakOperationResult.success(message, data);
        }

        return RiakOperationResult.error(message, "RIAK_LOCAL_COMMAND_FAILED");
    }

    private CommandExecution executeTokens(
        Path executablePath,
        List<String> commandTokens,
        Duration timeout
    ) throws Exception {
        List<String> processCommand = new ArrayList<>();
        processCommand.add(executablePath.toString());
        processCommand.addAll(commandTokens);

        ProcessBuilder processBuilder = new ProcessBuilder(processCommand);
        processBuilder.redirectErrorStream(true);
        Process process = processBuilder.start();
        boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);

        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Command timed out after " + timeout.toSeconds() + "s");
        }

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new CommandExecution(process.exitValue(), output);
    }

    private Path resolveRiakExecutable() {
        if (hasExplicitRiakBinPath(configuredRiakBinPath)) {
            Path explicitPath = Path.of(configuredRiakBinPath.trim());
            if (Files.isExecutable(explicitPath)) {
                return explicitPath;
            }
            return null;
        }

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isEmpty()) {
            return null;
        }

        for (String dir : pathEnv.split(":")) {
            Path candidate = Path.of(dir, "riak");
            if (Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isLocalInterfaceAddress(InetAddress candidate) {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress localAddress = addresses.nextElement();
                    if (candidate.equals(localAddress)) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

    private static String normalizeHost(String host) {
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static String shortHost(String host) {
        int dotIndex = host.indexOf('.');
        if (dotIndex < 0) {
            return host;
        }
        return host.substring(0, dotIndex);
    }

    private static String toMessageBody(String message) {
        if (message.length() <= MAX_OUTPUT_CHARS_IN_MESSAGE) {
            return message;
        }
        return message.substring(0, MAX_OUTPUT_CHARS_IN_MESSAGE)
            + "\n... truncated ... ("
            + (message.length() - MAX_OUTPUT_CHARS_IN_MESSAGE)
            + " more characters)";
    }

    private static final class CommandExecution {
        private final int exitCode;
        private final String output;

        private CommandExecution(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }

    private static final class Availability {
        private final boolean available;
        private final String unavailableReason;
        private final Path riakExecutablePath;

        private Availability(boolean available, String unavailableReason, Path riakExecutablePath) {
            this.available = available;
            this.unavailableReason = unavailableReason;
            this.riakExecutablePath = riakExecutablePath;
        }

        private static Availability available(Path executablePath) {
            return new Availability(true, "", executablePath);
        }

        private static Availability unavailable(String reason) {
            return new Availability(false, reason, null);
        }
    }
}
