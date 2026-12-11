package com.drivehub.identity;

import java.util.Set;

public record CurrentUser(long id, String displayName, String email, Set<Role> roles,
                          Long vendorId, String vendorApplicationStatus) {
    public boolean approvedVendor() {
        return roles.contains(Role.VENDOR) && "APPROVED".equals(vendorApplicationStatus);
    }
}
