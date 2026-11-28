package com.leavedesk.user;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("select count(u) from UserAccount u join u.roles r where r = com.leavedesk.user.Role.ADMIN and u.active")
    long countActiveAdmins();
}
