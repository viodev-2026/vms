package com.example.vms.service;

import com.example.vms.config.WowzaProperties;
import com.example.vms.dto.AddCameraResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.http.HttpStatus;
import org.springframework.core.ParameterizedTypeReference;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;

@Service
public class WowzaRecordingService {
    private static final Logger log = LoggerFactory.getLogger(WowzaRecordingService.class);
    private final WowzaProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public WowzaRecordingService(WowzaProperties properties) {
        this.properties = properties;
        this.restTemplate = new RestTemplate();
        this.objectMapper = new ObjectMapper();
    }

    public String buildBaseUri() {
        return String.format("%s/v2/servers/%s/vhosts/%s/applications/%s/instances/%s",
                properties.getBaseUrl(),
                properties.getServerName(),
                properties.getVhostName(),
                properties.getApplicationName(),
                properties.getInstanceName());
    }

    public Map<String, Object> enableRecording(String streamName, String fileName) {
        if (!StringUtils.hasText(fileName)) {
            fileName = streamName + "." + properties.getRecordingFormat();
        }

        Map<String, Object> body = new HashMap<>();
        body.put("serverName", properties.getServerName());
        body.put("vhostName", properties.getVhostName());
        body.put("applicationName", properties.getApplicationName());
        body.put("instanceName", properties.getInstanceName());
        body.put("streamName", streamName);
        body.put("mediaCasterType", "rtmp");
        body.put("output", Map.of(
                "baseDir", properties.getRecordPath(),
                "fileName", fileName,
                "format", properties.getRecordingFormat()));
        body.put("action", "startRecording");

        return postRecordingAction(body);
    }

    public Map<String, Object> disableRecording(String streamName) {
        Map<String, Object> body = new HashMap<>();
        body.put("serverName", properties.getServerName());
        body.put("vhostName", properties.getVhostName());
        body.put("applicationName", properties.getApplicationName());
        body.put("instanceName", properties.getInstanceName());
        body.put("streamName", streamName);
        body.put("action", "stopRecording");

        return postRecordingAction(body);
    }

    public AddCameraResponse addRtspCamera(String streamName, String rtspUrl) {
        Map<String, Object> body = new HashMap<>();
        body.put("serverName", properties.getServerName());
        body.put("vhostName", properties.getVhostName());
        body.put("applicationName", properties.getApplicationName());
        body.put("instanceName", properties.getInstanceName());
        body.put("sourceType", "rtsp");
        body.put("streamName", streamName);
        body.put("connection", Map.of(
                "uri", rtspUrl));
        JsonNode wowzaResponse;
        JsonNode sourcesSnapshot;
        boolean verified = false;

        try {
            wowzaResponse = postSourceConnection(body);
            sourcesSnapshot = listSources();
            verified = containsStreamName(sourcesSnapshot, streamName);
        } catch (Exception e) {
            wowzaResponse = objectMapper.createObjectNode().put("error",
                    e.getMessage() == null ? e.toString() : e.getMessage());
            sourcesSnapshot = objectMapper.createObjectNode();
            verified = false;
        }

        return new AddCameraResponse(
                streamName,
                rtspUrl,
                properties.getServerName(),
                properties.getVhostName(),
                properties.getApplicationName(),
                properties.getInstanceName(),
                "rtsp",
                verified,
                wowzaResponse,
                sourcesSnapshot);
    }

    public JsonNode listCameras() {
        return listSources();
    }

