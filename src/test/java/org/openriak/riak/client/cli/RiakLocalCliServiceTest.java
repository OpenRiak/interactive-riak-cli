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

import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RiakLocalCliServiceTest {

    @Test
    public void testLoopbackHostDetection() {
        assertTrue(RiakLocalCliService.isLocalHostName("localhost"));
        assertTrue(RiakLocalCliService.isLocalHostName("127.0.0.1"));
        assertTrue(RiakLocalCliService.isLocalHostName("::1"));
        assertFalse(RiakLocalCliService.isLocalHostName("riak.example.com"));
    }

    @Test
    public void testAllowedCommandMapping() {
        assertEquals(
            List.of("admin", "cluster", "status"),
            RiakLocalCliService.commandTokensForToolForTest("riak_admin_cluster_status")
        );
        assertEquals(
            List.of("admin", "member-status"),
            RiakLocalCliService.commandTokensForToolForTest("riak_admin_member_status")
        );
        assertTrue(
            RiakLocalCliService.allowedToolNamesForTest().contains("riak_cli_ping")
        );
    }

    @Test
    public void testExplicitRiakBinPathDetection() {
        assertTrue(RiakLocalCliService.hasExplicitRiakBinPath("/tmp/riak"));
        assertTrue(RiakLocalCliService.hasExplicitRiakBinPath(" /tmp/riak "));
        assertFalse(RiakLocalCliService.hasExplicitRiakBinPath(null));
        assertFalse(RiakLocalCliService.hasExplicitRiakBinPath(""));
        assertFalse(RiakLocalCliService.hasExplicitRiakBinPath("   "));
    }
}
