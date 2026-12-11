package io.github.priyanarora.qeue.identityservice.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    // Inserts nothing when the email is taken, so two sign-ups racing on one email never throw
    @Query(value = """
            INSERT INTO identity_users (id, email, password_hash, display_name, role, created_at, updated_at)
            VALUES (gen_random_uuid(), :email, :passwordHash, :displayName, :role, now(), now())
            ON CONFLICT (email) DO NOTHING
            RETURNING id
            """, nativeQuery = true)
    Optional<UUID> insertIfEmailFree(String email, String passwordHash, String displayName, String role);
}
