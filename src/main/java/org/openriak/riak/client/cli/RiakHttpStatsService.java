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

import java.io.InputStream;
import java.net.URI;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Fetches Riak node stats directly from the HTTP(S) /stats endpoint.
 */
public final class RiakHttpStatsService {

    private static final int CONNECT_TIMEOUT_SECONDS = 5;
    private static final int READ_TIMEOUT_SECONDS = 15;
    private static final int MAX_BODY_CHARS_IN_MESSAGE = 200_000;

    private final String host;
    private final int statsPort;
    private final boolean useTls;
    private final boolean insecureTls;
    private final HttpClient httpClient;

    public RiakHttpStatsService(String host, int statsPort, boolean useTls, boolean insecureTls) {
        this.host = host;
        this.statsPort = statsPort;
        this.useTls = useTls;
        this.insecureTls = insecureTls;
        this.httpClient = buildHttpClient();
    }

    public RiakOperationResult fetchStats() throws Exception {
        URI statsUri = buildStatsUri();
        HttpStatsResponse response = (useTls && insecureTls)
            ? fetchStatsInsecure(statsUri)
            : fetchStatsDefault(statsUri);
        String responseBody = response.body == null ? "" : response.body;
        String messageBody = toMessageBody(responseBody);
        boolean bodyTruncated = responseBody.length() > MAX_BODY_CHARS_IN_MESSAGE;
        String structuredBody = bodyTruncated
            ? responseBody.substring(0, MAX_BODY_CHARS_IN_MESSAGE)
            : responseBody;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", statsUri.toString());
        data.put("statusCode", response.statusCode);
        data.put("contentType", firstHeader(response.headers, "content-type"));
        data.put("body", structuredBody);
        data.put("bodyChars", responseBody.length());
        data.put("bodyTruncated", bodyTruncated);
        data.put("insecureTls", insecureTls && useTls);
        data.put("headers", response.headers);

        String message = "HTTP " + response.statusCode + " " + statsUri + "\n" + messageBody;
        if (response.statusCode >= 200 && response.statusCode < 300) {
            return RiakOperationResult.success(message, data);
        }
        return RiakOperationResult.error(message, "HTTP_STATS_FAILED");
    }

    private URI buildStatsUri() {
        String scheme = useTls ? "https" : "http";
        String hostPart = host != null && host.contains(":") && !host.startsWith("[")
            ? "[" + host + "]"
            : host;
        return URI.create(scheme + "://" + hostPart + ":" + statsPort + "/stats");
    }

    private static String toMessageBody(String body) {
        if (body.length() <= MAX_BODY_CHARS_IN_MESSAGE) {
            return body;
        }
        return body.substring(0, MAX_BODY_CHARS_IN_MESSAGE)
            + "\n... truncated ... ("
            + (body.length() - MAX_BODY_CHARS_IN_MESSAGE)
            + " more characters)";
    }

    private static String firstHeader(Map<String, List<String>> headers, String name) {
        List<String> values = headers.get(name);
        if (values == null || values.isEmpty()) {
            return "";
        }
        return values.get(0);
    }

    private HttpClient buildHttpClient() {
        HttpClient.Builder builder = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS));
        if (useTls && insecureTls) {
            try {
                SSLContext sslContext = SSLContext.getInstance("TLS");
                sslContext.init(
                    null,
                    new TrustManager[]{new TrustAllX509TrustManager()},
                    new SecureRandom()
                );
                SSLParameters sslParameters = new SSLParameters();
                // Null disables hostname verification for this client.
                sslParameters.setEndpointIdentificationAlgorithm(null);
                builder.sslContext(sslContext);
                builder.sslParameters(sslParameters);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to configure insecure TLS stats client", e);
            }
        }
        return builder.build();
    }

    private HttpStatsResponse fetchStatsDefault(URI statsUri) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(statsUri)
            .timeout(Duration.ofSeconds(READ_TIMEOUT_SECONDS))
            .header("Accept", "application/json")
            .GET()
            .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return new HttpStatsResponse(response.statusCode(), response.body(), response.headers().map());
    }

    private HttpStatsResponse fetchStatsInsecure(URI statsUri) throws Exception {
        URL url = statsUri.toURL();
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_SECONDS * 1000);
        connection.setReadTimeout(READ_TIMEOUT_SECONDS * 1000);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");

        if (connection instanceof HttpsURLConnection) {
            HttpsURLConnection httpsConnection = (HttpsURLConnection) connection;
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(
                null,
                new TrustManager[]{new TrustAllX509TrustManager()},
                new SecureRandom()
            );
            HostnameVerifier allowAllHostnames = (hostname, session) -> true;
            httpsConnection.setSSLSocketFactory(sslContext.getSocketFactory());
            httpsConnection.setHostnameVerifier(allowAllHostnames);
        }

        int status = connection.getResponseCode();
        InputStream bodyStream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String body = "";
        if (bodyStream != null) {
            body = new String(bodyStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : connection.getHeaderFields().entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            headers.put(entry.getKey().toLowerCase(), entry.getValue() == null ? List.of() : entry.getValue());
        }

        return new HttpStatsResponse(status, body, headers);
    }

    private static final class TrustAllX509TrustManager implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
            // Intentionally trust-all for explicit insecure mode.
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {
            // Intentionally trust-all for explicit insecure mode.
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private static final class HttpStatsResponse {
        private final int statusCode;
        private final String body;
        private final Map<String, List<String>> headers;

        private HttpStatsResponse(int statusCode, String body, Map<String, List<String>> headers) {
            this.statusCode = statusCode;
            this.body = body;
            this.headers = headers;
        }
    }
}