    private JsonNode postSourceConnection(Map<String, Object> body) {
        try {
            URI uri = new URI(buildBaseUri() + "/sources");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
            if (StringUtils.hasText(properties.getUsername())) {
                headers.setBasicAuth(properties.getUsername(),
                        properties.getPassword() == null ? "" : properties.getPassword());
            }
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.POST, request, String.class);

            if (response != null && looksLikeHtml(response.getBody() == null ? "" : response.getBody(),
                    response.getHeaders().getContentType() != null ? response.getHeaders().getContentType().toString()
                            : null)) {
                URI alt = buildAlternateUriForPath("/sources");
                if (alt != null) {
                    ResponseEntity<String> r2 = restTemplate.exchange(alt, HttpMethod.POST, request, String.class);
                    return parseJson(r2 != null && r2.getBody() != null ? r2.getBody() : "");
                }
            }

            return parseJson(response != null && response.getBody() != null ? response.getBody() : "");
        } catch (URISyntaxException e) {
            log.error("Invalid Wowza URI", e);
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (HttpClientErrorException hcee) {
            if (hcee.getStatusCode() == HttpStatus.NOT_FOUND) {
                // If /sources is not supported, try fallback to incomingstreams
                try {
                    return postToIncomingStreams(body);
                } catch (Exception ex) {
                    log.error("Fallback to incomingstreams failed", ex);
                    throw new IllegalStateException("Unable to POST to incomingstreams", ex);
                }
            }
            log.error("Wowza client error", hcee);
            throw new IllegalStateException("Wowza client error", hcee);
        } catch (RestClientException e) {
            log.error("Unable to communicate with Wowza API", e);
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private JsonNode listSources() {
        try {
            URI uri = new URI(buildBaseUri() + "/sources");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
            if (StringUtils.hasText(properties.getUsername())) {
                headers.setBasicAuth(properties.getUsername(),
                        properties.getPassword() == null ? "" : properties.getPassword());
            }
            HttpEntity<Void> request = new HttpEntity<>(null, headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.GET, request, String.class);

            if (response != null && looksLikeHtml(response.getBody() == null ? "" : response.getBody(),
                    response.getHeaders().getContentType() != null ? response.getHeaders().getContentType().toString()
                            : null)) {
                URI alt = buildAlternateUriForPath("/sources");
                if (alt != null) {
                    ResponseEntity<String> r2 = restTemplate.exchange(alt, HttpMethod.GET, request, String.class);
                    return parseJson(r2 != null && r2.getBody() != null ? r2.getBody() : "");
                }
            }

            return parseJson(response != null && response.getBody() != null ? response.getBody() : "");
        } catch (URISyntaxException e) {
            log.error("Invalid Wowza URI", e);
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (RestClientException e) {
            log.error("Unable to communicate with Wowza API", e);
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private boolean looksLikeHtml(String body, String contentType) {
        if (contentType != null && contentType.toLowerCase().contains("html")) {
            return true;
        }
        if (body == null)
            return false;
        String snippet = body.length() > 200 ? body.substring(0, 200).toLowerCase() : body.toLowerCase();
        return snippet.contains("<!doctype html") || snippet.contains("<html") || snippet.contains("redirect to login");
    }

    private URI buildAlternateUriForPath(String pathSuffix) {
        try {
            String base = properties.getBaseUrl();
            if (!StringUtils.hasText(base)) {
                return null;
            }
            String altBase;
            if (base.contains(":8088")) {
                altBase = base.replace(":8088", ":8087");
            } else if (base.contains(":8087")) {
                altBase = base.replace(":8087", ":8088");
            } else {
                altBase = base;
            }

            String alt = String.format("%s/v2/servers/%s/vhosts/%s/applications/%s/instances/%s%s",
                    altBase,
                    properties.getServerName(),
                    properties.getVhostName(),
                    properties.getApplicationName(),
                    properties.getInstanceName(),
                    pathSuffix);
            return new URI(alt);
        } catch (URISyntaxException | IllegalArgumentException e) {
            return null;
        }
    }

    private JsonNode postToIncomingStreams(Map<String, Object> body) {
        try {
            // derive streamName and uri from original body
            String streamName = body.get("streamName") == null ? null : body.get("streamName").toString();
            String uriStr = null;
            Object conn = body.get("connection");
            if (conn instanceof Map) {
                Object u = ((Map<?, ?>) conn).get("uri");
                if (u != null)
                    uriStr = u.toString();
            }

            Map<String, Object> incoming = new HashMap<>();
            incoming.put("serverName", properties.getServerName());
            incoming.put("vhostName", properties.getVhostName());
            incoming.put("applicationName", properties.getApplicationName());
            incoming.put("instanceName", properties.getInstanceName());
            if (streamName != null)
                incoming.put("name", streamName);
            if (uriStr != null)
                incoming.put("sourceIp", uriStr);

            URI uri = new URI(buildBaseUri() + "/incomingstreams");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
            if (StringUtils.hasText(properties.getUsername())) {
                headers.setBasicAuth(properties.getUsername(),
                        properties.getPassword() == null ? "" : properties.getPassword());
            }
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(incoming, headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.POST, request, String.class);
            return parseJson(response != null && response.getBody() != null ? response.getBody() : "");
        } catch (URISyntaxException | RestClientException ex) {
            throw new IllegalStateException("Failed to POST to incomingstreams", ex);
        }
    }

    private Map<String, Object> postRecordingAction(Map<String, Object> body) {
        try {
            URI uri = new URI(buildBaseUri() + "/streamrecordings");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    uri,
                    HttpMethod.POST,
                    request,
                    new ParameterizedTypeReference<Map<String, Object>>() {
                    });
            return response.getBody();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (RestClientException e) {
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private JsonNode parseJson(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            return objectMapper.createObjectNode();
        }

        try {
            return objectMapper.readTree(responseBody);
        } catch (IOException e) {
            return objectMapper.createObjectNode().put("raw", responseBody);
        }
    }

    private boolean containsStreamName(JsonNode node, String streamName) {
        if (node == null || !StringUtils.hasText(streamName)) {
            return false;
        }

        JsonNode currentStreamName = node.get("streamName");
        if (currentStreamName != null && streamName.equals(currentStreamName.asText())) {
            return true;
        }

        if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsStreamName(child, streamName)) {
                    return true;
                }
            }
        }

        if (node.isObject()) {
            for (JsonNode child : node) {
                if (containsStreamName(child, streamName)) {
                    return true;
                }
            }
        }

        return false;
    }
}
