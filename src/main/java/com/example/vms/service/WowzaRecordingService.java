package com.example.vms.service;

import com.example.vms.config.WowzaProperties;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;

@Service
public class WowzaRecordingService {
    private final WowzaProperties properties;
    private final RestTemplate restTemplate;

    public WowzaRecordingService(WowzaProperties properties) {
        this.properties = properties;
        this.restTemplate = new RestTemplate();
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
                "format", properties.getRecordingFormat()
        ));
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

    public Map<String, Object> addRtspCamera(String streamName, String rtspUrl) {
        Map<String, Object> body = new HashMap<>();
        body.put("serverName", properties.getServerName());
        body.put("vhostName", properties.getVhostName());
        body.put("applicationName", properties.getApplicationName());
        body.put("instanceName", properties.getInstanceName());
        body.put("sourceType", "rtsp");
        body.put("streamName", streamName);
        body.put("connection", Map.of(
                "uri", rtspUrl
        ));

        return postSourceConnection(body);
    }

    private Map<String, Object> postSourceConnection(Map<String, Object> body) {
        try {
            URI uri = new URI(buildBaseUri() + "/sources");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.exchange(uri, HttpMethod.POST, request, Map.class);
            return response.getBody();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (RestClientException e) {
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }

    private Map<String, Object> postRecordingAction(Map<String, Object> body) {
        try {
            URI uri = new URI(buildBaseUri() + "/streamrecordings");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.exchange(uri, HttpMethod.POST, request, Map.class);
            return response.getBody();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Invalid Wowza URI", e);
        } catch (RestClientException e) {
            throw new IllegalStateException("Unable to communicate with Wowza API", e);
        }
    }
}
