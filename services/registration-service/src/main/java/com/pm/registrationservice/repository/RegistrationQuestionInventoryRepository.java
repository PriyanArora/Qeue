package com.pm.registrationservice.repository;

import com.pm.registrationservice.model.RegistrationQuestionInventory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RegistrationQuestionInventoryRepository extends JpaRepository<RegistrationQuestionInventory, UUID> {
    List<RegistrationQuestionInventory> findByEventId(UUID eventId);
}
