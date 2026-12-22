-- Roll back V19. Repeated /complete calls can create duplicate messages again afterwards.
ALTER TABLE public.media_uploads
    DROP CONSTRAINT IF EXISTS fk_media_uploads_message_id_messages;

ALTER TABLE public.media_uploads
    DROP COLUMN IF EXISTS message_id;
