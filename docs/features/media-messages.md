# Media messages

Users can send photos, videos, audio and other files in the public chat and in groups. Uploads go straight from the browser to object storage, so large uploads never pass through the backend. Videos are then processed by a separate worker into a smaller, widely playable format with a poster image.

## What users can do

- Send one message with several photos, or one with a single video, audio clip or other file.
- View photos in a gallery, play videos and audio in the chat, and download other files from a file card. While a video is still processing, other users see a placeholder that turns into the player when it is ready.

The file picker accepts any file. The frontend picks the message type from the file's MIME type (`resolveMessageTypeFromFiles`): `image/*` → `IMAGE`, `video/*` → `VIDEO`, `audio/*` → `AUDIO`, anything else → `FILE`. Only images can be sent several at a time.

## How it works

1. **Prepare.** The client calls `POST /api/media/messages/prepare` with the chat, message type and file sizes. `MediaUploadSessionService` creates an upload session and returns a presigned upload URL per file. Files larger than 10 MB use multipart upload; the client asks for part URLs in batches.
2. **Upload.** The browser uploads directly to object storage with those URLs.
3. **Complete.** `POST .../upload-sessions/{id}/complete` checks that every object exists, runs the malware scan hook, and saves the message. Photos, audio and files are ready at once (`MEDIA_READY`); only video is processed. Videos start as `PROCESSING_PENDING`. After the transaction commits, the message is published to the chat topic.
4. **Process video.** Also after commit, `RabbitMediaProcessingService` puts one job per video on RabbitMQ (`media.processing` exchange). The `media-processing` worker (Micronaut) reads the video, extracts metadata, makes a poster, transcodes a canonical H.264/AAC MP4, and adds a 480p MP4 when the source is larger.
5. **Callback.** The worker calls `POST /api/internal/media-processing/results` with a shared token. The backend switches the message to the processed files, marks it `MEDIA_READY` or `PROCESSING_FAILED`, and publishes the updated message. The original upload is deleted after that change commits.

Reading media uses presigned read URLs that expire after 60 minutes.

**Storage.** Storage sits behind `ObjectStorageProvider`, using the S3 API. Local development uses RustFS; MinIO is kept as a rollback option. Cloudflare R2 has been chosen for production.

## Rules and limits

Defaults from `chat.media` in `application.yaml`, each overridable by environment variable:

| Setting | Default |
|---------|---------|
| Photos per message | 1–50 (video, audio and file messages hold exactly one) |
| Max size: image / audio / video / file | 10 MB / 50 MB / 200 MB / 20 MB |
| Multipart threshold | 10 MB |
| Upload session and upload URL lifetime | 15 min |
| Read URL lifetime | 60 min |

- A completion request must list every prepared file exactly once, with its ETag (and its part ETags for multipart).
- Video processing is off unless `MEDIA_PROCESSING_ENABLED=true`. When off, videos stay `PROCESSING_PENDING`.

## Concurrency

- Concurrent first requests for multipart part URLs claim the upload id with a conditional update; the loser aborts its own multipart upload ([31](../records/bugs/31_MEDIA_MULTIPART_UPLOAD_ID_INIT_RACE.md)).
- Processing jobs are enqueued only after the message commits, and the worker ignores duplicate deliveries of the same job ([35](../records/bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md)).

## Known gaps

- The malware scan is a no-op (`NoOpMalwareScanService`).
- No adaptive streaming (HLS), video search text, image processing or durable job table yet ([29](../records/tasks/29_MEDIA_PROCESSING_SERVICE.md) phases 10–13).
- If storage completes a multipart upload but the database transaction then fails, the object is left behind ([32](../records/bugs/32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md), draft). Moving the scan out of the completion transaction is also still a draft ([33](../records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md)).
- The production storage migration is not done yet ([43](../records/tasks/43_OBJECT_STORAGE_REPLACEMENT.md)).

## Records

- [12 Media chat support](../records/tasks/12_MEDIA_CHAT_SUPPORT_DRAFT.md): upload design, with diagrams
- [29 Media processing service](../records/tasks/29_MEDIA_PROCESSING_SERVICE.md) ([manual tests](../records/tasks/29__MANUALLY_TESTS.md))
- [31 Multipart upload ID init race](../records/bugs/31_MEDIA_MULTIPART_UPLOAD_ID_INIT_RACE.md)
- [32 Multipart complete compensation](../records/bugs/32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md)
- [33 Media scan vs complete transaction](../records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md)
- [35 Media processing job deduplication race](../records/bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md)
- [43 Object storage replacement](../records/tasks/43_OBJECT_STORAGE_REPLACEMENT.md)
- [45 Database writes after commit](../records/bugs/45_AFTER_COMMIT_DATABASE_WRITES.md)
