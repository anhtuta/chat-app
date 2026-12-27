# Media messages

Users can send photos, videos, audio and other files in the public chat and in groups. Uploads go straight from the browser to object storage, so large uploads never pass through the backend. A separate worker then processes videos into a smaller, widely playable format with a poster image, and makes small thumbnail and preview copies of photos.

## What users can do

- Send one message with several photos, or one with a single video, audio clip or other file.
- View photos in a gallery, play videos and audio in the chat, and download other files from a file card. While a video is still processing, other users see a placeholder that turns into the player when it is ready.
- See photos right away: the chat shows the original until the smaller copies are ready. Opening a photo always shows the full original.

The file picker accepts any file. The frontend picks the message type from the file's MIME type (`resolveMessageTypeFromFiles`): `image/*` → `IMAGE`, `video/*` → `VIDEO`, `audio/*` → `AUDIO`, anything else → `FILE`. Only images can be sent several at a time.

## How it works

1. **Prepare.** The client calls `POST /api/media/messages/prepare` with the chat, message type and file sizes. `MediaUploadSessionService` creates an upload session and returns a presigned upload URL per file. With the S3 provider, the URL accepts only the declared size, and only one upload. A MinIO URL (rollback only) checks neither: the file can be replaced until the URL expires. Files larger than 10 MB use multipart upload; the client asks for part URLs in batches. Part URLs do not limit the size, so the size of the assembled file is checked at completion.
2. **Upload.** The browser uploads directly to object storage with those URLs.
3. **Complete.** `POST .../upload-sessions/{id}/complete` checks that every object exists with exactly the declared size, has ClamAV scan each file, and saves the message if all are clean. No database transaction or connection is held during the scan. Videos and photos start as `PROCESSING_PENDING`; audio and files are ready at once (`MEDIA_READY`). After the transaction commits, the message is published to the chat topic.
4. **Process.** Also after commit, `RabbitMediaProcessingService` puts one job per video or photo on the `media.processing` exchange. Videos go to the `media.processing.jobs` queue and photos to `media.processing.image.jobs`, so photos never wait behind a long transcode. The `media-processing` worker (Micronaut) handles both:
   - **Video:** extracts metadata, makes a poster, transcodes a canonical H.264/AAC MP4, and adds a 480p MP4 when the source is larger.
   - **Photo:** reads the display size (after the phone's rotation tag) and writes a 320 px thumbnail and a 1280 px preview JPEG, flattened onto white. A copy is skipped when the photo already fits that size. GIF, HEIC and anything ffprobe cannot read keep only the original.
5. **Callback.** The worker calls `POST /api/internal/media-processing/results` with a shared token.
   - **Video:** the backend switches the message to the processed files and deletes the original upload after that change commits.
   - **Photo:** the backend adds the thumbnail, preview, width and height; the original stays.
   - Either way it marks the attachment `MEDIA_READY` or `PROCESSING_FAILED`, and republishes the message once none of its other attachments is still processing, so a batch of photos updates clients once.
6. **Display.** A multi-photo grid loads `thumbnailUrl`, a single photo loads `previewUrl`, each falling back to `contentUrl`. Tiles reserve their aspect ratio from `width`/`height`. The lightbox and download use the original. Photos show no processing banner.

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
- A file whose stored size differs from the declared one is deleted, and the completion is refused with 400 ([57](../records/bugs/57_MEDIA_SIZE_LIMIT_BYPASS.md)).
- An infected file is deleted and the completion is refused with 400. If ClamAV is down, fails or takes longer than 150 seconds for a file, the answer is 503 and the file stays, so Retry scans it again. The result is stored on `media_uploads` ([33](../records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md)).
- ClamAV accepts files up to 210 MB (`docker-compose.yml`). Raise that together with the backend's video limit.
- The worker refuses a source above `MEDIA_PROCESSING_MAX_SOURCE_BYTES` (200 MB). Raise it together with the backend's video limit.
- Media processing is off unless `MEDIA_PROCESSING_ENABLED=true`. When off, videos stay `PROCESSING_PENDING` and photos start `MEDIA_READY` with only the original.

## Concurrency

- Concurrent first requests for multipart part URLs claim the upload id with a conditional update; the loser aborts its own multipart upload ([31](../records/bugs/31_MEDIA_MULTIPART_UPLOAD_ID_INIT_RACE.md)).
- Processing jobs are enqueued only after the message commits, and the worker ignores duplicate deliveries of the same job ([35](../records/bugs/35_MEDIA_PROCESSING_JOB_DEDUPLICATION_STATE_RACE.md)).
- `/complete` locks the session's upload rows and stores the new message's id on them. A repeated or simultaneous completion, such as a retry after a lost response, returns the same message and saves nothing. For a group upload the caller still needs `READ_MESSAGES`. After a network error or 5xx the client keeps the session, so Retry completes it again instead of uploading again ([50](../records/bugs/50_MEDIA_COMPLETE_DUPLICATE_MESSAGE.md)).

## Known gaps

- The sender waits for the scan, and files are scanned one after another. Files uploaded before the scan existed were never scanned ([33](../records/bugs/33_MEDIA_SCAN_AND_COMPLETE_TX.md)).
- Parts of a multipart upload that is never completed are neither limited nor removed ([57](../records/bugs/57_MEDIA_SIZE_LIMIT_BYPASS.md)).
- No adaptive streaming (HLS), video or image search text, or durable job table yet ([29](../records/tasks/29_MEDIA_PROCESSING_SERVICE.md) phases 10, 11, 12b and 13).
- Deleting a message removes no storage objects, and any `image/*` type is accepted, including SVG ([29](../records/tasks/29_MEDIA_PROCESSING_SERVICE.md), Known gaps).
- If storage completes a multipart upload but the database transaction then fails, the object is left behind ([32](../records/bugs/32_MEDIA_MULTIPART_COMPLETE_COMPENSATION.md), partly done).
- Simultaneous completions are not tested against Postgres yet: `MED-055` needs a Postgres JUnit setup, and H2 cannot prove the row lock ([50](../records/bugs/50_MEDIA_COMPLETE_DUPLICATE_MESSAGE.md)).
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
- [50 Completing an upload twice creates two messages](../records/bugs/50_MEDIA_COMPLETE_DUPLICATE_MESSAGE.md)
- [57 Media size limits can be bypassed](../records/bugs/57_MEDIA_SIZE_LIMIT_BYPASS.md)
