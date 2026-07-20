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

import com.basho.riak.client.api.RiakClient;
import com.basho.riak.client.api.commands.buckets.ListBuckets;
import com.basho.riak.client.api.commands.kv.DeleteValue;
import com.basho.riak.client.api.commands.kv.FetchValue;
import com.basho.riak.client.api.commands.kv.ListKeys;
import com.basho.riak.client.api.commands.kv.StoreValue;
import com.basho.riak.client.core.query.Location;
import com.basho.riak.client.core.query.Namespace;
import com.basho.riak.client.core.query.RiakObject;
import com.basho.riak.client.core.util.BinaryValue;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared Riak operations used by interactive CLI mode and MCP mode.
 */
public class RiakOperationsService {

    /**
     * Cap lines printed into the human-readable {@link RiakOperationResult} message for list tools.
     * Structured {@code data} always contains the full list; this avoids overwhelming MCP text panels.
     */
    private static final int MAX_LIST_ITEMS_IN_MESSAGE = 500;

    /** Cap UTF-8 body size embedded in the {@link RiakOperationResult} message for {@link #get}. */
    private static final int MAX_VALUE_CHARS_IN_MESSAGE = 65536;

    private final RiakClient client;
    private final String defaultBucketType;

    public RiakOperationsService(RiakClient client, String defaultBucketType) {
        this.client = client;
        this.defaultBucketType = defaultBucketType;
    }

    public RiakOperationResult ping() throws Exception {
        Namespace ns = new Namespace(defaultBucketType, "ping-test");
        Location location = new Location(ns, "test-key");
        FetchValue fv = new FetchValue.Builder(location).withTimeout(3000).build();
        client.execute(fv);
        return RiakOperationResult.success("Ping successful", Map.of("reachable", true));
    }

    public RiakOperationResult get(String bucket, String key) throws Exception {
        Namespace ns = new Namespace(defaultBucketType, bucket);
        Location location = new Location(ns, key);
        FetchValue fv = new FetchValue.Builder(location).withTimeout(5000).build();

        FetchValue.Response response = client.execute(fv);
        if (response.isNotFound()) {
            return RiakOperationResult.success(
                "Key not found",
                Map.of("found", false, "bucket", bucket, "key", key)
            );
        }

        List<RiakObject> values = response.getValues();
        if (values.isEmpty()) {
            return RiakOperationResult.success(
                "No value found",
                Map.of("found", false, "bucket", bucket, "key", key)
            );
        }

        RiakObject obj = values.get(0);
        String valueUtf8 = obj.getValue().toStringUtf8();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("found", true);
        data.put("bucket", bucket);
        data.put("key", key);
        data.put("value", valueUtf8);
        data.put("siblings", values.size());
        return RiakOperationResult.success(
            formatGetMessage(bucket, key, values.size(), valueUtf8),
            data
        );
    }

