package com.example.vms.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.vms.dto.AddCameraRequest;
import com.example.vms.dto.AddCameraResponse;
import com.example.vms.dto.RecordingRequest;
import com.example.vms.service.WowzaRecordingService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/recording")
@Validated
public class WowzaRecordingController {

    private final WowzaRecordingService recordingService;

    public WowzaRecordingController(WowzaRecordingService recordingService) {
        this.recordingService = recordingService;
    }

    @PostMapping("/toggle")
    public ResponseEntity<Map<String, Object>> toggleRecording(@Valid @RequestBody RecordingRequest request) {
        Map<String, Object> result;
        if (Boolean.TRUE.equals(request.getEnableRecording())) {
            result = recordingService.enableRecording(request.getStreamName(), request.getFileName());
        } else {
            result = recordingService.disableRecording(request.getStreamName());
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/add-camera")
    public ResponseEntity<AddCameraResponse> addCamera(@Valid @RequestBody AddCameraRequest request) {
        AddCameraResponse result = recordingService.addRtspCamera(request.getStreamName(), request.getRtspUrl());
        return ResponseEntity.ok(result);
    }

    @GetMapping("/cameras")
    public ResponseEntity<Object> listCameras() {
        return ResponseEntity.ok(recordingService.listCameras());
    }
}
