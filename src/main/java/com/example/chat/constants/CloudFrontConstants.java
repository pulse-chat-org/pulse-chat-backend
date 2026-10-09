package com.example.chat.constants;

import java.util.regex.Pattern;

public final class CloudFrontConstants {
    public static final String ENABLED_PROPERTY = "${MEDIA_SIGNED_URLS_ENABLED:false}";
    public static final String KEY_ID_PROPERTY = "${MEDIA_SIGNED_URL_KEY_ID:}";
    public static final String KEY_FILE_PROPERTY = "${MEDIA_SIGNED_URL_PRIVATE_KEY_FILE:}";
    public static final String TTL_PROPERTY = "${MEDIA_SIGNED_URL_TTL_SECONDS:3600}";
    public static final long MINIMUM_TTL_SECONDS = 60;
    public static final long MAXIMUM_TTL_SECONDS = 86400;
    public static final String HTTPS_SCHEME = "https";
    public static final String BUNDLE_WILDCARD = "*";
    public static final String PARENT_PATH_SEGMENT = "..";
    public static final String AUTHORITY_SEPARATOR = "://";
    public static final Pattern OBJECT_KEY_PATTERN = Pattern.compile("[A-Za-z0-9/_.-]+");
    public static final String INVALID_CONFIGURATION = "Invalid CloudFront signing configuration";
    public static final String INVALID_PRIVATE_KEY = "CloudFront signing key is not readable or is not a valid RSA 2048 private key";
    public static final String INVALID_OBJECT_KEY = "Invalid media object key";
    public static final String RSA_ALGORITHM = "RSA";
    public static final int RSA_KEY_BITS = 2048;

    private CloudFrontConstants() {
    }
}
