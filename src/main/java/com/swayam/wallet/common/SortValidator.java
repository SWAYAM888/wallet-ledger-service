package com.swayam.wallet.common;

import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.Pageable;

/** Restricts client-supplied sort fields to an allow-list so only intended columns can be sorted on. */
public final class SortValidator {

    private SortValidator() {
    }

    public static void validate(Pageable pageable, Set<String> allowedProperties) {
        pageable.getSort().forEach(order -> {
            if (!allowedProperties.contains(order.getProperty())) {
                throw new InvalidRequestException("Unsupported sort property '" + order.getProperty()
                        + "'. Allowed: " + String.join(", ", new TreeSet<>(allowedProperties)));
            }
        });
    }
}
