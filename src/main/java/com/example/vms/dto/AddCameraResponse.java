package com.example.vms.dto;

import com.fasterxml.jackson.databind.JsonNode;

public class AddCameraResponse {
    private final String streamName;
    private final String rtspUrl;
    private final String serverName;
    private final String vhostName;
    private final String applicationName;
    private final String instanceName;
    private final String sourceType;
    private final boolean verifiedInWowza;
    private final JsonNode wowzaResponse;
    private final JsonNode sourcesSnapshot;

    public AddCameraResponse(String streamName,
            String rtspUrl,
            String serverName,
            String vhostName,
            String applicationName,
            String instanceName,
            String sourceType,
            boolean verifiedInWowza,
            JsonNode wowzaResponse,
            JsonNode sourcesSnapshot) {
        this.streamName = streamName;
        this.rtspUrl = rtspUrl;
        this.serverName = serverName;
        this.vhostName = vhostName;
        this.applicationName = applicationName;
        this.instanceName = instanceName;
        this.sourceType = sourceType;
        this.verifiedInWowza = verifiedInWowza;
        this.wowzaResponse = wowzaResponse;
        this.sourcesSnapshot = sourcesSnapshot;
    }

    public String getStreamName() {
        return streamName;
    }

    public String getRtspUrl() {
        return rtspUrl;
    }

    public String getServerName() {
        return serverName;
    }

    public String getVhostName() {
        return vhostName;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public String getInstanceName() {
        return instanceName;
    }

    public String getSourceType() {
        return sourceType;
    }

    public boolean isVerifiedInWowza() {
        return verifiedInWowza;
    }

    public JsonNode getWowzaResponse() {
        return wowzaResponse;
    }

    public JsonNode getSourcesSnapshot() {
        return sourcesSnapshot;
    }
}