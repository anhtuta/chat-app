-- Record 50: remember which message completed an upload session, so a repeated /complete
-- returns that message instead of creating a second one. Null until the session completes.
-- Sessions completed before this migration keep a null message_id and are refused on repeat.
ALTER TABLE public.media_uploads
    ADD COLUMN message_id int8 NULL;

ALTER TABLE public.media_uploads
    ADD CONSTRAINT fk_media_uploads_message_id_messages FOREIGN KEY (message_id) REFERENCES public.messages(id);
