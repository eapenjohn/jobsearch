-- Per-source polling status (#36): a source is paused when it shows a login wall or a security
-- checkpoint, and the poller skips it until it is resumed. See docs/adr/001-linkedin-source.md.
-- Like job_source.type, the allowed values are enforced by the SourceStatus enum, not a CHECK constraint.
-- Rollback:
--   ALTER TABLE job_source DROP COLUMN status_changed_at;
--   ALTER TABLE job_source DROP COLUMN status_reason;
--   ALTER TABLE job_source DROP COLUMN status;
ALTER TABLE job_source ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE';   -- ACTIVE, NEEDS_LOGIN, PAUSED_CHECKPOINT
ALTER TABLE job_source ADD COLUMN status_reason VARCHAR(1000);                     -- why it was paused; null while ACTIVE
ALTER TABLE job_source ADD COLUMN status_changed_at TIMESTAMP WITH TIME ZONE;
