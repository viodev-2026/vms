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
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.core.ParameterizedTypeReference;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;

@Service
public class WowzaRecordingService {
    private static final Logger log = LoggerFactory.getLogger(WowzaRecordingService.class);
    private static final long AUTO_STOP_SECONDS = 60;

    private final WowzaProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService autoStopScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "wowza-recording-auto-stop");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, ScheduledFuture<?>> autoStopTasks = new ConcurrentHashMap<>();

    public WowzaRecordingService(WowzaProperties properties) {
        this.properties = properties;
        this.restTemplate = new RestTemplate(buildRequestFactory());
        this.objectMapper = new ObjectMapper();
    }

    @PreDestroy
    void shutdownScheduler() {
        autoStopScheduler.shutdownNow();
    }

    private static SimpleClientHttpRequestFactory buildRequestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setRequestProperty("Connection", "close");
            }
        };
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(20000);
        return factory;
    }

    public String buildBaseUri() {
        return String.format("%s/v2/servers/%s/vhosts/%s/applications/%s/instances/%s",
                properties.getBaseUrl(),
                properties.getServerName(),
                properties.getVhostName(),
                properties.getApplicationName(),
                properties.getInstanceName());
    }

    private String buildApplicationUri() {
        return String.format("%s/v2/servers/%s/vhosts/%s/applications/%s",
                properties.getBaseUrl(),
                properties.getServerName(),
                properties.getVhostName(),
                properties.getApplicationName());
    }

    public Map<String, Object> enableRecording(String streamName, String fileName) {
        if (!StringUtils.hasText(fileName)) {
            fileName = streamName;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("recorderName", streamName);
        body.put("serverName", properties.getServerName());
        body.put("applicationName", properties.getApplicationName());
        body.put("instanceName", properties.getInstanceName());
        body.put("fileFormat", properties.getRecordingFormat());
        body.put("baseFile", fileName);
        body.put("outputPath", properties.getRecordPath());
        body.put("segmentationType", "None");
        body.put("startOnKeyFrame", true);

        Map<String, Object> result = createStreamRecorder(streamName, body);
        scheduleAutoStop(streamName);
        return result;
    }

    public Map<String, Object> disableRecording(String streamName) {
        cancelAutoStop(streamName);
        return stopStreamRecorder(streamName);
    }

    private void scheduleAutoStop(String streamName) {
        cancelAutoStop(streamName);
        ScheduledFuture<?> task = autoStopScheduler.schedule(() -> {
            try {
                stopStreamRecorder(streamName);
                log.info("Auto-stopped recording for {} after {}s", streamName, AUTO_STOP_SECONDS);
            } catch (Exception e) {
                log.error("Auto-stop recording failed for {}", streamName, e);
            } finally {
                autoStopTasks.remove(streamName);
            }
        }, AUTO_STOP_SECONDS, TimeUnit.SECONDS);
        autoStopTasks.put(streamName, task);
    }

    private void cancelAutoStop(String streamName) {
        ScheduledFuture<?> existing = autoStopTasks.remove(streamName);
        if (existing != null) {
            existing.cancel(false);
        }
    }

    public AddCameraResponse addRtspCamera(String streamName, String rtspUrl) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", streamName);
        body.put("serverName", properties.getServerName());
        body.put("uri", rtspUrl);
        JsonNode wowzaResponse;
        JsonNode sourcesSnapshot;
        boolean verified = false;

        try {
            wowzaResponse = createStreamFile(body);
            sourcesSnapshot = listStreamFiles();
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
        return listStreamFiles();
    }

    private JsonNode createStreamFile(Map<String, Object> body) {
        try {
            URI uri = new URI(buildApplicationUri() + "/streamfiles");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
            if (StringUtils.hasText(properties.getUsername())) {
                headers.setBasicAuth(properties.getUsername(),
                        properties.getPassword() == null ? "" : properties.getPassword());
            }
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.POST, request, String.class);
            return parseJson(response != null && response.getBody() != null ? response.getBody() : "");
        } catch (URISyntaxException e) {
            log.error("Invalid Wowza URI", e);
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (HttpClientErrorException hcee) {
            log.error("Wowza client error", hcee);
            throw new IllegalStateException("Wowza client error", hcee);
        } catch (RestClientException e) {
            log.error("Unable to communicate with Wowza API", e);
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private JsonNode listStreamFiles() {
        try {
            URI uri = new URI(buildApplicationUri() + "/streamfiles");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
            if (StringUtils.hasText(properties.getUsername())) {
                headers.setBasicAuth(properties.getUsername(),
                        properties.getPassword() == null ? "" : properties.getPassword());
            }
            HttpEntity<Void> request = new HttpEntity<>(null, headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.GET, request, String.class);
            return parseJson(response != null && response.getBody() != null ? response.getBody() : "");
        } catch (URISyntaxException e) {
            log.error("Invalid Wowza URI", e);
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (RestClientException e) {
            log.error("Unable to communicate with Wowza API", e);
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private Map<String, Object> createStreamRecorder(String streamName, Map<String, Object> body) {
        try {
            URI uri = new URI(buildBaseUri() + "/streamrecorders/" + streamName);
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

    private Map<String, Object> stopStreamRecorder(String streamName) {
        try {
            URI uri = new URI(buildBaseUri() + "/streamrecorders/" + streamName + "/actions/stopRecording");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Void> request = new HttpEntity<>(null, headers);

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    uri,
                    HttpMethod.PUT,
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
        JsonNode currentName = node.get("name");
        if (currentName != null && streamName.equals(currentName.asText())) {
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
