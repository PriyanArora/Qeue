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

    // Sets the new password and verifies the email, which a reset link proves
    @Modifying
    @Query("""
            UPDATE User u SET u.passwordHash = :passwordHash, u.updatedAt = :now,
                u.emailVerifiedAt = COALESCE(u.emailVerifiedAt, :now)
            WHERE u.id = :userId
            """)
    void replacePassword(UUID userId, String passwordHash, Instant now);

    // Changes nothing and returns 0 when the password is no longer the one the caller checked
    @Modifying
    @Query("""
            UPDATE User u SET u.passwordHash = :passwordHash, u.updatedAt = :now
            WHERE u.id = :userId AND u.passwordHash = :checkedHash
            """)
    int changePassword(UUID userId, String checkedHash, String passwordHash, Instant now);

    // Inserts a new account or replaces an unverified one, and returns nothing for a verified email
    @Query(value = """
            INSERT INTO identity_users (id, email, password_hash, display_name, role, created_at, updated_at)
            VALUES (gen_random_uuid(), :email, :passwordHash, :displayName, :role, now(), now())
            ON CONFLICT (email) DO UPDATE SET
                password_hash = EXCLUDED.password_hash,
                display_name = EXCLUDED.display_name,
                role = EXCLUDED.role,
                updated_at = now()
            WHERE identity_users.email_verified_at IS NULL
            RETURNING id
            """, nativeQuery = true)
    Optional<UUID> saveUnlessVerified(String email, String passwordHash, String displayName, String role);
}
