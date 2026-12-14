--liquibase formatted sql

--changeset council:005
ALTER TABLE discussions ADD COLUMN meet boolean DEFAULT false NOT NULL;
