-- Record 33: keep the malware-scan verdict of every upload. A message is created only from uploads that passed.
-- Uploads completed before this migration were never really scanned, so SCAN_PENDING is the truth for them.
ALTER TABLE public.media_uploads
    ADD COLUMN scan_status varchar(64) NOT NULL DEFAULT 'SCAN_PENDING',
    ADD COLUMN scan_detail varchar(255) NULL,
    ADD COLUMN scanned_at timestamptz NULL;
