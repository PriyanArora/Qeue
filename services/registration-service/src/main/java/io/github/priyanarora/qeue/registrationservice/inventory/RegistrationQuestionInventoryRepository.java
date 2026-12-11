package io.github.priyanarora.qeue.registrationservice.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RegistrationQuestionInventoryRepository extends JpaRepository<RegistrationQuestionInventory, UUID> {
    List<RegistrationQuestionInventory> findByEventId(UUID eventId);

    /** A replay carries the same question, so the conflict is ignored without the SELECT save() would run. */
    @Modifying
    @Query(value = """
            INSERT INTO registration_question_inventory (question_id, event_id, required, question_type)
            VALUES (:questionId, :eventId, :required, :questionType)
            ON CONFLICT (question_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("questionId") UUID questionId, @Param("eventId") UUID eventId,
            @Param("required") boolean required, @Param("questionType") String questionType);
}
