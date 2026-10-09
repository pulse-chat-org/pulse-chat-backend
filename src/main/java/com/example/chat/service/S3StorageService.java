package com.example.chat.service;

import com.example.chat.config.S3Properties;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.StorageConstants;
import com.example.chat.constants.StorageQuotaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.coobird.thumbnailator.Thumbnails;
import java.util.UUID;

@Service
public class S3StorageService {

    private static final Logger LOGGER = LoggerFactory.getLogger(S3StorageService.class);

    private final S3Client s3Client;
    private final S3Properties properties;
    private final CloudFrontUrlService downloadUrls;
    private final boolean uploadEnabled;
    private final UploadQuotaService uploadQuotaService;
    private final UploadRateLimitService uploadRateLimit;
    private final MediaStorageQuotaService storageQuota;

    public S3StorageService(
            S3Client s3Client,
            S3Properties properties,
            CloudFrontUrlService downloadUrls,
            UploadQuotaService uploadQuotaService,
            UploadRateLimitService uploadRateLimit,
            MediaStorageQuotaService storageQuota,
            @Value(StorageConstants.UPLOAD_ENABLED_PROPERTY) boolean uploadEnabled
    ) {
        this.s3Client = s3Client;
        this.properties = properties;
        this.downloadUrls = downloadUrls;
        this.uploadQuotaService = uploadQuotaService;
        this.uploadRateLimit = uploadRateLimit;
        this.storageQuota = storageQuota;
        this.uploadEnabled = uploadEnabled;
    }

    public String uploadUserAvatar(
            UUID userId,
            MultipartFile avatar
    ) {
        if (!uploadEnabled) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    ErrorMessageConstants.MEDIA_UPLOAD_DISABLED
            );
        }
        uploadRateLimit.reserve(userId);
        validateAvatar(avatar);
        uploadQuotaService.reserve(userId);

        String contentType = avatar.getContentType();
        String extension =
                StorageConstants.AVATAR_EXTENSIONS_BY_CONTENT_TYPE.get(
                        contentType
                );

        String objectKey = StorageConstants.OBJECT_KEY_FORMAT.formatted(
                StorageConstants.VERSIONED_AVATAR_DIRECTORY,
                userId,
                UUID.randomUUID(),
                extension
        );

        byte[] original;
        byte[] profileBytes;
        byte[] smallBytes;
        try {
            original = avatar.getBytes();
            validateImageDimensions(original);
            BufferedImage profile = Thumbnails.of(new ByteArrayInputStream(original))
                    .size(StorageConstants.PROFILE_AVATAR_SIZE, StorageConstants.PROFILE_AVATAR_SIZE)
                    .useExifOrientation(true).asBufferedImage();
            profileBytes = encodeThumbnail(profile, StorageConstants.PROFILE_AVATAR_SIZE);
            smallBytes = encodeThumbnail(profile, StorageConstants.SMALL_AVATAR_SIZE);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    ErrorMessageConstants.AVATAR_UPLOAD_FAILED, exception);
        }

        storageQuota.reserve(userId, objectKey, Map.of(
                objectKey, (long) original.length,
                objectKey + StorageConstants.PROFILE_AVATAR_SUFFIX, (long) profileBytes.length,
                objectKey + StorageConstants.SMALL_AVATAR_SUFFIX, (long) smallBytes.length));
        boolean writesFinished = false;
        try {
            putAvatar(objectKey, contentType, original);
            putAvatar(objectKey + StorageConstants.PROFILE_AVATAR_SUFFIX,
                    StorageConstants.PNG_CONTENT_TYPE, profileBytes);
            putAvatar(objectKey + StorageConstants.SMALL_AVATAR_SUFFIX,
                    StorageConstants.PNG_CONTENT_TYPE, smallBytes);
            writesFinished = true;
            storageQuota.uploaded(objectKey);
            return objectKey;
        } catch (RuntimeException exception) {
            if (storageQuota.isEnabled() && !writesFinished && exception instanceof SdkException) {
                LOGGER.warn(StorageQuotaConstants.UPLOAD_UNCERTAIN);
            } else {
                try {
                    delete(objectKey);
                } catch (RuntimeException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                }
            }
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    ErrorMessageConstants.AVATAR_UPLOAD_FAILED,
                    exception
            );
        }
    }

    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        if (!storageQuota.queueDelete(objectKey)) {
            return;
        }

        RuntimeException failure = null;
        List<String> keys = new ArrayList<>(List.of(objectKey));
        if (objectKey.startsWith(StorageConstants.VERSIONED_AVATAR_DIRECTORY + StorageConstants.URL_PATH_SEPARATOR)) {
            keys.add(objectKey + StorageConstants.SMALL_AVATAR_SUFFIX);
            keys.add(objectKey + StorageConstants.PROFILE_AVATAR_SUFFIX);
        }
        for (String key : keys) {
            try {
                deleteObject(key);
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    ErrorMessageConstants.AVATAR_DELETE_FAILED,
                    failure
            );
        }
    }

    private void deleteObject(String key) {
        s3Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(properties.bucket()).key(key).build());
        storageQuota.deleted(key);
    }

    public void activateAvatar(String objectKey) {
        storageQuota.activate(objectKey);
    }

    public void retireAvatar(String objectKey) {
        storageQuota.retire(objectKey);
    }

    private void putAvatar(String key, String contentType, byte[] bytes) {
        s3Client.putObject(PutObjectRequest.builder().bucket(properties.bucket()).key(key)
                .contentType(contentType).cacheControl(StorageConstants.AVATAR_CACHE_CONTROL)
                .contentLength((long) bytes.length).build(), RequestBody.fromBytes(bytes));
    }

    private byte[] encodeThumbnail(BufferedImage image, int size) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thumbnails.of(image).size(size, size).outputFormat(StorageConstants.PNG_EXTENSION).toOutputStream(output);
        return output.toByteArray();
    }

    private void validateImageDimensions(byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, StorageConstants.INVALID_AVATAR_IMAGE);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > StorageConstants.MAX_AVATAR_PIXELS) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, StorageConstants.INVALID_AVATAR_IMAGE);
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, StorageConstants.INVALID_AVATAR_IMAGE, exception);
        }
    }

    public String createDownloadUrl(String objectKey) {
        return downloadUrls.createDownloadUrl(objectKey);
    }

    private void validateAvatar(MultipartFile avatar) {
        if (avatar == null || avatar.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    ErrorMessageConstants.AVATAR_EMPTY
            );
        }

        if (avatar.getSize() >
                StorageConstants.MAX_AVATAR_SIZE_BYTES) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    ErrorMessageConstants.AVATAR_TOO_LARGE
            );
        }

        String contentType = avatar.getContentType();

        if (contentType == null ||
                !StorageConstants.ALLOWED_AVATAR_CONTENT_TYPES.contains(
                        contentType
                )) {
            throw new ResponseStatusException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    ErrorMessageConstants.AVATAR_TYPE_UNSUPPORTED
            );
        }
    }
}
