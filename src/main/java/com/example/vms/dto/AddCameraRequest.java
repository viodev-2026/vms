package com.example.vms.dto;

import jakarta.validation.constraints.NotBlank;

public class AddCameraRequest {
    @NotBlank
    private String streamName;

    @NotBlank
    private String rtspUrl;

    public String getStreamName() {
        return streamName;
    }

    public void setStreamName(String streamName) {
        this.streamName = streamName;
    }

    public String getRtspUrl() {
        return rtspUrl;
    }

    public void setRtspUrl(String rtspUrl) {
        this.rtspUrl = rtspUrl;
    }
}
