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
                StorageConstants.USER_AVATAR_DIRECTORY,
                userId,
                UUID.randomUUID(),
                extension
        );

        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .contentType(contentType)
                .contentLength(avatar.getSize())
                .build();

        try (InputStream inputStream = avatar.getInputStream()) {
            s3Client.putObject(
                    request,
                    RequestBody.fromInputStream(
                            inputStream,
                            avatar.getSize()
                    )
            );

            return objectKey;
        } catch (IOException | SdkException exception) {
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

        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(properties.bucket())
                .key(objectKey)
                .build();

        try {
            s3Client.deleteObject(request);
        } catch (SdkException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    ErrorMessageConstants.AVATAR_DELETE_FAILED,
                    exception
            );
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
