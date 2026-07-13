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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Structured result payload for Riak operations shared by REPL and MCP handlers.
 */
public final class RiakOperationResult {

    private final boolean success;
    private final String message;
    private final String errorCode;
    private final Map<String, Object> data;

    private RiakOperationResult(
        boolean success,
        String message,
        String errorCode,
        Map<String, Object> data
    ) {
        this.success = success;
        this.message = message;
        this.errorCode = errorCode;
        this.data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }

    public static RiakOperationResult success(String message, Map<String, Object> data) {
        return new RiakOperationResult(true, message, null, data == null ? Map.of() : data);
    }

    public static RiakOperationResult error(String message, String errorCode) {
        return new RiakOperationResult(false, message, errorCode, Map.of());
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Map<String, Object> getData() {
        return data;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", success);
        payload.put("message", message);
        if (errorCode != null) {
            payload.put("errorCode", errorCode);
        }
        payload.put("data", data);
        return payload;
    }
}
