package com.printq.storage;

import java.util.Map;

public interface StorageService {

    record PresignedUpload(String objectKey, String uploadUrl, Map<String, String> headers) {}

    PresignedUpload createPresignedUpload(String objectKey, String contentType, long contentLength);

    String createPresignedDownloadUrl(String objectKey, String downloadFilename);

    long getObjectSize(String objectKey);

    byte[] readLeadingBytes(String objectKey, int maxBytes);

    byte[] readAllBytes(String objectKey);

    void putBytes(String objectKey, byte[] data, String contentType);

    void deleteObject(String objectKey);
}
