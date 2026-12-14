--liquibase formatted sql

--changeset council:006
-- Hibernate originally restricted DiscussionStatus to OPEN through CANCELLED.
ALTER TABLE discussions DROP CONSTRAINT IF EXISTS discussions_status_check;
ALTER TABLE discussions ADD CONSTRAINT discussions_status_check CHECK (status BETWEEN 0 AND 8);
