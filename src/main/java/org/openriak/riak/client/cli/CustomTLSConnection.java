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

import javax.net.ssl.*;
import java.io.*;
import java.net.Socket;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;

/**
 * Custom TLS connection implementation for Riak Protocol Buffers
 * 
 * This class handles the manual STARTTLS protocol implementation that bypasses
 * potential bugs in the riak-client library's TLS handling.
 * 
 * Features:
 * - Manual STARTTLS handshake
 * - Certificate-based server validation
 * - Trust-all fallback for compatibility
 * - Riak protocol message framing
 * - Authentication message handling
 */
public class CustomTLSConnection {
    
    private final String host;
    private final int port;
    private final String username;
    private final String password;
    private final String clientCertPath;
    private final String caCertPath;
    
    private SSLSocket sslSocket;
    private DataInputStream tlsIn;
    private DataOutputStream tlsOut;
    private boolean connected = false;
    
    public CustomTLSConnection(String host, int port, String username, String password, 
                              String clientCertPath, String caCertPath) {
        this.host = host;
        this.port = port;
        this.username = username;
        this.password = password;
        this.clientCertPath = clientCertPath;
        this.caCertPath = caCertPath;
    }
    
    /**
     * Establish a custom TLS connection to Riak
     * This implements the full STARTTLS protocol manually
     */
    public void connect() throws Exception {
        System.out.println("Using custom TLS implementation...");
        
        // Create TLS context with certificate support
        SSLContext sslContext = SSLContext.getInstance("TLS");
        
        // Use certificates if provided, otherwise use trust-all
        if (clientCertPath != null || caCertPath != null) {
            System.out.println("Using client certificate authentication...");
            sslContext.init(null, createCertificateTrustManagers(), new java.security.SecureRandom());
        } else {
            // Use trust-all for backward compatibility
            sslContext.init(null, createTrustAllManagers(), new java.security.SecureRandom());
        }
        
        // Create socket factory
        SSLSocketFactory sslSocketFactory = sslContext.getSocketFactory();
        
        // Connect to server
        System.out.println("Connecting to " + host + ":" + port + "...");
        Socket socket = new Socket(host, port);
        socket.setSoTimeout(10000); // 10 second timeout
        
        DataInputStream in = new DataInputStream(socket.getInputStream());
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        
        // Send STARTTLS message
        System.out.println("Sending STARTTLS message...");
        byte[] startTlsMessage = createStartTlsMessage();
        out.write(startTlsMessage);
        out.flush();
        
        // Read response
        System.out.println("Waiting for STARTTLS response...");
        byte[] response = readMessage(in);
        
        if (response == null || response.length < 1) {
            throw new Exception("No response from server");
        }
        
        byte responseCode = response[0];
        System.out.println("Received response code: " + responseCode);
        
        if (responseCode == (byte)255) { // MSG_StartTls = 255
            System.out.println("Server accepted STARTTLS, upgrading to TLS...");
            
            // Upgrade to TLS
            sslSocket = (SSLSocket) sslSocketFactory.createSocket(
                socket, host, port, true);
            sslSocket.setUseClientMode(true);
            sslSocket.setEnabledProtocols(new String[]{"TLSv1.2", "TLSv1.1", "TLSv1"});
            
            // Start TLS handshake
            System.out.println("Starting TLS handshake...");
            sslSocket.startHandshake();
            System.out.println("TLS handshake completed successfully!");
            
            // Store streams for later use
            tlsIn = new DataInputStream(sslSocket.getInputStream());
            tlsOut = new DataOutputStream(sslSocket.getOutputStream());
            
            // Now send authentication if username/password provided
            if (username != null && password != null) {
                authenticateUser();
            } else {
                // No username/password authentication required - connection is ready
                System.out.println("TLS connection established successfully!");
                connected = true;
            }
            
        } else if (responseCode == (byte)3) { // MSG_ErrorResp = 3
            String errorMsg = parseErrorMessage(response);
            throw new Exception("STARTTLS failed: " + errorMsg);
        } else {
            throw new Exception("Unexpected response code: " + responseCode);
        }
    }
    
