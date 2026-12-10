-- Roll back V18. This cannot tell migrated rows from rows created as S3 afterwards, so it moves
-- every S3 row to MINIO. Copy any newer objects back to MinIO before running it.
UPDATE message_media
SET storage_provider = 'MINIO'
WHERE storage_provider = 'S3';

UPDATE media_uploads
SET storage_provider = 'MINIO'
WHERE storage_provider = 'S3';
