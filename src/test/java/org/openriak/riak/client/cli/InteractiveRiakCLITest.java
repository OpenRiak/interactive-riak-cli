/*
 * -------------------------------------------------------------------
 *
 * Copyright (c) 2025-2026 Workday, Inc.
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

import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Test class for InteractiveRiakCLI
 * Note: This is a basic test for argument parsing and CLI structure.
 * Full integration tests would require a running Riak instance.
 */
public class InteractiveRiakCLITest {
    
    @Test
    public void testHelpArgumentDetection() {
        // Test that help arguments are correctly detected
        String[] helpArgs1 = {"--help"};
        String[] helpArgs2 = {"help"};
        
        assertTrue("--help should be detected as help", 
            InteractiveRiakCLI.containsHelp(helpArgs1));
        assertTrue("help should be detected as help", 
            InteractiveRiakCLI.containsHelp(helpArgs2));
    }
    
    @Test
    public void testEmptyArgsHelpDetection() {
        // Test that empty args array triggers help
        String[] emptyArgs = {};
        // The main method checks for args.length == 0 || containsHelp(args)
        // So empty args should trigger help, but containsHelp() itself returns false for empty arrays
        assertFalse("Empty args should not be detected as help by containsHelp()", 
            InteractiveRiakCLI.containsHelp(emptyArgs));
    }
    
    @Test
    public void testCLIInstantiation() {
        // Test that CLI can be instantiated
        InteractiveRiakCLI cli = new InteractiveRiakCLI();
        assertNotNull("CLI should be instantiable", cli);
    }

    @Test
    public void testMcpModeArgument() {
        InteractiveRiakCLI cli = new InteractiveRiakCLI();
        cli.parseArguments(new String[]{"--mcp"});

        assertTrue("--mcp should enable MCP mode", cli.isMcpMode());
    }

    @Test
    public void testMcpSpecificArguments() {
        InteractiveRiakCLI cli = new InteractiveRiakCLI();
        cli.parseArguments(new String[]{
            "--mcp",
            "--mcp-riak-bin", "/tmp/riak",
            "--mcp-stats-port", "18098",
            "--mcp-stats-insecure"
        });

        assertTrue("--mcp should enable MCP mode", cli.isMcpMode());
        assertEquals("/tmp/riak", cli.getMcpRiakBinPath());
        assertEquals(18098, cli.getMcpStatsPort());
        assertTrue(cli.isMcpStatsInsecureTls());
    }

    @Test
    public void testInvalidMcpStatsPortRejected() {
        InteractiveRiakCLI cli = new InteractiveRiakCLI();
        IllegalArgumentException error = assertThrows(
            IllegalArgumentException.class,
            () -> cli.parseArguments(new String[]{"--mcp-stats-port", "not-a-number"})
        );

        assertTrue(error.getMessage().contains("--mcp-stats-port"));
    }
    
    // Note: Additional tests would require a running Riak instance
    // and would test actual connection and command execution
    // These would be integration tests rather than unit tests
} 
