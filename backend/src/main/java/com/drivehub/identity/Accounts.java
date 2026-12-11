package com.drivehub.identity;

import java.util.Optional;
import org.springframework.data.jpa.repository.*;

interface Accounts extends JpaRepository<Account, Long> {
    @EntityGraph(attributePaths = "roles")
    Optional<Account> findByEmail(String email);
    @EntityGraph(attributePaths = "roles")
    Optional<Account> findWithRolesById(long id);
}
