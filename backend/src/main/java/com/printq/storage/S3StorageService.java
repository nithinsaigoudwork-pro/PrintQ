package com.printq.storage;

import com.printq.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "s3", matchIfMissing = true)
public class S3StorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;
    private final Duration presignTtl;

    public S3StorageService(
            @Value("${app.storage.endpoint}") String endpoint,
            @Value("${app.storage.region}") String region,
            @Value("${app.storage.bucket}") String bucket,
            @Value("${app.storage.access-key}") String accessKey,
            @Value("${app.storage.secret-key}") String secretKey,
            @Value("${app.storage.presign-ttl-seconds:300}") long presignTtlSeconds) {
        this.bucket = bucket;
        this.presignTtl = Duration.ofSeconds(presignTtlSeconds);

        var creds = StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        URI endpointUri = URI.create(endpoint);
        Region awsRegion = Region.of(region);

        S3Configuration s3Config = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .chunkedEncodingEnabled(false)
                .build();

        this.s3Client = S3Client.builder()
                .endpointOverride(endpointUri)
                .region(awsRegion)
                .credentialsProvider(creds)
                .serviceConfiguration(s3Config)
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();

        this.s3Presigner = S3Presigner.builder()
                .endpointOverride(endpointUri)
                .region(awsRegion)
                .credentialsProvider(creds)
                .serviceConfiguration(s3Config)
                .build();

        log.info("S3StorageService initialized: endpoint={}, region={}, bucket={}", endpoint, region, bucket);
    }

    @Override
    public PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength) {
        try {
            PutObjectRequest putReq = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .contentType(contentType)
                    .build();

            PutObjectPresignRequest presignReq = PutObjectPresignRequest.builder()
                    .signatureDuration(presignTtl)
                    .putObjectRequest(putReq)
                    .build();

            String url = s3Presigner.presignPutObject(presignReq).url().toString();
            return new PresignedUpload(objectKey, url, Map.of("Content-Type", contentType));
        } catch (SdkException ex) {
            log.error("Failed to presign upload for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage presign failed: " + ex.getMessage());
        }
    }

    @Override
    public String createPresignedDownloadUrl(String objectKey, String downloadFilename) {
        try {
            GetObjectRequest getReq = GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .responseContentDisposition("inline; filename=\"" + downloadFilename.replace("\"", "") + "\"")
                    .build();

            GetObjectPresignRequest presignReq = GetObjectPresignRequest.builder()
                    .signatureDuration(presignTtl)
                    .getObjectRequest(getReq)
                    .build();

            return s3Presigner.presignGetObject(presignReq).url().toString();
        } catch (SdkException ex) {
            log.error("Failed to presign download for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage download URL failed: " + ex.getMessage());
        }
    }

    @Override
    public long getObjectSize(String objectKey) {
        try {
            HeadObjectResponse head = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .build());
            return head.contentLength();
        } catch (NoSuchKeyException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        } catch (SdkException ex) {
            log.error("S3 headObject failed for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage inspection failed: " + ex.getMessage());
        }
    }

    @Override
    public byte[] readLeadingBytes(String objectKey, int maxBytes) {
        try {
            GetObjectRequest req = GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .range("bytes=0-" + (maxBytes - 1))
                    .build();
            ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(req);
            return bytes.asByteArray();
        } catch (NoSuchKeyException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        } catch (SdkException ex) {
            log.error("S3 readLeadingBytes failed for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage read failed: " + ex.getMessage());
        }
    }

    @Override
    public byte[] readAllBytes(String objectKey) {
        try {
            GetObjectRequest req = GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .build();
            return s3Client.getObjectAsBytes(req).asByteArray();
        } catch (NoSuchKeyException ex) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        } catch (SdkException ex) {
            log.error("S3 readAllBytes failed for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage read failed: " + ex.getMessage());
        }
    }

    @Override
    public void putBytes(String objectKey, byte[] data, String contentType) {
        try {
            PutObjectRequest req = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .contentType(contentType)
                    .contentLength((long) data.length)
                    .build();
            s3Client.putObject(req, RequestBody.fromBytes(data));
        } catch (SdkException ex) {
            log.error("S3 putBytes failed for key={}: {}", objectKey, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR",
                    "Storage upload failed: " + ex.getMessage());
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) return;
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .build());
        } catch (SdkException ex) {
            log.warn("S3 deleteObject failed for key={}: {}", objectKey, ex.getMessage());
        }
    }
}