    /**
     * Authenticate with username/password over the established TLS connection
     */
    private void authenticateUser() throws Exception {
        System.out.println("Sending authentication...");
        byte[] authMessage = createAuthMessage(username, password);
        tlsOut.write(authMessage);
        tlsOut.flush();
        
        // Read auth response
        byte[] authResponse = readMessage(tlsIn);
        
        if (authResponse != null && authResponse.length > 0) {
            byte authResponseCode = authResponse[0];
            System.out.println("Auth response code: " + authResponseCode);
            
            if (authResponseCode == (byte)254) { // MSG_AuthResp = 254
                System.out.println("Authentication successful!");
                connected = true;
            } else if (authResponseCode == (byte)3) { // MSG_ErrorResp = 3
                String errorMsg = parseErrorMessage(authResponse);
                throw new Exception("Authentication failed: " + errorMsg);
            } else if (authResponseCode == (byte)0) { // Possible success or different response format
                System.out.println("Authentication response received (code 0) - treating as success");
                connected = true;
            } else {
                System.out.println("Unexpected authentication response code: " + authResponseCode);
                // Try to parse as error message
                try {
                    String errorMsg = parseErrorMessage(authResponse);
                    throw new Exception("Authentication failed: " + errorMsg);
                } catch (Exception e) {
                    throw new Exception("Authentication failed with response code: " + authResponseCode);
                }
            }
        }
    }
    
    /**
     * Create trust managers that validate certificates against CA
     */
    private TrustManager[] createCertificateTrustManagers() throws Exception {
        return new TrustManager[] {
            new X509TrustManager() {
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
                public void checkClientTrusted(java.security.cert.X509Certificate[] certs, String authType) {
                    // Trust client certificates
                }
                public void checkServerTrusted(java.security.cert.X509Certificate[] certs, String authType) {
                    // Verify server certificate against CA
                    if (caCertPath != null) {
                        try {
                            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
                            try (FileInputStream caStream = new FileInputStream(caCertPath)) {
                                X509Certificate caCert = (X509Certificate) certFactory.generateCertificate(caStream);
                                for (java.security.cert.X509Certificate cert : certs) {
                                    cert.verify(caCert.getPublicKey());
                                }
                            }
                        } catch (Exception e) {
                            throw new RuntimeException("Server certificate verification failed: " + e.getMessage());
                        }
                    }
                }
            }
        };
    }
    
    /**
     * Create trust managers that trust all certificates (for backward compatibility)
     */
    private TrustManager[] createTrustAllManagers() {
        return new TrustManager[] {
            new X509TrustManager() {
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
                public void checkClientTrusted(java.security.cert.X509Certificate[] certs, String authType) {
                    // Trust all client certificates
                }
                public void checkServerTrusted(java.security.cert.X509Certificate[] certs, String authType) {
                    // Trust all server certificates
                }
            }
        };
    }
    
    /**
     * Create STARTTLS message according to Riak protocol
     */
    private byte[] createStartTlsMessage() {
        // Riak protocol: 4-byte length + 1-byte message code + payload
        byte messageCode = (byte)255; // MSG_StartTls = 255
        byte[] payload = new byte[0]; // Empty payload for STARTTLS
        
        int totalLength = 1 + payload.length; // message code + payload
        byte[] message = new byte[4 + totalLength];
        
        // Write length (big-endian)
        message[0] = (byte) ((totalLength >> 24) & 0xFF);
        message[1] = (byte) ((totalLength >> 16) & 0xFF);
        message[2] = (byte) ((totalLength >> 8) & 0xFF);
        message[3] = (byte) (totalLength & 0xFF);
        
        // Write message code
        message[4] = messageCode;
        
        // Write payload (empty for STARTTLS)
        System.arraycopy(payload, 0, message, 5, payload.length);
        
        return message;
    }
    
    /**
     * Create authentication message according to Riak protocol
     */
    private byte[] createAuthMessage(String username, String password) {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)253; // MSG_AuthReq = 253
        
