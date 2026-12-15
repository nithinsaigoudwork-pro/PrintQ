package com.printq.controller;

import com.printq.exception.ApiException;
import com.printq.storage.LocalStorageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/local-storage")
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "local")
public class LocalStorageController {

    private static final long MAX_BYTES = 25L * 1024 * 1024;
    private final LocalStorageService storageService;

    public LocalStorageController(LocalStorageService storageService) {
        this.storageService = storageService;
    }

    @PutMapping("/object")
    public ResponseEntity<Void> uploadObject(
            @RequestParam String key,
            @RequestParam long exp,
            @RequestParam String sig,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
            @RequestBody byte[] body) {
        if (!storageService.verifySignature("PUT", key, exp, sig)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_SIGNATURE", "Presigned upload URL expired or invalid");
        }
        if (body.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "File exceeds 25 MB limit");
        }
        storageService.putBytes(key, body, contentType);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/object")
    public ResponseEntity<byte[]> downloadObject(
            @RequestParam String key,
            @RequestParam long exp,
            @RequestParam String sig,
            @RequestParam(required = false, defaultValue = "print-ready.pdf") String filename) {
        if (!storageService.verifySignature("GET", key, exp, sig)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_SIGNATURE", "Presigned download URL expired or invalid");
        }
        byte[] data = storageService.readAllBytes(key);
        String safeFilename = filename.replace("\"", "");
        MediaType mediaType = detectMediaType(data);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safeFilename + "\"")
                .contentType(mediaType)
                .body(data);
    }

    private static MediaType detectMediaType(byte[] data) {
        if (data.length >= 5 && data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F') {
            return MediaType.APPLICATION_PDF;
        }
        if (data.length >= 3 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return MediaType.IMAGE_JPEG;
        }
        if (data.length >= 4 && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return MediaType.IMAGE_PNG;
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
