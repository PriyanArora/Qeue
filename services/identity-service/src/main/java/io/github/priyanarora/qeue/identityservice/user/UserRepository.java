package io.github.priyanarora.qeue.identityservice.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    // Keeps the first verification time when the account was already verified
    @Modifying
    @Query("UPDATE User u SET u.emailVerifiedAt = COALESCE(u.emailVerifiedAt, :now) WHERE u.id = :userId")
    void markEmailVerified(UUID userId, Instant now);

    // Inserts nothing when the email is taken, so two sign-ups racing on one email never throw
    @Query(value = """
            INSERT INTO identity_users (id, email, password_hash, display_name, role, created_at, updated_at)
            VALUES (gen_random_uuid(), :email, :passwordHash, :displayName, :role, now(), now())
            ON CONFLICT (email) DO NOTHING
            RETURNING id
            """, nativeQuery = true)
    Optional<UUID> insertIfEmailFree(String email, String passwordHash, String displayName, String role);
}
