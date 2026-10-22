package com.pm.registrationservice.repository;

import com.pm.registrationservice.model.SurveyQuestionInventory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SurveyQuestionInventoryRepository extends JpaRepository<SurveyQuestionInventory, UUID> {
    List<SurveyQuestionInventory> findBySurveyId(UUID surveyId);
}
