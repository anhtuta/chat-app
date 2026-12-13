-- Point existing media rows at the S3 provider after the move from MinIO to RustFS / S3-compatible storage.
-- Only metadata changes: bucket and object keys stay the same.
-- Prerequisite: copy the objects to the S3 store first (locally: make storage.migrate.local).
-- Do not run this against an environment whose files are still only in MinIO.
UPDATE message_media
SET storage_provider = 'S3'
WHERE storage_provider = 'MINIO';

UPDATE media_uploads
SET storage_provider = 'S3'
WHERE storage_provider = 'MINIO';
