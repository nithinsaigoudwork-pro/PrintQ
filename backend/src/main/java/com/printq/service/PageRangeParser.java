package com.printq.service;

import com.printq.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.BitSet;
import java.util.Locale;

@Component
public class PageRangeParser {

    /**
     * Parses a page range expression like "all", "1-3", or "1-3, 5, 8-10"
     * and returns the count of unique selected pages.
     */
    public int countSelectedPages(String pageRange, int totalPages) {
        if (totalPages < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_COUNT", "Document has no pages");
        }
        if (pageRange == null || pageRange.isBlank() || pageRange.trim().equalsIgnoreCase("all")) {
            return totalPages;
        }

        String normalized = pageRange.trim().toLowerCase(Locale.ROOT);
        String[] parts = normalized.split(",");
        BitSet selected = new BitSet(totalPages + 1);

        for (String rawPart : parts) {
            String part = rawPart.trim();
            if (part.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE",
                        "Invalid page range syntax: " + pageRange);
            }
            int dashIdx = part.indexOf('-');
            if (dashIdx < 0) {
                int page = parsePositiveInt(part, pageRange);
                validateBounds(page, totalPages, pageRange);
                selected.set(page);
            } else {
                String startStr = part.substring(0, dashIdx).trim();
                String endStr = part.substring(dashIdx + 1).trim();
                if (startStr.isEmpty() || endStr.isEmpty() || endStr.contains("-")) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE",
                            "Invalid page range segment: " + part);
                }
                int start = parsePositiveInt(startStr, pageRange);
                int end = parsePositiveInt(endStr, pageRange);
                if (start > end) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE",
                            "Page range start cannot exceed end: " + part);
                }
                validateBounds(start, totalPages, pageRange);
                validateBounds(end, totalPages, pageRange);
                selected.set(start, end + 1);
            }
        }

        int count = selected.cardinality();
        if (count < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE", "No pages selected");
        }
        return count;
    }

    private static int parsePositiveInt(String val, String fullExpr) {
        try {
            int n = Integer.parseInt(val);
            if (n < 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE",
                        "Page numbers must be >= 1: " + fullExpr);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_RANGE",
                    "Invalid page number in range: " + fullExpr);
        }
    }

    private static void validateBounds(int page, int totalPages, String fullExpr) {
        if (page > totalPages) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PAGE_OUT_OF_RANGE",
                    "Page " + page + " exceeds document page count (" + totalPages + ") in: " + fullExpr);
        }
    }
}
