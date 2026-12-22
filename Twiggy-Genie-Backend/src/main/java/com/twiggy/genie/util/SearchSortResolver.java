package com.twiggy.genie.util;

import com.twiggy.genie.exception.InvalidSearchParameterException;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Sort;

/**
 * Shared allow-listed sort parsing for discovery endpoints.
 */
public final class SearchSortResolver {

    private SearchSortResolver() {
    }

    public static Sort resolve(String sort, Map<String, String> sortableFields, Sort defaultSort) {
        if (sort == null || sort.isBlank()) {
            return defaultSort;
        }
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || parts[0].isBlank()) {
            throw new InvalidSearchParameterException(
                    "Sort must use the format 'field' or 'field,asc|desc'");
        }
        String property = sortableFields.get(parts[0].trim().toLowerCase(Locale.ROOT));
        if (property == null) {
            throw new InvalidSearchParameterException(
                    "Unsupported sort field. Allowed fields: "
                            + String.join(", ", sortableFields.keySet().stream().sorted().toList()));
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            direction = switch (parts[1].trim().toLowerCase(Locale.ROOT)) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw new InvalidSearchParameterException(
                        "Sort direction must be 'asc' or 'desc'");
            };
        }
        Sort resolved = Sort.by(direction, property);
        // Always provide a deterministic tie-breaker.
        return "id".equals(property) ? resolved : resolved.and(Sort.by("id").ascending());
    }
}
