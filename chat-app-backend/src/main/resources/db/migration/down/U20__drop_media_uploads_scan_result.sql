-- Roll back V20. The scan verdicts are lost.
ALTER TABLE public.media_uploads
    DROP COLUMN IF EXISTS scan_status,
    DROP COLUMN IF EXISTS scan_detail,
    DROP COLUMN IF EXISTS scanned_at;
