--liquibase formatted sql

--changeset council:004
ALTER TABLE projects ADD COLUMN agent_config_enabled boolean DEFAULT true NOT NULL;
ALTER TABLE projects ADD COLUMN global_rules boolean DEFAULT true NOT NULL;
ALTER TABLE projects ADD COLUMN project_rules boolean DEFAULT true NOT NULL;
ALTER TABLE projects ADD COLUMN detect_stack boolean DEFAULT true NOT NULL;
ALTER TABLE projects ADD COLUMN auto_skills boolean DEFAULT true NOT NULL;
ALTER TABLE projects ADD COLUMN manual_skills text DEFAULT '' NOT NULL;
ALTER TABLE agent_runs ADD COLUMN skill_names text;
