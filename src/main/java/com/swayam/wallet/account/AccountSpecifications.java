package com.swayam.wallet.account;

import org.springframework.data.jpa.domain.Specification;

final class AccountSpecifications {

    private AccountSpecifications() {
    }

    /** Case-insensitive "owner name contains" filter. A blank value matches every account. */
    static Specification<Account> ownerNameContains(String owner) {
        if (owner == null || owner.isBlank()) {
            return (root, query, builder) -> builder.conjunction();
        }
        String escaped = owner.trim().toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return (root, query, builder) ->
                builder.like(builder.lower(root.get("ownerName")), "%" + escaped + "%", '\\');
    }
}
