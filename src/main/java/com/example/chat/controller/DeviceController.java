package com.example.chat.controller;

import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.DeviceRegisterRequest;
import com.example.chat.dto.DeviceResponse;
import com.example.chat.service.DeviceService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @PostMapping
    public ResponseEntity<DeviceResponse> register(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @Valid @RequestBody DeviceRegisterRequest request
    ) {
        return ResponseEntity.ok(deviceService.register(firebaseUid, request));
    }

    @DeleteMapping("/{deviceId}")
    public ResponseEntity<Void> unregister(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID deviceId
    ) {
        deviceService.unregister(firebaseUid, deviceId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{appInstanceId}/presence")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void touchPresence(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable String appInstanceId
    ) {
        deviceService.touchPresence(firebaseUid, appInstanceId);
    }
}
