package com.example.chat.constants;

import java.util.Map;
import java.util.Set;

public final class StorageConstants {

    public static final String UPLOAD_ENABLED_PROPERTY = "${MEDIA_UPLOAD_ENABLED:true}";

    public static final String URL_PATH_SEPARATOR = "/";

    public static final String USER_AVATAR_DIRECTORY = "users/avatar";
    public static final String VERSIONED_AVATAR_DIRECTORY = USER_AVATAR_DIRECTORY + "/v2";
    public static final String SMALL_AVATAR_SUFFIX = ".small.png";
    public static final String PROFILE_AVATAR_SUFFIX = ".profile.png";
    public static final int SMALL_AVATAR_SIZE = 160;
    public static final int PROFILE_AVATAR_SIZE = 320;
    public static final long MAX_AVATAR_PIXELS = 16_000_000L;
    public static final String INVALID_AVATAR_IMAGE = "Avatar must be a readable image with at most 16 million pixels";
    public static final String OBJECT_KEY_FORMAT = "%s/%s/%s.%s";
    public static final String AVATAR_CACHE_CONTROL = "public, max-age=31536000, immutable";

    public static final String JPEG_CONTENT_TYPE = "image/jpeg";
    public static final String PNG_CONTENT_TYPE = "image/png";
    public static final String WEBP_CONTENT_TYPE = "image/webp";

    public static final String JPEG_EXTENSION = "jpg";
    public static final String PNG_EXTENSION = "png";
    public static final String WEBP_EXTENSION = "webp";

    public static final long MAX_AVATAR_SIZE_BYTES =
            5L * 1024L * 1024L;

    public static final Set<String> ALLOWED_AVATAR_CONTENT_TYPES = Set.of(
            JPEG_CONTENT_TYPE,
            PNG_CONTENT_TYPE,
            WEBP_CONTENT_TYPE
    );

    public static final Map<String, String> AVATAR_EXTENSIONS_BY_CONTENT_TYPE =
            Map.of(
                    JPEG_CONTENT_TYPE, JPEG_EXTENSION,
                    PNG_CONTENT_TYPE, PNG_EXTENSION,
                    WEBP_CONTENT_TYPE, WEBP_EXTENSION
            );

    private StorageConstants() {
    }
}