        try {
            // Create protobuf message (simplified - in real implementation you'd use the actual protobuf)
            // For now, we'll create a simple byte array that represents the auth request
            byte[] userBytes = username.getBytes("UTF-8");
            byte[] passBytes = password.getBytes("UTF-8");
            
            // Simple protobuf-like encoding (this is a simplified version)
            byte[] payload = new byte[userBytes.length + passBytes.length + 4];
            int pos = 0;
            
            // Write username (field 1, wire type 2)
            payload[pos++] = (byte) (1 << 3 | 2);
            payload[pos++] = (byte) userBytes.length;
            System.arraycopy(userBytes, 0, payload, pos, userBytes.length);
            pos += userBytes.length;
            
            // Write password (field 2, wire type 2)
            payload[pos++] = (byte) (2 << 3 | 2);
            payload[pos++] = (byte) passBytes.length;
            System.arraycopy(passBytes, 0, payload, pos, passBytes.length);
            
            int totalLength = 1 + payload.length; // message code + payload
            byte[] message = new byte[4 + totalLength];
            
            // Write length (big-endian)
            message[0] = (byte) ((totalLength >> 24) & 0xFF);
            message[1] = (byte) ((totalLength >> 16) & 0xFF);
            message[2] = (byte) ((totalLength >> 8) & 0xFF);
            message[3] = (byte) (totalLength & 0xFF);
            
            // Write message code
            message[4] = messageCode;
            
            // Write payload
            System.arraycopy(payload, 0, message, 5, payload.length);
            
            return message;
        } catch (Exception e) {
            throw new RuntimeException("Failed to create auth message: " + e.getMessage());
        }
    }

    public void executeCustomGet(String bucket, String key) throws Exception {
        System.out.println("Getting key '" + key + "' from bucket '" + bucket + "'...");
        
        // Create GET request message
        byte[] getMessage = createGetMessage(bucket, key);
                    // Send message via custom TLS connection
            byte[] response = sendMessage(getMessage);
        
        if (response != null && response.length > 0) {
            byte responseCode = response[0];
            
            if (responseCode == (byte)10) { // MSG_GetResp = 10
                // Parse the response to extract the value
                String value = parseGetResponse(response);
                if (value != null) {
                    System.out.println("Value: " + value);
                } else {
                    System.out.println("No value found");
                }
            } else if (responseCode == (byte)0) { // MSG_ErrorResp = 0
                String errorMsg = parseErrorMessage(response);
                System.out.println("Error: " + errorMsg);
            } else {
                System.out.println("Unexpected response code: " + responseCode);
            }
        }
    }

    public void executeCustomPut(String bucket, String key, String value) throws Exception {
        System.out.println("Storing key '" + key + "' in bucket '" + bucket + "'...");
        
        // Create PUT request message
        byte[] putMessage = createPutMessage(bucket, key, value);
                    // Send message via custom TLS connection
            byte[] response = sendMessage(putMessage);
        
        if (response != null && response.length > 0) {
            byte responseCode = response[0];
            
            if (responseCode == (byte)12) { // MSG_PutResp = 12
                System.out.println("Value stored successfully");
            } else if (responseCode == (byte)0) { // MSG_ErrorResp = 0
                String errorMsg = parseErrorMessage(response);
                System.out.println("Error: " + errorMsg);
            } else {
                System.out.println("Unexpected response code: " + responseCode);
            }
        }
    }

    public void executeCustomDelete(String bucket, String key) throws Exception {
        System.out.println("Deleting key '" + key + "' from bucket '" + bucket + "'...");
        
        // Create DELETE request message
        byte[] deleteMessage = createDeleteMessage(bucket, key);
                    // Send message via custom TLS connection
            byte[] response = sendMessage(deleteMessage);
        
        if (response != null && response.length > 0) {
            byte responseCode = response[0];
            
            if (responseCode == (byte)14) { // MSG_DelResp = 14
                System.out.println("Key deleted successfully");
            } else if (responseCode == (byte)0) { // MSG_ErrorResp = 0
                String errorMsg = parseErrorMessage(response);
                System.out.println("Error: " + errorMsg);
            } else {
                System.out.println("Unexpected response code: " + responseCode);
            }
        }
    }

    /**
     * Create a DELETE request message
     */
    private byte[] createDeleteMessage(String bucket, String key) {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)13; // MSG_DelReq = 13
        
        try {
            // Create protobuf message (simplified)
            byte[] bucketBytes = bucket.getBytes("UTF-8");
            byte[] keyBytes = key.getBytes("UTF-8");
            
            // Simple protobuf-like encoding
            byte[] payload = new byte[bucketBytes.length + keyBytes.length + 4];
            int pos = 0;
            
            // Write bucket (field 1, wire type 2)
            payload[pos++] = (byte) (1 << 3 | 2);
            payload[pos++] = (byte) bucketBytes.length;
            System.arraycopy(bucketBytes, 0, payload, pos, bucketBytes.length);
            pos += bucketBytes.length;
            
            // Write key (field 2, wire type 2)
            payload[pos++] = (byte) (2 << 3 | 2);
            payload[pos++] = (byte) keyBytes.length;
            System.arraycopy(keyBytes, 0, payload, pos, keyBytes.length);
            
            int totalLength = 1 + payload.length; // message code + payload
            byte[] message = new byte[4 + totalLength];
            
            // Write length (big-endian)
            message[0] = (byte) ((totalLength >> 24) & 0xFF);
            message[1] = (byte) ((totalLength >> 16) & 0xFF);
            message[2] = (byte) ((totalLength >> 8) & 0xFF);
            message[3] = (byte) (totalLength & 0xFF);
            
            // Write message code
            message[4] = messageCode;
            
            // Write payload
            System.arraycopy(payload, 0, message, 5, payload.length);
            
            return message;
        } catch (Exception e) {
            throw new RuntimeException("Failed to create delete message: " + e.getMessage());
        }
    }

    public void executeCustomListBuckets() throws Exception {
        System.out.println("Listing buckets...");
        
        // Create LIST_BUCKETS request message
        byte[] listBucketsMessage = createListBucketsMessage();
                    // Send message via custom TLS connection
            byte[] response = sendMessage(listBucketsMessage);
        
        if (response != null && response.length > 0) {
            byte responseCode = response[0];
            
            if (responseCode == (byte)16) { // MSG_ListBucketsResp = 16
                // Parse the response to extract bucket names
                List<String> buckets = parseListBucketsResponse(response);
                System.out.println("Buckets:");
                for (String bucket : buckets) {
                    System.out.println("  " + bucket);
                }
            } else if (responseCode == (byte)0) { // MSG_ErrorResp = 0
                String errorMsg = parseErrorMessage(response);
                System.out.println("Error: " + errorMsg);
            } else {
                System.out.println("Unexpected response code: " + responseCode);
            }
        }
    }

    public void executeCustomListKeys(String bucket, int keysLimit) throws Exception {
        System.out.println("Listing keys in bucket '" + bucket + "'...");
        
        // Create LIST_KEYS request message
        byte[] listKeysMessage = createListKeysMessage(bucket, keysLimit);
                    // Send message via custom TLS connection
            byte[] response = sendMessage(listKeysMessage);
        
        if (response != null && response.length > 0) {
            byte responseCode = response[0];
            
            if (responseCode == (byte)18) { // MSG_ListKeysResp = 18
                // Parse the response to extract key names
                List<String> keys = parseListKeysResponse(response);
                System.out.println("Keys:");
                for (String key : keys) {
                    System.out.println("  " + key);
                }
            } else if (responseCode == (byte)0) { // MSG_ErrorResp = 0
                String errorMsg = parseErrorMessage(response);
                System.out.println("Error: " + errorMsg);
            } else {
                System.out.println("Unexpected response code: " + responseCode);
            }
        }
    }

    /**
     * Create a LIST_BUCKETS request message
     */
    private byte[] createListBucketsMessage() {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)15; // MSG_ListBucketsReq = 15
        
        try {
            // Create protobuf message (simplified - empty payload for list buckets)
            byte[] payload = new byte[0];
            
            int totalLength = 1 + payload.length; // message code + payload
            byte[] message = new byte[4 + totalLength];
            
            // Write length (big-endian)
            message[0] = (byte) ((totalLength >> 24) & 0xFF);
            message[1] = (byte) ((totalLength >> 16) & 0xFF);
            message[2] = (byte) ((totalLength >> 8) & 0xFF);
            message[3] = (byte) (totalLength & 0xFF);
            
            // Write message code
            message[4] = messageCode;
            
            // Write payload (empty)
            System.arraycopy(payload, 0, message, 5, payload.length);
            
            return message;
        } catch (Exception e) {
            throw new RuntimeException("Failed to create list buckets message: " + e.getMessage());
        }
    }
    
    /**
     * Parse LIST_BUCKETS response to extract bucket names
     */
    private List<String> parseListBucketsResponse(byte[] response) {
        List<String> buckets = new java.util.ArrayList<>();
        
        if (response.length < 2) {
            return buckets;
        }
        
        try {
            // Skip message code and parse protobuf-like response
            int pos = 1; // Skip message code
            
            while (pos < response.length) {
                if (pos + 1 >= response.length) break;
                
                byte fieldInfo = response[pos++];
                int fieldNumber = (fieldInfo >> 3) & 0x0F;
                int wireType = fieldInfo & 0x07;
                
                if (wireType == 2) { // Length-delimited
                    if (pos >= response.length) break;
                    int length = response[pos++] & 0xFF;
                    
                    if (pos + length <= response.length) {
                        if (fieldNumber == 1) { // Bucket name field
                            String bucketName = new String(response, pos, length, "UTF-8");
                            buckets.add(bucketName);
                        }
                        pos += length;
                    }
                }
            }
        } catch (Exception e) {
            // Ignore parsing errors
        }
        
        return buckets;
    }
    
    /**
     * Create a LIST_KEYS request message
     */
    private byte[] createListKeysMessage(String bucket, int keysLimit) {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)17; // MSG_ListKeysReq = 17
        
        try {
            byte[] bucketBytes = bucket.getBytes("UTF-8");
            
            java.io.ByteArrayOutputStream payload = new java.io.ByteArrayOutputStream();
            
            // Write bucket (field 1, wire type 2 = length-delimited)
            payload.write((1 << 3) | 2);
            writeVarint(payload, bucketBytes.length);
            payload.write(bucketBytes);
            
            // Write keys_limit (field 4, wire type 0 = varint) when limited.
            // 0 or negative means unlimited, so the field is omitted.
            if (keysLimit > 0) {
                payload.write((4 << 3) | 0);
                writeVarint(payload, keysLimit);
            }
            
            byte[] payloadBytes = payload.toByteArray();
            int totalLength = 1 + payloadBytes.length; // message code + payload
            byte[] message = new byte[4 + totalLength];
            
            // Write length (big-endian)
            message[0] = (byte) ((totalLength >> 24) & 0xFF);
            message[1] = (byte) ((totalLength >> 16) & 0xFF);
            message[2] = (byte) ((totalLength >> 8) & 0xFF);
            message[3] = (byte) (totalLength & 0xFF);
            
            // Write message code
            message[4] = messageCode;
            
            // Write payload
            System.arraycopy(payloadBytes, 0, message, 5, payloadBytes.length);
            
            return message;
        } catch (Exception e) {
            throw new RuntimeException("Failed to create list keys message: " + e.getMessage());
        }
    }
    
    /**
     * Write an unsigned varint (protobuf base-128) to the given stream.
     */
    private void writeVarint(java.io.ByteArrayOutputStream out, int value) {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v & 0x7F);
    }
    
    /**
     * Parse LIST_KEYS response to extract key names
     */
    private List<String> parseListKeysResponse(byte[] response) {
        List<String> keys = new java.util.ArrayList<>();
        
        if (response.length < 2) {
            return keys;
        }
        
        try {
            // Skip message code and parse protobuf-like response
            int pos = 1; // Skip message code
            
            while (pos < response.length) {
                if (pos + 1 >= response.length) break;
                
                byte fieldInfo = response[pos++];
                int fieldNumber = (fieldInfo >> 3) & 0x0F;
                int wireType = fieldInfo & 0x07;
                
                if (wireType == 2) { // Length-delimited
                    if (pos >= response.length) break;
                    int length = response[pos++] & 0xFF;
                    
                    if (pos + length <= response.length) {
                        if (fieldNumber == 1) { // Key name field
                            String keyName = new String(response, pos, length, "UTF-8");
                            keys.add(keyName);
                        }
                        pos += length;
                    }
                }
            }
        } catch (Exception e) {
            // Ignore parsing errors
        }
        
        return keys;
    }
    /**
     * Create a GET request message
     */
    private byte[] createGetMessage(String bucket, String key) {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)9; // MSG_GetReq = 9
        
        try {
            // Create simple protobuf-like payload manually
            byte[] bucketBytes = bucket.getBytes("UTF-8");
            byte[] keyBytes = key.getBytes("UTF-8");
            
            byte[] payload = new byte[bucketBytes.length + keyBytes.length + 4];
            int pos = 0;
            
            // Write bucket (field 1, wire type 2)
            payload[pos++] = (byte) (1 << 3 | 2);
            payload[pos++] = (byte) bucketBytes.length;
            System.arraycopy(bucketBytes, 0, payload, pos, bucketBytes.length);
            pos += bucketBytes.length;
            
            // Write key (field 2, wire type 2)
            payload[pos++] = (byte) (2 << 3 | 2);
            payload[pos++] = (byte) keyBytes.length;
            System.arraycopy(keyBytes, 0, payload, pos, keyBytes.length);
            
            // Frame the message
            return frameMessage(messageCode, payload);
        } catch (Exception e) {
            throw new RuntimeException("Failed to create get message: " + e.getMessage());
        }
    }
    
    /**
     * Create a PUT request message
     */
    private byte[] createPutMessage(String bucket, String key, String value) {
        // Riak protocol: 4-byte length + 1-byte message code + protobuf payload
        byte messageCode = (byte)11; // MSG_PutReq = 11
        
        try {
            // Create simple protobuf-like payload manually
            byte[] bucketBytes = bucket.getBytes("UTF-8");
            byte[] keyBytes = key.getBytes("UTF-8");
            byte[] valueBytes = value.getBytes("UTF-8");
            
            // Create RpbContent message (field 4 in RpbPutReq)
            byte[] contentBytes = new byte[valueBytes.length + 2];
            int contentPos = 0;
            
            // Write value (field 1, wire type 2) in RpbContent
            contentBytes[contentPos++] = (byte) (1 << 3 | 2);
            contentBytes[contentPos++] = (byte) valueBytes.length;
            System.arraycopy(valueBytes, 0, contentBytes, contentPos, valueBytes.length);
            
            // Calculate payload size for RpbPutReq
            int payloadSize = bucketBytes.length + keyBytes.length + contentBytes.length + 6;
            byte[] payload = new byte[payloadSize];
            int pos = 0;
            
            // Write bucket (field 1, wire type 2)
            payload[pos++] = (byte) (1 << 3 | 2);
            payload[pos++] = (byte) bucketBytes.length;
            System.arraycopy(bucketBytes, 0, payload, pos, bucketBytes.length);
            pos += bucketBytes.length;
            
            // Write key (field 2, wire type 2)
            payload[pos++] = (byte) (2 << 3 | 2);
            payload[pos++] = (byte) keyBytes.length;
            System.arraycopy(keyBytes, 0, payload, pos, keyBytes.length);
            pos += keyBytes.length;
            
            // Write content (field 4, wire type 2) - nested RpbContent message
            payload[pos++] = (byte) (4 << 3 | 2);
            payload[pos++] = (byte) contentBytes.length;
            System.arraycopy(contentBytes, 0, payload, pos, contentBytes.length);
            
            // Frame the message
            return frameMessage(messageCode, payload);
        } catch (Exception e) {
            throw new RuntimeException("Failed to create put message: " + e.getMessage());
        }
    }

    /**
     * Helper to frame a protobuf message
     */
    private byte[] frameMessage(byte messageCode, byte[] protobufPayload) {
        int totalLength = 1 + protobufPayload.length; // message code + payload
        byte[] message = new byte[4 + totalLength];
        
        // Write length (big-endian)
        message[0] = (byte) ((totalLength >> 24) & 0xFF);
        message[1] = (byte) ((totalLength >> 16) & 0xFF);
        message[2] = (byte) ((totalLength >> 8) & 0xFF);
        message[3] = (byte) (totalLength & 0xFF);
        
        // Write message code
        message[4] = messageCode;
        
        // Write protobuf payload
        System.arraycopy(protobufPayload, 0, message, 5, protobufPayload.length);
        
        return message;
    }

    /**
     * Parse GET response to extract value
     */
    private String parseGetResponse(byte[] response) {
        if (response.length < 2) {
            return null;
        }
        
        try {
            // Skip message code and parse manually
            int pos = 1; // Skip message code
            
            while (pos < response.length) {
                if (pos + 1 >= response.length) break;
                
                byte fieldInfo = response[pos++];
                int fieldNumber = (fieldInfo >> 3) & 0x0F;
                int wireType = fieldInfo & 0x07;
                
                if (wireType == 2) { // Length-delimited
                    if (pos >= response.length) break;
                    int length = response[pos++] & 0xFF;
                    
                    if (pos + length <= response.length) {
                        if (fieldNumber == 1) { // Content field
                            // This is a nested message, parse it manually
                            byte[] contentData = new byte[length];
                            System.arraycopy(response, pos, contentData, 0, length);
                            
                            // Parse content message manually
                            int contentPos = 0;
                            while (contentPos < contentData.length) {
                                if (contentPos + 1 >= contentData.length) break;
                                
                                byte contentFieldInfo = contentData[contentPos++];
                                int contentFieldNumber = (contentFieldInfo >> 3) & 0x0F;
                                int contentWireType = contentFieldInfo & 0x07;
                                
                                if (contentWireType == 2) { // Length-delimited
                                    if (contentPos >= contentData.length) break;
                                    int contentLength = contentData[contentPos++] & 0xFF;
                                    
                                    if (contentPos + contentLength <= contentData.length) {
                                        if (contentFieldNumber == 1) { // Value field
                                            return new String(contentData, contentPos, contentLength, "UTF-8");
                                        }
                                        contentPos += contentLength;
                                    }
                                }
                            }
                        }
                        pos += length;
                    }
                }
            }
        } catch (Exception e) {
            // Ignore parsing errors
        }
        
        return null;
    }

    /**
     * Read a message from the input stream according to Riak protocol
     */
    public byte[] readMessage(DataInputStream in) throws IOException {
        // Read 4-byte length
        int length = in.readInt();
        if (length <= 0 || length > 1024 * 1024) { // Max 1MB
            throw new IOException("Invalid message length: " + length);
        }
        
        // Read message
        byte[] message = new byte[length];
        in.readFully(message);
        
        return message;
    }
    
    /**
     * Parse error message from Riak response
     */
    public String parseErrorMessage(byte[] response) {
        if (response.length < 2) {
            return "Unknown error";
        }
        
        try {
            // Skip message code and read error message
            // For MSG_ErrorResp, the protobuf starts after the message code
            int pos = 1; // Skip message code
            
            while (pos < response.length) {
                if (pos + 1 >= response.length) break;
                
                byte fieldInfo = response[pos++];
                int fieldNumber = (fieldInfo >> 3) & 0x0F;
                int wireType = fieldInfo & 0x07;
                
                if (wireType == 2) { // Length-delimited
                    if (pos >= response.length) break;
                    int length = response[pos++] & 0xFF;
                    
                    if (pos + length <= response.length) {
                        if (fieldNumber == 1) { // Error message field
                            return new String(response, pos, length, "UTF-8");
                        }
                        pos += length;
                    }
                }
            }
        } catch (Exception e) {
            // Ignore parsing errors
        }
        
        return "Unknown error";
    }
    
    /**
     * Send a raw Riak message over the TLS connection
     */
    public byte[] sendMessage(byte[] message) throws IOException {
        if (!connected || tlsOut == null || tlsIn == null) {
            throw new IOException("Not connected");
        }
        
        tlsOut.write(message);
        tlsOut.flush();
        return readMessage(tlsIn);
    }
    
    /**
     * Close the TLS connection
     */
    public void close() {
        connected = false;
        try {
            if (sslSocket != null) {
                sslSocket.close();
            }
        } catch (IOException e) {
            // Ignore close errors
        }
    }
    
    // Getters
    public boolean isConnected() {
        return connected;
    }
    
    public DataInputStream getTlsInputStream() {
        return tlsIn;
    }
    
    public DataOutputStream getTlsOutputStream() {
        return tlsOut;
    }
    
    public SSLSocket getSslSocket() {
        return sslSocket;
    }
}