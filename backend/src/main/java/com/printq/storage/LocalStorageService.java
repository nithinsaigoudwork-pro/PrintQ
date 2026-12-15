package com.printq.storage;

import com.printq.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

/**
 * Local filesystem S3-compatible presigned storage for dev/test without Docker/MinIO.
 */
@Service
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "local")
public class LocalStorageService implements StorageService {

    private final Path rootDir;
    private final byte[] signingKey;
    private final long presignTtlSeconds;

    public LocalStorageService(
            @Value("${app.storage.local-dir:../.printq-local-storage/objects}") String localDir,
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.storage.presign-ttl-seconds:300}") long presignTtlSeconds) throws IOException {
        this.rootDir = Path.of(localDir).toAbsolutePath().normalize();
        Files.createDirectories(this.rootDir);
        this.signingKey = secret.getBytes(StandardCharsets.UTF_8);
        this.presignTtlSeconds = presignTtlSeconds;
    }

    @Override
    public PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength) {
        long exp = Instant.now().getEpochSecond() + presignTtlSeconds;
        String sig = sign("PUT", objectKey, exp);
        String url = "/api/public/local-storage/object?key=" + encode(objectKey) + "&exp=" + exp + "&sig=" + sig;
        return new PresignedUpload(objectKey, url, Map.of("Content-Type", contentType));
    }

    @Override
    public String createPresignedDownloadUrl(String objectKey, String downloadFilename) {
        long exp = Instant.now().getEpochSecond() + presignTtlSeconds;
        String sig = sign("GET", objectKey, exp);
        return "/api/public/local-storage/object?key=" + encode(objectKey)
                + "&exp=" + exp + "&sig=" + sig
                + "&filename=" + encode(downloadFilename);
    }

    public boolean verifySignature(String method, String objectKey, long exp, String sig) {
        if (Instant.now().getEpochSecond() > exp || sig == null) {
            return false;
        }
        String expected = sign(method, objectKey, exp);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public long getObjectSize(String objectKey) {
        Path path = resolveSafe(objectKey);
        if (!Files.exists(path)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        }
        try {
            return Files.size(path);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Unable to inspect file");
        }
    }

    @Override
    public byte[] readLeadingBytes(String objectKey, int maxBytes) {
        Path path = resolveSafe(objectKey);
        if (!Files.exists(path)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        }
        try (InputStream in = Files.newInputStream(path)) {
            return in.readNBytes(maxBytes);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Unable to read file");
        }
    }

    @Override
    public byte[] readAllBytes(String objectKey) {
        Path path = resolveSafe(objectKey);
        if (!Files.exists(path)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Uploaded file not found");
        }
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Unable to read file");
        }
    }

    @Override
    public void putBytes(String objectKey, byte[] data, String contentType) {
        Path path = resolveSafe(objectKey);
        try {
            Files.createDirectories(path.getParent());
            Files.write(path, data);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Unable to store file");
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) return;
        try {
            Files.deleteIfExists(resolveSafe(objectKey));
        } catch (IOException ignored) {
        }
    }

    private Path resolveSafe(String objectKey) {
        Path resolved = rootDir.resolve(objectKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_KEY", "Invalid storage key");
        }
        return resolved;
    }

    private String sign(String method, String objectKey, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey, "HmacSHA256"));
            byte[] out = mac.doFinal((method + "|" + objectKey + "|" + exp).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(out);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC failure", e);
        }
    }

    private static String encode(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }
}
