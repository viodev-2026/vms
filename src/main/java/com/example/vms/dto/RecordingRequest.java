package com.example.vms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class RecordingRequest {
    @NotBlank
    private String streamName;

    @NotNull
    private Boolean enableRecording;

    private String fileName;

    public String getStreamName() {
        return streamName;
    }

    public void setStreamName(String streamName) {
        this.streamName = streamName;
    }

    public Boolean getEnableRecording() {
        return enableRecording;
    }

    public void setEnableRecording(Boolean enableRecording) {
        this.enableRecording = enableRecording;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }
}