    public RiakOperationResult head(String bucket, String key) throws Exception {
        Namespace ns = new Namespace(defaultBucketType, bucket);
        Location location = new Location(ns, key);
        FetchValue fv = new FetchValue.Builder(location)
            .withTimeout(5000)
            .withOption(FetchValue.Option.HEAD, true)
            .build();

        FetchValue.Response response = client.execute(fv);
        if (response.isNotFound()) {
            return RiakOperationResult.success(
                "Key not found",
                Map.of("found", false, "bucket", bucket, "key", key)
            );
        }

        List<RiakObject> values = response.getValues();
        if (values.isEmpty()) {
            return RiakOperationResult.success(
                "No value found",
                Map.of("found", false, "bucket", bucket, "key", key)
            );
        }

        RiakObject obj = values.get(0);
        Map<String, String> userMeta = new LinkedHashMap<>();
        if (obj.hasUserMeta() && !obj.getUserMeta().isEmpty()) {
            for (Map.Entry<BinaryValue, BinaryValue> entry : obj.getUserMeta().getUserMetadata()) {
                userMeta.put(entry.getKey().toStringUtf8(), entry.getValue().toStringUtf8());
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("found", true);
        data.put("bucket", bucket);
        data.put("key", key);
        data.put("siblings", values.size());
        data.put("contentType", obj.getContentType());
        if (obj.getVClock() != null) {
            data.put("vclock", obj.getVClock().toString());
        }
        if (obj.hasCharset()) {
            data.put("charset", obj.getCharset());
        }
        data.put("userMetadata", userMeta);
        data.put("valuePresent", obj.hasValue());
        if (obj.hasValue()) {
            data.put("valueLengthBytes", obj.getValue().length());
        }

        return RiakOperationResult.success(formatHeadMessage(bucket, key, obj, values.size(), userMeta), data);
    }

    public RiakOperationResult put(String bucket, String key, String value) throws Exception {
        Namespace ns = new Namespace(defaultBucketType, bucket);
        Location location = new Location(ns, key);
        RiakObject obj = new RiakObject().setValue(BinaryValue.create(value));
        StoreValue sv = new StoreValue.Builder(obj).withLocation(location).withTimeout(5000).build();
        client.execute(sv);

        return RiakOperationResult.success(
            "Value stored successfully",
            Map.of("bucket", bucket, "key", key, "sizeBytes", value.getBytes(StandardCharsets.UTF_8).length)
        );
    }

    public RiakOperationResult delete(String bucket, String key) throws Exception {
        Namespace ns = new Namespace(defaultBucketType, bucket);
        Location location = new Location(ns, key);
        DeleteValue dv = new DeleteValue.Builder(location).withTimeout(5000).build();
        client.execute(dv);

        return RiakOperationResult.success(
            "Key deleted successfully",
            Map.of("bucket", bucket, "key", key)
        );
    }

    public RiakOperationResult listBuckets() throws Exception {
        ListBuckets.Builder listBucketsBuilder = new ListBuckets.Builder(defaultBucketType).withTimeout(5000);
        boolean allowListingConfigured = invokeNoArgIfPresent(listBucketsBuilder, "withAllowListing");
        ListBuckets lb = listBucketsBuilder.build();
        ListBuckets.Response response;
        try {
            response = client.execute(lb);
        } catch (Exception e) {
            if (!allowListingConfigured) {
                throw new Exception(
                    "list-buckets failed and this client does not expose ListBuckets.Builder.withAllowListing(). " +
                    "If your Riak cluster requires explicit listing opt-in, use a newer client build.",
                    e
                );
            }
            throw e;
        }
        List<String> buckets = new ArrayList<>();
        for (Namespace ns : response) {
            buckets.add(ns.getBucketNameAsString());
        }
        return RiakOperationResult.success(
            formatBucketsMessage(buckets),
            Map.of("count", buckets.size(), "buckets", buckets)
        );
    }

    public RiakOperationResult listKeys(String bucket) throws Exception {
        return listKeys(bucket, 0);
    }

    public RiakOperationResult listKeys(String bucket, int keysLimit) throws Exception {
        Namespace ns = new Namespace(defaultBucketType, bucket);
        ListKeys.Builder lkBuilder = new ListKeys.Builder(ns).withTimeout(5000);
        boolean allowListingConfigured = invokeNoArgIfPresent(lkBuilder, "withAllowListing");
        if (keysLimit > 0) {
            lkBuilder.withKeysLimit(keysLimit);
        }
        ListKeys lk = lkBuilder.build();
        ListKeys.Response response;
        try {
            response = client.execute(lk);
        } catch (Exception e) {
            if (!allowListingConfigured) {
                throw new Exception(
                    "list-keys failed and this client does not expose ListKeys.Builder.withAllowListing(). " +
                    "If your Riak cluster requires explicit listing opt-in, use a newer client build.",
                    e
                );
            }
            throw e;
        }
        List<String> keys = new ArrayList<>();
        for (Location location : response) {
            keys.add(location.getKeyAsString());
        }
        return RiakOperationResult.success(
            formatKeysMessage(bucket, keys),
            Map.of("bucket", bucket, "count", keys.size(), "keys", keys)
        );
    }

    private static String formatGetMessage(String bucket, String key, int siblingCount, String valueUtf8) {
        StringBuilder sb = new StringBuilder();
        sb.append("bucket=\"").append(bucket).append("\" key=\"").append(key).append('"');
        if (siblingCount > 1) {
            sb.append(" siblings=").append(siblingCount).append(" (body below is the first sibling)");
        }
        sb.append("\n---\n");
        String body = valueUtf8 != null ? valueUtf8 : "";
        if (body.length() > MAX_VALUE_CHARS_IN_MESSAGE) {
            sb.append(body, 0, MAX_VALUE_CHARS_IN_MESSAGE);
            sb.append("\n---\ntruncated; ")
                .append(body.length() - MAX_VALUE_CHARS_IN_MESSAGE)
                .append(" more characters not shown (full value is in structured content \"value\").");
        } else {
            sb.append(body);
        }
        return sb.toString();
    }

    private static String formatHeadMessage(
        String bucket,
        String key,
        RiakObject obj,
        int siblingCount,
        Map<String, String> userMeta
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("bucket=\"").append(bucket).append("\" key=\"").append(key).append("\"\n");
        sb.append("siblings: ").append(siblingCount).append('\n');
        sb.append("contentType: ")
            .append(obj.getContentType() != null ? obj.getContentType() : "(none)")
            .append('\n');
        if (obj.getVClock() != null) {
            sb.append("vclock: ").append(obj.getVClock().toString()).append('\n');
        }
        if (obj.hasCharset()) {
            sb.append("charset: ").append(obj.getCharset()).append('\n');
        }
        if (userMeta.isEmpty()) {
            sb.append("userMetadata: (none)\n");
        } else {
            sb.append("userMetadata:\n");
            for (Map.Entry<String, String> entry : userMeta.entrySet()) {
                sb.append("  ").append(entry.getKey()).append(" = ").append(entry.getValue()).append('\n');
            }
        }
        sb.append("valuePresent: ").append(obj.hasValue()).append('\n');
        if (obj.hasValue()) {
            sb.append("valueLengthBytes: ").append(obj.getValue().length());
        }
        return sb.toString().trim();
    }

    private static String formatBucketsMessage(List<String> buckets) {
        StringBuilder sb = new StringBuilder();
        sb.append("Buckets (").append(buckets.size()).append("):\n");
        if (buckets.isEmpty()) {
            sb.append("(none)");
            return sb.toString();
        }
        appendLines(sb, buckets);
        return sb.toString().trim();
    }

    private static String formatKeysMessage(String bucket, List<String> keys) {
        StringBuilder sb = new StringBuilder();
        sb.append("Keys in bucket \"").append(bucket).append("\" (").append(keys.size()).append("):\n");
        if (keys.isEmpty()) {
            sb.append("(none)");
            return sb.toString();
        }
        appendLines(sb, keys);
        return sb.toString().trim();
    }

    private static void appendLines(StringBuilder sb, List<String> lines) {
        int shown = Math.min(lines.size(), MAX_LIST_ITEMS_IN_MESSAGE);
        for (int i = 0; i < shown; i++) {
            sb.append(lines.get(i)).append('\n');
        }
        if (lines.size() > MAX_LIST_ITEMS_IN_MESSAGE) {
            sb.append("... and ")
                .append(lines.size() - shown)
                .append(" more not shown above (total ")
                .append(lines.size())
                .append("). The structured tool result includes the full list.");
        }
    }

    private static boolean invokeNoArgIfPresent(Object target, String methodName) throws Exception {
        try {
            target.getClass().getMethod(methodName).invoke(target);
            return true;
        } catch (NoSuchMethodException ignored) {
            // Older client versions do not expose listing opt-in methods.
            return false;
        } catch (ReflectiveOperationException e) {
            throw new Exception("Failed to invoke " + methodName + " on " + target.getClass().getSimpleName(), e);
        }
    }
}
