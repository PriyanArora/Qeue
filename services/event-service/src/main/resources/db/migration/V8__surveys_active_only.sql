-- Surveys are ACTIVE only. DRAFT and CLOSED rows could never take answers and were never announced, so nothing else references them.
DELETE FROM survey_questions WHERE survey_id IN (SELECT id FROM surveys WHERE status <> 'ACTIVE');
DELETE FROM surveys WHERE status <> 'ACTIVE';
