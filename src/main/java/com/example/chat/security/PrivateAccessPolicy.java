package com.example.chat.security;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.chat.constants.PrivateAccessConstants;

@Component
public class PrivateAccessPolicy {
    private final boolean enabled;
    private final Set<String> allowedUids;

    public PrivateAccessPolicy(
            @Value(PrivateAccessConstants.ENABLED_PROPERTY) boolean enabled,
            @Value(PrivateAccessConstants.ALLOWED_UIDS_PROPERTY) String allowedUids) {
        this.enabled = enabled;
        this.allowedUids = Arrays.stream(allowedUids.split(PrivateAccessConstants.UID_SEPARATOR))
                .map(String::trim)
                .filter(uid -> !uid.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean allows(String firebaseUid) {
        return !enabled || allowedUids.contains(firebaseUid);
    }
}
