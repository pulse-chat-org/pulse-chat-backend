package com.example.chat.service;

import com.example.chat.config.S3Properties;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.StorageConstants;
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
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.coobird.thumbnailator.Thumbnails;
import java.util.UUID;

@Service
public class S3StorageService {

    private final S3Client s3Client;
    private final S3Properties properties;

    public S3StorageService(
            S3Client s3Client,
            S3Properties properties
    ) {
        this.s3Client = s3Client;
        this.properties = properties;
    }

    public String uploadUserAvatar(
            UUID userId,
            MultipartFile avatar
    ) {
        validateAvatar(avatar);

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

        List<String> attemptedKeys = new ArrayList<>();
        try {
            byte[] original = avatar.getBytes();
            validateImageDimensions(original);
            BufferedImage profile = Thumbnails.of(new ByteArrayInputStream(original))
                    .size(StorageConstants.PROFILE_AVATAR_SIZE, StorageConstants.PROFILE_AVATAR_SIZE)
                    .useExifOrientation(true).asBufferedImage();
            byte[] profileBytes = encodeThumbnail(profile, StorageConstants.PROFILE_AVATAR_SIZE);
            byte[] smallBytes = encodeThumbnail(profile, StorageConstants.SMALL_AVATAR_SIZE);
            putAvatar(objectKey, contentType, original, attemptedKeys);
            putAvatar(objectKey + StorageConstants.PROFILE_AVATAR_SUFFIX,
                    StorageConstants.PNG_CONTENT_TYPE, profileBytes, attemptedKeys);
            putAvatar(objectKey + StorageConstants.SMALL_AVATAR_SUFFIX,
                    StorageConstants.PNG_CONTENT_TYPE, smallBytes, attemptedKeys);
            return objectKey;
        } catch (IOException | SdkException exception) {
            for (String key : attemptedKeys) {
                try {
                    deleteObject(key);
                } catch (SdkException cleanupFailure) {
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

        SdkException failure = null;
        List<String> keys = new ArrayList<>(List.of(objectKey));
        if (objectKey.startsWith(StorageConstants.VERSIONED_AVATAR_DIRECTORY + StorageConstants.URL_PATH_SEPARATOR)) {
            keys.add(objectKey + StorageConstants.SMALL_AVATAR_SUFFIX);
            keys.add(objectKey + StorageConstants.PROFILE_AVATAR_SUFFIX);
        }
        for (String key : keys) {
            try {
                deleteObject(key);
            } catch (SdkException exception) {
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
    }

    private void putAvatar(String key, String contentType, byte[] bytes, List<String> attemptedKeys) {
        attemptedKeys.add(key);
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
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }

        String baseUrl = properties.cdnBaseUrl();
        String separator = baseUrl.endsWith(
                StorageConstants.URL_PATH_SEPARATOR
        ) ? "" : StorageConstants.URL_PATH_SEPARATOR;

        return baseUrl + separator + objectKey;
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
