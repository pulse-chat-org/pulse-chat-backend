package com.example.chat.service;

import com.example.chat.config.S3Properties;
import com.example.chat.constants.CloudFrontConstants;
import com.example.chat.constants.StorageConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.cloudfront.CloudFrontUtilities;
import software.amazon.awssdk.services.cloudfront.model.CannedSignerRequest;

import java.net.URI;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.interfaces.RSAKey;
import java.time.Instant;

@Service
public class CloudFrontUrlService {
    private final boolean enabled;
    private final String baseUrl;
    private final String keyId;
    private final long ttlSeconds;
    private final PrivateKey privateKey;
    private final CloudFrontUtilities utilities = CloudFrontUtilities.create();

    public CloudFrontUrlService(
            S3Properties properties,
            @Value(CloudFrontConstants.ENABLED_PROPERTY) boolean enabled,
            @Value(CloudFrontConstants.KEY_ID_PROPERTY) String keyId,
            @Value(CloudFrontConstants.KEY_FILE_PROPERTY) String keyFile,
            @Value(CloudFrontConstants.TTL_PROPERTY) long ttlSeconds
    ) {
        String configuredBase = properties.cdnBaseUrl().strip();
        this.baseUrl = configuredBase.endsWith(StorageConstants.URL_PATH_SEPARATOR)
                ? configuredBase : configuredBase + StorageConstants.URL_PATH_SEPARATOR;
        this.enabled = enabled;
        this.keyId = keyId.strip();
        this.ttlSeconds = ttlSeconds;
        this.privateKey = enabled ? loadKey(keyFile) : null;
    }

    private PrivateKey loadKey(String keyFile) {
        URI base = URI.create(baseUrl);
        if (keyId.isBlank() || keyFile.isBlank()
                || ttlSeconds < CloudFrontConstants.MINIMUM_TTL_SECONDS
                || ttlSeconds > CloudFrontConstants.MAXIMUM_TTL_SECONDS
                || !CloudFrontConstants.HTTPS_SCHEME.equals(base.getScheme())
                || base.getHost() == null || base.getUserInfo() != null
                || base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalArgumentException(CloudFrontConstants.INVALID_CONFIGURATION);
        }
        try {
            PrivateKey key = CannedSignerRequest.builder()
                    .resourceUrl(baseUrl)
                    .keyPairId(keyId)
                    .expirationDate(Instant.now().plusSeconds(ttlSeconds))
                    .privateKey(Path.of(keyFile))
                    .build().privateKey();
            if (!CloudFrontConstants.RSA_ALGORITHM.equals(key.getAlgorithm())
                    || !(key instanceof RSAKey rsa)
                    || rsa.getModulus().bitLength() != CloudFrontConstants.RSA_KEY_BITS) {
                throw new IllegalArgumentException(CloudFrontConstants.INVALID_PRIVATE_KEY);
            }
            return key;
        } catch (Exception exception) {
            throw new IllegalArgumentException(CloudFrontConstants.INVALID_PRIVATE_KEY);
        }
    }

    public String createDownloadUrl(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        String resourceUrl = baseUrl + objectKey;
        if (!enabled) {
            return resourceUrl;
        }
        if (!CloudFrontConstants.OBJECT_KEY_PATTERN.matcher(objectKey).matches()
                || objectKey.startsWith(StorageConstants.URL_PATH_SEPARATOR)
                || objectKey.contains(CloudFrontConstants.PARENT_PATH_SEGMENT)) {
            throw new IllegalArgumentException(CloudFrontConstants.INVALID_OBJECT_KEY);
        }
        Instant expiration = Instant.now().plusSeconds(ttlSeconds);
        if (objectKey.startsWith(StorageConstants.VERSIONED_AVATAR_DIRECTORY
                + StorageConstants.URL_PATH_SEPARATOR)) {
            // The mobile thumbnail paths share one immutable avatar bundle prefix.
            return utilities.getSignedUrlWithCustomPolicy(request -> request
                    .resourceUrl(resourceUrl)
                    .resourceUrlPattern(resourceUrl + CloudFrontConstants.BUNDLE_WILDCARD)
                    .keyPairId(keyId)
                    .privateKey(privateKey)
                    .expirationDate(expiration)).url();
        }
        return utilities.getSignedUrlWithCannedPolicy(request -> request
                .resourceUrl(resourceUrl)
                .keyPairId(keyId)
                .privateKey(privateKey)
                .expirationDate(expiration)).url();
    }

    public String refreshDownloadUrl(String url) {
        if (!enabled || url == null || url.isBlank()) {
            return url;
        }
        URI resource;
        try {
            resource = URI.create(url);
        } catch (IllegalArgumentException exception) {
            return null;
        }
        String canonicalUrl = resource.getScheme() + CloudFrontConstants.AUTHORITY_SEPARATOR + resource.getRawAuthority()
                + resource.getRawPath();
        if (!canonicalUrl.startsWith(baseUrl)) {
            return null;
        }
        return createDownloadUrl(canonicalUrl.substring(baseUrl.length()));
    }
}
