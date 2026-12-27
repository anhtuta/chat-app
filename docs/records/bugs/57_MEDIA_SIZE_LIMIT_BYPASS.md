# Media Size Limits Can Be Bypassed

> Status: done (DEBT-004 and DEBT-021 in [technical-debt.md](../../technical-debt.md))

## Current Problem

The upload goes straight from the browser to storage, and nothing compared the stored file with the size the client declared:

- `MediaUploadSessionService` checked the declared `sizeBytes` against the type's limit in `/prepare`. `/complete` only checked that the object exists, then saved the declared size as the real one.
- The presigned upload URL accepted any size. It also stays valid for 15 minutes, so a file could be replaced after `/complete`.
- The worker copied the whole object to disk without a limit.

## Examples (status quo, before the fix)

1. Mallory prepares a 1 KB photo and uploads 2 GB to the returned URL.
2. `/complete` succeeds. The message says 1 KB, and everyone who opens it downloads 2 GB.
3. The worker writes the 2 GB to its workspace and can run out of disk.

## Possible Solutions

### 1. Compare the stored size at completion

- How it works: read the object's metadata (`HEAD`) and refuse any size other than the declared one.
- Pros: works for single-part and multipart uploads, and with every provider.
- Cons: the oversized file is stored until then, and a single-part file can still be replaced afterwards.
- Recommended: Yes, together with 2

### 2. Sign the declared size into the upload URL

- How it works: `Content-Length` becomes part of the S3 signature, so storage refuses any other size. Browsers set the header themselves; the client does not change.
- Pros: nothing oversized is stored, and a completed file cannot be replaced by a larger one.
- Cons: covers only single-part uploads.
- Recommended: Yes, together with 1

### 3. Limit the worker's download

- How it works: refuse a source above a configured size, and stop copying at the limit.
- Pros: protects the worker's disk whatever is in storage.
- Cons: one more limit to keep in line with the backend.
- Recommended: Yes

## Implementation details

### Phase 1 - Backend - **Done**

- `ObjectStorageProvider.getObjectSize` returns the stored size. `/complete` calls it after a multipart upload is assembled and before the malware scan.
- On a mismatch the object is deleted and the request gets 400. The delete runs inside the transaction, not after commit, because the rejection rolls the transaction back. Nothing refers to the object yet, and the session's rows are locked.
- The declared size was checked against the type's limit in `/prepare`, so an equal stored size is within the limit too.
- `S3ObjectStorageProvider.buildUploadUrl` signs the declared size.

### Phase 2 - Worker - **Done**

- `media-processing.storage.max-source-bytes` (`MEDIA_PROCESSING_MAX_SOURCE_BYTES`, default 200 MB) limits the source. A larger one fails with `SOURCE_TOO_LARGE`, normally before any content is downloaded.
- Rollout: if `CHAT_MEDIA_MAX_SIZE_VIDEO_BYTES` was raised above 200 MB in the backend, raise the worker's limit too, or valid videos fail.

## Examples (after the fix)

1. Mallory's 2 GB upload to a URL for 1 KB gets 403 from storage, and nothing is stored.
2. With a multipart upload, Mallory declares 20 MB and uploads 2 GB in parts. `/complete` refuses it and deletes the file.
3. Alice completes a photo and uploads a larger file to the same URL. Storage refuses it, and the photo stays.

Tests: MED-056 to MED-058 in the [media-messages matrix](../../testing/features/media-messages/matrix.csv).

## Known limit

- The parts of a multipart upload that is never completed are not limited or removed. That needs a storage lifecycle rule (DEBT-024).
- The MinIO provider, kept for rollback, does not sign the size. There only the check at completion applies.
- With the MinIO provider, a single-part file can still be replaced until its URL expires. S3 upload URLs store a file only once since [record 33](./33_MEDIA_SCAN_AND_COMPLETE_TX.md).
- Signing was tested against RustFS. Check it on Cloudflare R2 before the production migration ([43](../tasks/43_OBJECT_STORAGE_REPLACEMENT.md)).
