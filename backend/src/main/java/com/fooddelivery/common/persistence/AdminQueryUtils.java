package com.fooddelivery.common.persistence;

import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class AdminQueryUtils {

    private static final int MAX_PAGE_SIZE = 100;

    private AdminQueryUtils() {
    }

    public static Pageable toPageable(int page, int size, String sortParam, Set<String> allowedSortFields, String defaultField) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page index must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        Sort sort = parseSort(sortParam, allowedSortFields, defaultField);
        return PageRequest.of(page, size, sort);
    }

    public static Sort parseSort(String sortParam, Set<String> allowedSortFields, String defaultField) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, defaultField);
        }
        String[] parts = sortParam.split(",", 2);
        String field = parts[0].trim();
        if (!allowedSortFields.contains(field)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort field: " + field);
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length == 2 && !parts[1].isBlank()) {
            String dir = parts[1].trim().toUpperCase();
            if ("ASC".equals(dir)) {
                direction = Sort.Direction.ASC;
            } else if ("DESC".equals(dir)) {
                direction = Sort.Direction.DESC;
            } else {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort direction: " + parts[1]);
            }
        }
        return Sort.by(direction, field);
    }

    /**
     * Trims and validates a search term (>= 2 characters when non-blank), and returns an escaped
     * lowercase LIKE pattern (`%term%`) safe for `ESCAPE '\'`. Returns null if no filter was passed.
     */
    public static String toEscapedSearchPattern(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.length() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search query must be at least 2 characters");
        }
        String escaped = trimmed.toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
