# Object Storage Replacement for Chat Media

> Status: in progress (Phase 2 production contract run and Phase 5 migration open)

## Current Problem

As of **2026-10-01**, the `minio/minio` and `minio/mc` repositories are no longer
available from Docker Hub. More importantly, the open-source MinIO repository is
archived and explicitly says that it is no longer maintained. Historical images
may still be available from Quay, but they are frozen and will not receive
security fixes.

The original local stack used `minio/minio:latest` in
`chat-app-backend/docker-compose.yml`. A cached image could hide the problem,
while a fresh developer machine or CI runner could fail to pull it. The local
Compose default has since moved to RustFS (Phase 3 below).

Changing only the image name is not enough for a durable solution:

- The original `chat-app-backend` storage implementation used the MinIO Java
  SDK for bucket creation, presigned `PUT`/`GET`, `HEAD`, delete, and the
  complete multipart lifecycle. The backend now also implements these
  operations using the AWS SDK v2 S3 provider.
- `media-processing` originally used the MinIO Java SDK to download originals
  and upload video derivatives. It now uses AWS SDK v2.
- Browser uploads need CORS and SigV4 presigned URLs.
- Videos need reliable range reads for seeking and playback.
- Large videos, currently allowed up to 200 MB, need multipart
  create/upload/complete/abort behavior.
- The replacement must preserve object keys and database references during
  migration.

This document evaluates replacements and tracks the staged implementation.
RustFS is the local-development default, while production cutover remains
pending.

## Status

This file is the migration reference for the current pull request.

Closed here:

- Phase 1 contract suite for health, presigned upload and read, range reads,
  CORS, delete, and multipart create/complete/abort, plus restart and
  content-hash inventory checks against RustFS.
- Phase 2 backend `S3ObjectStorageProvider` on AWS SDK v2, including presign,
  multipart, existence, delete, and bucket bootstrap.
- Phase 2 worker download, upload, and startup check on AWS SDK v2.
- Phase 3 local RustFS default: pinned image, CORS bootstrap, non-default
  credentials, persistent volume, and the MinIO rollback profile.
- Phase 3 manual browser check on 2026-12-08: old media, new single-part image
  upload, multipart video upload with playback and seeking, and no CORS errors.
- Phase 4 production choice: **Cloudflare R2**.

Postponed:

- Phase 0 CI confirmation of the pinned image on a clean runner. The repository
  has no CI configuration yet.

Still open:

- Phase 2 production contract run.
- Phase 4 contract suite run and cost estimate for Cloudflare R2.
- Phase 5B production copy and cutover. Phase 5A only adds the local MinIO to
  RustFS rehearsal helper.

## Recommendation

Use this plan:

1. **Local development and CI: use RustFS 1.0 behind the standard S3 API.**
   It is the closest operational replacement for the current one-container
   MinIO setup, is Apache-2.0 licensed, supports the required presigned and
   multipart operations, and documents compatibility with MinIO clients.
2. **Production: use a managed S3-compatible provider.**
   The chosen provider is **Cloudflare R2**. AWS S3 has the lower
   API-compatibility risk, so R2 must pass the contract suite before cutover.
3. **Self-hosted production is now a fallback path, not the primary plan.**
   If managed production storage is rejected later, evaluate SeaweedFS first
   and Garage second. SeaweedFS has the longer project history and broad S3
   coverage; Garage is attractive for a small geo-distributed cluster but uses
   roughly 3x replication and has a smaller S3 feature surface.

Do **not** make RustFS the production default solely because it is the easiest
Docker Compose swap. RustFS reached 1.0 GA only in September 2026, and its
official materials currently give mixed maturity signals: the GA announcement
calls the core production-ready, while its repository still labels distributed
mode as under testing. It is a strong pilot candidate, not yet an automatic
durability decision.

### What “managed object storage” means

A managed object store is operated by a cloud provider. The application still
uses the S3 API, but the provider owns the storage servers, disk replacement,
replication, upgrades, and most availability work. We pay for stored data,
requests, and sometimes downloaded data instead of running the storage cluster.
It is not installed in this project's Docker Compose stack.

Suggested production order:

1. **AWS S3** when minimizing compatibility and durability risk matters most,
   especially if the application already runs on AWS.
2. **Cloudflare R2** when users frequently stream chat videos and internet
   egress cost is expected to dominate.

Local development should still use a local S3-compatible container such as
RustFS. Local and production storage do not need to be the same product if both
pass the same provider-neutral S3 contract tests.

### Can local and production use different storage?

Yes. This is the preferred path for the current project:

- **Local development and CI:** RustFS
- **Production:** Cloudflare R2

This split is safe **if the application code talks only to a provider-neutral
S3 contract**. The application should not rely on MinIO-specific or
RustFS-specific APIs outside the storage adapter layer.

Practical implication:

- We can start with RustFS locally **before** choosing production storage.
- The backend and worker S3 implementations are in place. Production
  validation remains, so the production choice still needs testing.

### How much code change would a later production choice require?

There are two different answers:

1. **If we keep the current MinIO-specific implementation:** choosing AWS S3 or
   R2 later will require a **meaningful but bounded refactor** in both
   `chat-app-backend` and `media-processing`.
2. **If we first finish a provider-neutral S3 adapter:** choosing between AWS
   S3 and R2 later should be **small**, mostly configuration, validation, and
   environment setup.

Current code reality:

- The backend `ObjectStorageProvider` abstraction includes an implemented
  AWS SDK v2 `S3ObjectStorageProvider` for presigning, multipart lifecycle,
  existence checks, and deletion. Compose uses it with RustFS.
- The retained MinIO implementation uses the MinIO Java SDK directly for the
  multipart and presign flow.
- The media-processing worker uses AWS SDK v2 and keeps provider `MINIO`
  unless configured otherwise. The local RustFS `.env.example` explicitly
  selects `S3`; for an existing queue, follow the worker cutover below.
  An enabled worker checks read
  access with `HEAD` on a known object before registering its RabbitMQ consumer.
  Local RustFS bootstrap creates `chat-media/_health/media-processing`, the
  default probe. For an existing local stack whose bootstrap already ran,
  rerun `docker compose run --rm rustfs-bootstrap` from `chat-app-backend`.
  For other deployments, provision a readable object and set
  `MEDIA_PROCESSING_STORAGE_STARTUP_CHECK_BUCKET` and
  `MEDIA_PROCESSING_STORAGE_STARTUP_CHECK_OBJECT_KEY` as needed. Grant
  `s3:GetObject` on that object; the check does not need `s3:ListBucket` or
  `s3:ListAllMyBuckets`.

Recommended engineering path:

1. Keep the product decision open: **RustFS locally, AWS S3 or R2 in
   production**.
2. Replace MinIO SDK coupling with **AWS SDK v2 S3 client/presigner-based**
   adapters in both services.
3. Treat RustFS, AWS S3, and R2 as configuration targets behind the same
   contract.
4. Run the same contract suite against all three before cutover.

If we follow that path, deciding "AWS S3 vs R2" later should not require large
application changes.

### Why bucket CORS and bootstrap are now explicit

The application has two different CORS boundaries:

- **browser -> backend** CORS, configured in Spring Boot;
- **browser -> object storage** CORS, enforced by the bucket/object-store
  endpoint when the frontend uses presigned URLs.

For media upload and direct readback, the browser talks to object storage
directly. That means bucket CORS is required even if backend CORS is already
correct.

Historically, local MinIO development could appear to work without explicit
automation because:

- bucket state can persist across container restarts via the local data volume;
- a developer may have manually configured the bucket once and then forgotten
  about it;
- some flows do not exercise the browser-origin upload path on a fresh storage
  volume.

Phase 3 makes bucket creation and local CORS setup explicit so a clean machine,
fresh Docker volume, and CI-like environment behave the same way. This is not a
RustFS-only requirement; it is a property of the application's direct browser
upload design.

### Recommendation for the current deployment

Production currently runs on VPS/dedicated hosted servers and serves active
external users. The plan is to move production media to a managed
S3-compatible provider after comparing cost and privacy.

For this context:

- Compare **Cloudflare R2 first against AWS S3**. R2 may reduce the cost of
  repeatedly delivering chat videos; AWS S3 remains the compatibility and
  operational baseline.
- Do not replace production MinIO with a single-node RustFS container. That
  would restore image availability but would not improve the single-node
  failure domain.
- If the managed production path is rejected later, use a real multi-node
  self-hosted PoC:
  SeaweedFS first, Garage second, or RustFS only after its four-node distributed
  topology passes failure testing.
- Keep the storage region close to both the production VPS and the majority of
  users to control latency and network cost.

### Exact production CORS examples

These examples are for the current application design where the browser uploads
media directly to object storage via presigned URLs and later reads media back
through presigned `GET` URLs.

Use exact production frontend origins. Do **not** leave `localhost` origins in
production bucket policy.

Recommended baseline CORS shape for this app:

- Allowed origins: exact frontend origins only
- Allowed methods: `GET`, `HEAD`, `PUT`
- Allowed headers: `*` for compatibility with browser upload variations
- Exposed headers: `ETag`, `Accept-Ranges`, `Content-Length`, `Content-Range`
- Max age: `3600`

Example CORS JSON:

```json
{
  "CORSRules": [
    {
      "AllowedOrigins": [
        "https://chat.example.com",
        "https://www.chat.example.com"
      ],
      "AllowedMethods": [
        "GET",
        "HEAD",
        "PUT"
      ],
      "AllowedHeaders": [
        "*"
      ],
      "ExposeHeaders": [
        "ETag",
        "Accept-Ranges",
        "Content-Length",
        "Content-Range"
      ],
      "MaxAgeSeconds": 3600
    }
  ]
}
```

#### AWS S3 example

Save the JSON above as `cors.json`, then apply it with AWS CLI:

```sh
aws s3api put-bucket-cors \
  --bucket your-production-media-bucket \
  --cors-configuration file://cors.json
```

Read it back to confirm:

```sh
aws s3api get-bucket-cors \
  --bucket your-production-media-bucket
```

Notes for AWS S3:

- Prefer provisioning the bucket and CORS in Terraform or CloudFormation rather
  than from application startup.
- Keep the bucket private; presigned URLs remain the browser access path.
- If CloudFront is added later, keep the bucket CORS aligned with the browser
  origin that actually fetches the object URLs.

#### Cloudflare R2 example

R2 uses the same S3-style bucket CORS shape. Save the same JSON as `cors.json`,
then apply it through the S3-compatible endpoint:

```sh
aws s3api put-bucket-cors \
  --endpoint-url https://<account-id>.r2.cloudflarestorage.com \
  --region auto \
  --bucket your-production-media-bucket \
  --cors-configuration file://cors.json
```

Read it back to confirm:

```sh
aws s3api get-bucket-cors \
  --endpoint-url https://<account-id>.r2.cloudflarestorage.com \
  --region auto \
  --bucket your-production-media-bucket
```

Notes for Cloudflare R2:

- Use the real R2 API token or S3-compatible access keys with least privilege.
- Keep the bucket private; presigned URLs remain the intended browser access
  path.
- If a custom domain or Cloudflare-managed public hostname is added later,
  allow the frontend origin, not the bucket hostname itself.

In both providers, create the bucket first and treat CORS as infrastructure
configuration, not as a per-deploy side effect from the application stack.

Current sizing/topology information further narrows the choice:

- Production MinIO currently stores approximately **100 GB–1 TB**.
- Three production servers can be dedicated to self-hosted object storage.
- Most users are in Vietnam/Southeast Asia and the VPS is elsewhere in Asia.
- Garage can use the three available nodes, but three-way replication requires
  roughly three times the usable media capacity.
- SeaweedFS remains the first self-hosted PoC at this size.
- RustFS is not the preferred production choice with only three available
  servers because its documented production multi-node guidance starts at four.
- For managed storage, benchmark an APAC placement close to the exact VPS
  region and users. Include worker traffic between the VPS and storage, not only
  browser delivery.

### Immediate build-recovery option

If fresh environments are blocked before the replacement is ready, temporarily
pin the last historical Quay image by immutable tag and preferably mirror it
into a registry controlled by the project. Do not use `latest`.

This is only a short bridge:

- the image is unmaintained and unpatched;
- continued availability is not guaranteed;
- it does not resolve the production support and security risk.

## Application-Specific Acceptance Criteria

A candidate is acceptable only if an automated test proves all of the
following against the exact pinned server release:

| Area                | Required behavior                                                                                                     |
| ------------------- | --------------------------------------------------------------------------------------------------------------------- |
| Authentication      | AWS Signature V4 with static service credentials                                                                      |
| Addressing          | Path-style access; region handling compatible with current config                                                     |
| Bucket              | Create-if-missing and bucket existence check                                                                          |
| Single-part upload  | Browser `PUT` through a presigned URL, including CORS                                                                 |
| Multipart upload    | Create, presign every part, upload, complete with ETags, abort, and clean incomplete uploads                          |
| Object verification | `HEAD` returns size, ETag, and content type                                                                           |
| Reads               | Presigned `GET`, full worker download, and HTTP range requests for video                                              |
| Writes              | Worker-side streaming `PUT` for poster and transcoded video objects                                                   |
| Cleanup             | Idempotent object delete and not-found behavior                                                                       |
| Consistency         | A successful complete/put is immediately visible to `HEAD` and `GET`                                                  |
| Failure safety      | Restart during upload, full disk, unavailable node, and interrupted multipart completion do not acknowledge lost data |
| Operations          | Health check, metrics, backup/restore, upgrade, disk replacement, and documented recovery                             |

Advanced S3 features such as object lock, bucket versioning, replication APIs,
and object tags are not currently used by the chat application. They should not
outweigh correctness of the smaller contract above.

## Candidate Summary

| Candidate                 | Current chat API fit                                    | Operational weight                               | Maturity concern                                                         | Best fit here                                  |
| ------------------------- | ------------------------------------------------------- | ------------------------------------------------ | ------------------------------------------------------------------------ | ---------------------------------------------- |
| **RustFS 1.0**            | High on documented core operations                      | Low for one node; higher for 4-node production   | Very young GA; distributed maturity must be proven                       | **Recommended local/CI pilot**                 |
| **SeaweedFS**             | High; broad S3 matrix                                   | Medium; more components and concepts             | Mature project, but production data-protection/support tiers need review | **First self-hosted production PoC**           |
| **Garage**                | High for this app's core subset                         | Low to medium; minimum 3-node production cluster | Narrower S3 surface; no erasure coding                                   | Self-hosted, small geo-distributed deployments |
| **Ceph RGW**              | High                                                    | Very high unless Ceph already exists             | Mature, but operationally complex                                        | Existing Ceph/platform team                    |
| **Managed S3-compatible** | Highest with AWS S3; high but vendor-specific elsewhere | Lowest infrastructure burden                     | Cost, egress, residency, and vendor dependency                           | **Recommended production path if allowed**     |
| **Zenko CloudServer**     | Potentially high                                        | Medium to high                                   | Better aligned to multi-cloud gateway use cases                          | Existing Scality/Zenko architecture            |
| **Apache Ozone**          | Core API is plausible                                   | Very high                                        | Hadoop-oriented architecture; presign details still evolving             | Large data platform, not this chat stack       |

The summary is deliberately qualitative. Storage durability should not be
selected from benchmark numbers or GitHub stars without failure and restore
testing on the intended topology.

## Possible Solutions

### 1. RustFS

RustFS is a Rust-based S3-compatible object store under Apache-2.0. Its
compatibility matrix lists presigned `GET`/`PUT`, common object operations, and
multipart create/upload/complete/abort as tested. Its documentation recommends
standard AWS SDKs, although it also claims MinIO SDK compatibility.

**Pros**

- Closest shape to the current MinIO developer experience.
- Single-node mode works well for a local Docker Compose pilot.
- Permissive Apache-2.0 license.
- Documented support for the exact core operations used by this application.
- Reed-Solomon erasure coding is available for distributed storage.
- MinIO-style environment-variable aliases can ease an initial experiment.
- Active project with published images and a recent 1.0 GA release.

**Cons**

- 1.0 GA is only weeks old as of this decision.
- Limited public long-duration evidence for node failure, healing, upgrades,
  network partitions, and large production clusters.
- Production multi-node/multi-disk guidance starts at four servers, which is
  much heavier than the current single-container setup.
- Official pages currently conflict on how ready distributed mode is.
- “Compatible with MinIO SDK” does not prove compatibility with every method
  currently called by `MinioAsyncClient`; our multipart tests remain mandatory.

**Recommendation for our problem:** **Yes for local development and CI, after a
contract-test spike. Conditional for production after a multi-node soak and
restore exercise.**

### 2. SeaweedFS

SeaweedFS is an Apache-2.0 distributed storage system started in 2014. It
exposes an S3 gateway and supports presigned URLs, object operations, range
reads, CORS, and the full multipart lifecycle.

**Pros**

- Much longer operating and project history than RustFS.
- Broad, explicit S3 operation matrix.
- Designed for large numbers of files and horizontally scalable blob storage.
- Supports replication for hot data and erasure coding for warm data.
- Can expose S3, filesystem, and other interfaces if future workloads need
  them.
- Permissive Apache-2.0 license for the open-source project.

**Cons**

- More moving parts than MinIO/RustFS: master, volume servers, filer, and S3
  gateway concepts must be understood and operated.
- A small installation can be easy to start but production topology, repair,
  backup, and metadata recovery are more involved.
- Some advanced recovery, self-healing, and customizable erasure-coding
  capabilities are advertised in the Enterprise edition; the exact open-source
  production guarantees and support terms must be confirmed.
- Its flexibility is unnecessary overhead if the only need is one S3 bucket.
- Presigned URL behavior has had path-style/content-type nuances, so browser
  upload tests are essential.

**Recommendation for our problem:** **Yes as the first self-hosted production
PoC, especially if a four-node RustFS deployment is undesirable. Not the
simplest local-development replacement.**

### 3. Garage

Garage is an AGPL-3.0, lightweight, masterless S3-compatible object store
designed for clusters spread across locations with modest hardware and network
links. It supports SigV4, presigned URLs, CORS, range reads, lifecycle rules,
and the multipart operations needed by this app.

**Pros**

- Low CPU and memory requirements.
- Straightforward three-node production recommendation.
- Designed for geo-distributed and heterogeneous hardware.
- Read-after-write consistency is available in the default consistent mode.
- Built-in block checksums, deduplication, and compression.
- Good match for a small team that intentionally wants multi-site self-hosting.

**Cons**

- Uses replication rather than erasure coding; the recommended factor of three
  costs roughly 3x raw storage, material for videos.
- Does not support bucket versioning, object lock, tagging, AWS-style policies,
  or S3 replication endpoints. These are not current blockers but reduce future
  flexibility.
- The S3 API endpoint needs a reverse proxy for TLS.
- Metadata snapshots and filesystem choices require care; Garage documents
  unclean-shutdown concerns for its default LMDB metadata engine.
- AGPL-3.0 requires legal review, especially if the service is modified and
  offered over a network.

**Recommendation for our problem:** **Conditional. Choose it when lightweight
geo-distribution matters more than storage efficiency and broad S3 parity.**

### 4. Ceph Object Gateway (RGW)

Ceph RGW exposes an S3-compatible API backed by a Ceph cluster. It supports the
core object operations, multipart uploads, CORS, presigned URLs, and range
reads.

**Pros**

- Mature, widely deployed distributed storage platform.
- Strong durability, erasure coding, replication, scrubbing, healing, and
  multi-site capabilities.
- Broad S3 support and established operational tooling.
- Scales far beyond the foreseeable media volume of a small chat application.
- Good choice when the organization already runs Ceph.

**Cons**

- Considerably more complex to deploy, monitor, upgrade, repair, and capacity
  plan than the application currently needs.
- A proper highly available deployment involves multiple storage and gateway
  daemons plus ingress/load balancing.
- High memory, disk, network, and operator-skill cost compared with the other
  candidates.
- Running Ceph only for this chat application's media is disproportionate.

**Recommendation for our problem:** **No for a standalone chat deployment. Yes
only if Ceph is already a supported platform service.**

### 5. Managed S3 and S3-Compatible Services

This category includes AWS S3 and compatible services such as Cloudflare R2,
Backblaze B2, and Wasabi.

**Pros**

- Removes disk repair, cluster quorum, upgrades, and storage-node monitoring
  from the application team.
- AWS S3 is the reference behavior for SigV4, presigned URLs, multipart, range
  reads, lifecycle rules, and SDKs.
- Built-in durability, encryption, lifecycle, metrics, and access controls.
- R2 can be attractive for frequently viewed chat video because of its egress
  model; B2 and Wasabi can have lower storage pricing than AWS.
- Easy future CDN integration.

**Cons**

- Ongoing storage, request, and network/egress charges.
- Requires network access and introduces an external dependency.
- Data residency, privacy, compliance, and account-level outage policy must be
  reviewed.
- “S3-compatible” providers have differences: for example, R2 and B2 do not
  support presigned browser `POST`, though this app uses presigned `PUT`.
- Does not replace the need for a convenient offline/local developer service.
- Migrating providers later can incur egress and operational cost.

**Recommendation for our problem:** **Yes for production if managed services
are allowed. Use AWS S3 for minimum compatibility risk; benchmark total cost
and validate R2/B2 if video delivery cost is dominant.**

### 6. Zenko CloudServer

Zenko CloudServer is an active Apache-2.0 S3-compatible server/gateway that can
front multiple storage backends. Its documented API includes CORS, object
operations, and multipart upload.

**Pros**

- Active project with a long release history.
- Broad S3 feature set and permissive license.
- Useful when one S3 endpoint must route to several clouds or backend systems.
- Backed by Scality's storage ecosystem.

**Cons**

- Multi-cloud gateway capability is not a current requirement.
- More architecture and configuration than a direct object store.
- Current authoritative documentation for this app's exact presigned
  multipart/browser flow is less clear than RustFS, SeaweedFS, or Garage.
- Adds another abstraction layer without solving a demonstrated need.

**Recommendation for our problem:** **No as the default. Reconsider only for a
future multi-cloud storage strategy.**

### 7. Apache Ozone

Apache Ozone is a distributed object store from the Hadoop ecosystem. A
separate stateless S3 Gateway maps S3 calls onto Ozone metadata and DataNodes.

**Pros**

- Apache project and Apache-2.0 license.
- Scalable architecture for very large data platforms.
- Supports core object operations and multipart upload through its S3 Gateway.
- Multiple stateless gateways can sit behind a load balancer.

**Cons**

- Requires the Ozone control plane and DataNodes in addition to the S3 Gateway.
- Operational scale and Hadoop-oriented architecture are excessive here.
- Presigned upload coverage has been evolving and needs release-specific
  validation.
- Larger security and deployment surface than every shortlisted option.

**Recommendation for our problem:** **No. It fits a large existing Ozone/Hadoop
platform, not a chat application's media service.**

## Candidates Not Shortlisted

- **OpenMaxIO / MinIO forks:** potentially preserve familiar behavior, but they
  currently have less independent production history than the shortlisted
  projects. Track them; do not move durable chat media to a fork solely to keep
  the old console.
- **VersityGW:** an S3 gateway over filesystem or other backends, not by itself
  the full distributed storage replacement being selected here.
- **JuiceFS:** a distributed filesystem that commonly uses object storage as a
  backend; it does not remove the need to choose durable object storage.
- **OpenStack Swift:** mature, but S3 access is an adapter and operating
  OpenStack infrastructure for this application alone is not justified.
- **LocalStack:** useful for API tests, not a production object store.
- **NFS/local disk served through an HTTP API:** simple initially, but recreates
  multipart, signing, range delivery, replication, repair, and failover in the
  application team. Do not build this.

## High-Level Architecture

Keep the application speaking a standard S3 contract, independent of the
selected server:

```mermaid
flowchart LR
    Browser[Chat browser] -->|Presigned PUT / UploadPart| S3[S3-compatible endpoint]
    Browser -->|Presigned GET / Range| S3
    Backend[chat-app-backend] -->|AWS SDK v2: sign, HEAD, multipart, delete| S3
    Worker[media-processing] -->|AWS SDK v2: GET original, PUT derivatives| S3
    Backend --> DB[(PostgreSQL object references)]
    Worker --> Backend
```

The target adapter should use the AWS SDK v2 `S3Client` and `S3Presigner` for
standard operations. The storage server should be selected by endpoint,
credentials, region, and path-style configuration rather than by importing its
vendor SDK.

Keeping a `MINIO` provider name while pointing it at RustFS or SeaweedFS would
work as a short spike but would preserve the wrong abstraction. The generic
`S3` provider makes later movement among RustFS, SeaweedFS,
Garage, Ceph, and managed providers substantially safer.

## Migration Plan

### Phase 0 - Restore reproducible builds

- Replace `minio/minio:latest` temporarily with an immutable, pullable bridge
  image or internal mirror.
- Record the image digest and verify a cold pull in CI.
- Do not expose the frozen service publicly.

Historical Phase 0 bridge (superseded by the Phase 3 RustFS default):

- Quay historical MinIO images are no longer usable here; registry requests now
  return `401 UNAUTHORIZED`, so the original Quay fallback is not reliable.
- `chat-app-backend/docker-compose.yml` used the pullable bridge image
  `cgr.dev/chainguard/minio@sha256:e7ca559d9f7c0b5f24f5f669bb92f40f3ca88d56273b808bf3a7c116c17d2ffa`.
- This digest was verified locally by:
  - pulling the image successfully,
  - confirming the `minio` CLI is present and reports
    `RELEASE.2026-09-22T19-25-18Z`,
  - starting the container with `server /data --console-address ":9001"`,
  - and checking `GET /minio/health/live`.
- This was a short-lived local-development bridge; Phase 3 moved the default
  to RustFS and retained the image in the rollback profile.
- Repeating this validation in CI or another clean environment is postponed.
  It now applies to the pinned RustFS image.

### Phase 1 - Add an executable storage contract suite

- Run the acceptance criteria in this document against a disposable container.
- Include an actual browser-CORS test, not only SDK calls.
- Upload a file above the multipart threshold and verify ETag handling.
- Verify video `Range` requests return `206 Partial Content`.
- Restart the storage process between multipart parts and after completion.
- Verify object count, total bytes, content hash, and metadata.

Current Phase 1 coverage:

- Added `chat-app-backend/src/test/java/com/hello/chatapp/storage/ObjectStorageContractIntegrationTest`.
- The suite now starts a disposable RustFS-backed S3-compatible container
  through the local Docker CLI instead of relying on a long-running developer
  stack.
- Verified:
  - `GET /health`
  - single-part presigned `PUT` upload
  - browser-origin CORS preflight plus cross-origin `PUT`/`GET` headers
  - object metadata visibility through storage `stat`
  - presigned `GET` readback of uploaded bytes
  - presigned `GET` with HTTP `Range` support returning `206 Partial Content`
  - object delete and missing-object behavior
  - multipart create/upload-part/complete with returned ETags
  - multipart abort leaving no finalized object behind
- Verified locally with:
  - `./mvnw -Dtest=ObjectStorageContractIntegrationTest test`

Restart coverage (2026-12-10), in `ObjectStorageRestartIntegrationTest`, each
case run after both `docker stop` and `docker kill`:

- a multipart upload resumes between parts and completes with the expected
  content hash
- object keys, sizes, content types, and SHA-256 hashes are unchanged for a
  small object, a larger single-part object, and a completed multipart object
- result: all four cases pass on the pinned image (RustFS 1.0.1)

These cases do not simulate power loss: writes still in the host page cache
survive a killed process. A restart while a request is in flight is not covered.

### Phase 2 - Remove MinIO SDK coupling

- Implement standard S3 operations with AWS SDK v2 in both Java services.
- Complete the previously placeholder `S3ObjectStorageProvider` (backend done;
  see progress below).
- Introduce provider-neutral S3 configuration (kept under the name `S3`, see
  the decision below).
- Keep object keys, bucket name, database schema, and external API unchanged.
- Run existing media tests plus the new contract suite against current MinIO
  and the candidate to detect semantic differences.

Current Phase 2 start:

- `chat-app-backend/src/main/java/com/hello/chatapp/storage/S3ObjectStorageProvider.java`
  now uses AWS SDK v2 for:
  - presigned single-part `PUT`
  - presigned `GET`
  - multipart create/upload-part/complete/abort
  - object existence checks
  - delete
  - create-if-missing bucket check when S3 is the active provider
- Static access keys are used when both are configured. When both are omitted,
  the provider uses the AWS default credential chain. Checked-in defaults are
  blank, and the old `test-access-key` / `test-secret-key` placeholders are
  rejected at startup.
- Added backend S3 credentials config entries in:
  - `chat-app-backend/src/main/resources/application.yaml`
  - `chat-app-backend/.env.example`
  - `chat-app-backend/.env.local.example`
- Added `chat-app-backend/src/test/java/com/hello/chatapp/storage/S3ObjectStorageProviderIntegrationTest.java`
  to verify the real backend S3 provider against the disposable RustFS-backed
  S3-compatible container.
- Verified locally with:
  - `./mvnw -Dtest=S3ObjectStorageProviderIntegrationTest,MessageResponseMapperTest,ObjectStorageProviderRegistryTest test`

Worker move to AWS SDK v2 **Done** (2026-12-10):

- `S3ObjectStorageDownloader` and `S3ObjectStorageUploader` replace the MinIO
  classes and share one `S3Client` from `ObjectStorageClientFactory`. The
  `io.minio` dependency is gone from `media-processing`.
- Setting names (`media-processing.storage.minio.*`,
  `MEDIA_PROCESSING_MINIO_*`) and the `MINIO` provider value are unchanged, so
  existing env files and queued jobs still work.
- Chunked streaming signatures are disabled for Cloudflare R2 compatibility.
- Each derived object is now uploaded in one request. The MinIO SDK split large
  files into parts, so a failed upload now restarts from the beginning.
- The default endpoint is `http://localhost:9100`.

Manual video run with the new worker (2026-12-10, local RustFS): a 21 MB
multipart upload produced the poster, canonical MP4 and 480p rendition;
playback and seek work in the browser.

Still remaining in Phase 2:

- run the provider-oriented checks against the chosen production target
  (Cloudflare R2); they already pass against RustFS

Provider name decision (2026-12-10): **keep `S3`**. It already covers any
S3-compatible server, selected by endpoint, region, credentials, and path-style
settings. `storage_provider` rows and configuration store the name, so renaming
it to `S3_COMPATIBLE` would need another data migration and environment changes
without changing behavior.

### Phase 3 - Pilot RustFS for local development and CI

- Pin an exact RustFS 1.0.x image digest; do not use `latest`.
- Add explicit CORS, health checks, non-default credentials, and a persistent
  volume.
- Exercise single-part images and multipart videos end to end.
- Keep the temporary MinIO Compose profile available for one release as a
  rollback comparison.

Current Phase 3 progress:

- `chat-app-backend/docker-compose.yml` now defaults local object storage to:
  - `rustfs/rustfs@sha256:1803faef57627e2d9c2e7d89d655d712ddded5389040054987163043fecb6a3c`
  - non-default local credentials
  - persistent data in `chat-app-backend/docker/data/rustfs`
  - health checks on `GET /health`
  - S3 port 9000 published on host loopback port 9100 (console on 9101) for
    host-side backend and browser access
- Local backend instances now default to the standard S3 provider against
  `http://rustfs:9000` with path-style access enabled. `application.yaml`
  defaults `chat.media.provider` to `S3` as well, so a host-side run matches
  the Compose stack unless `CHAT_MEDIA_PROVIDER` overrides it.
- Compose presigns browser URLs with `CHAT_MEDIA_S3_PUBLIC_ENDPOINT` (default
  `http://localhost:9100`), while backend operations use
  `CHAT_MEDIA_S3_ENDPOINT`. When the public endpoint is unset, presigning
  falls back to the backend endpoint. For remote browsers, configure a
  reachable storage endpoint and TLS; the default loopback port is local-only.
  Startup logs a warning when the presigned endpoint uses HTTP.
- Added a one-shot local `rustfs-bootstrap` Compose service that:
  - creates the `chat-media` bucket if missing
  - creates the media-processing startup probe if missing
  - applies the local RustFS CORS policy for browser uploads from
    `http://localhost:3000`, `http://127.0.0.1:3000`,
    `http://localhost:9010`, and `http://127.0.0.1:9010`
  - verifies the applied bucket CORS policy before app instances start
- The previous bridge image remains available as an explicit local
  `minio-rollback` Compose profile for short-term rollback comparison.
- The chat-app MinIO provider initializes its bucket only when MinIO is the
  active provider, so an S3/RustFS configuration can start without a MinIO
  service. The media-processing worker's local `.env.example` sets the RustFS
  credentials and provider.
- Both executable backend suites now run against a disposable RustFS-backed
  container:
  - `./mvnw -Dtest=ObjectStorageContractIntegrationTest,S3ObjectStorageProviderIntegrationTest test`
  - result: passing locally with the browser-origin CORS case enabled
- `docker compose -f docker-compose.yml config` validates the updated local
  stack.
- Local bootstrap smoke test now succeeds with:
  - `docker compose -f docker-compose.yml up -d rustfs`
  - `docker compose -f docker-compose.yml run --rm --no-deps rustfs-bootstrap`

Local checks **Done** (2026-12-08):

- manual browser check passed for old media, a new image, a multipart video
  with playback and seeking, and no CORS errors
- developers with `.env` / `.env.local` files copied before the RustFS switch
  or the move to host port 9100 still need to refresh them

### Phase 4 - Select the production path

**Decision (2026-12-08): Cloudflare R2.**

Still remaining:

- Run the contract suite against R2.
- Estimate monthly storage and request cost.
- Keep the self-hosted evaluation as fallback only if managed production
  storage is rejected later.

Do **not** skip Phase 4 entirely. The application can start migration
preparation before the final production choice, but the actual production copy,
cutover, and rollback plan still need a concrete destination.

### Phase 5A - Start migration preparation now

- Take an inventory by bucket, object count, bytes, and object-key prefix.
- Record the largest objects, multipart-heavy objects, and representative media
  samples for validation.
- Verify current content types, object-key patterns, and any metadata that must
  survive migration.
- Prepare the migration tooling and dry-run plan so it can target either AWS S3
  or Cloudflare R2 once Phase 4 is complete.
- Define the final validation checklist now: object count, bytes, spot-check
  downloads, video playback/range checks, and metadata parity.

This phase is safe to start **before** the final production target is chosen.

Current local Phase 5A pilot support:

- `chat-app-backend/docker-compose.yml` now includes:
  - `minio-migration-source` under the `local-migration` profile, pointed by
    default at the old local MinIO data directory
    `chat-app-backend/docker/data/minio`
  - `local-storage-migrator`, a one-shot `rclone`-based copy helper from MinIO
    to RustFS
- `chat-app-backend/Makefile` now includes:
  - `make storage.migration.up`
  - `make storage.migrate.local`

Recommended local migration rehearsal:

1. Keep the application pointed at RustFS as the active local backend.
2. Start the source and target storage services with
   `make storage.migration.up`.
3. Copy the current local MinIO bucket into RustFS with
   `make storage.migrate.local`.
4. Validate object count, total bytes, sample downloads, and video playback
   against RustFS. Exclude `_health/media-processing` from inventory comparisons;
   it is an operational probe, not migrated media.
   `make storage.verify.local` compares the bytes and content type of every
   source object with its RustFS copy. It only reads both buckets, and objects
   that exist only in RustFS are allowed.
5. Keep the MinIO source data available until the RustFS validation passes.

Important local caveat:

- The local migration source defaults to the historical MinIO data path
  `chat-app-backend/docker/data/minio`.
- For smoke tests that should not touch real local data, override
  `LOCAL_MINIO_SOURCE_DATA_DIR` and optionally `LOCAL_MINIO_SOURCE_BUCKET` /
  `LOCAL_RUSTFS_TARGET_BUCKET` before running the migration helper.

Current local pilot result:

- The helper was smoke-tested first against a temporary MinIO source directory
  and temporary buckets.
- After that, the real local MinIO data was copied into RustFS with:
  - `make storage.migrate.local`
- Post-copy bucket inventory matched between local MinIO and RustFS:
  - object count: `88`
  - total bytes: `607538430`
- Content and content-type comparison (2026-12-10, `make storage.verify.local`):
  all 88 source objects match. The command was also run against a temporary copy
  with one object deleted and one content type changed, and it failed on both.

#### Drain upload sessions before changing the stored provider

An unfinished upload session belongs to the store it started on: its presigned
URLs and multipart upload id do not exist on the other one, and copying objects
does not transfer them. Before applying `V18`, or its rollback `U18`:

1. Stop new upload sessions from being prepared. Existing ones may complete.
2. Wait until this query returns `0`. Sessions expire after
   `CHAT_MEDIA_UPLOAD_SESSION_TTL_MINUTES` (15 by default).

   ```sql
   SELECT COUNT(*)
   FROM media_uploads
   WHERE status IN ('UPLOAD_INITIATED', 'UPLOAD_IN_PROGRESS')
     AND expires_at > now();
   ```

3. Block completion requests too
   (`POST /api/media/messages/upload-sessions/{id}/complete`) and wait until
   those already running have finished. Expiry is checked only when a request
   starts, so one that started just in time can still be writing after the query
   returns `0`.
4. Run the final object copy, so that it includes uploads completed while
   waiting.

If a session is cut over anyway, it cannot be completed and the user has to
upload the files again.

Stored provider metadata:

- `message_media` and `media_uploads` record `storage_provider` per row, and
  the backend picks the provider from the row, not from `CHAT_MEDIA_PROVIDER`.
  Copying objects alone leaves old rows on `MINIO`.
- Migration `V18__move_media_storage_provider_to_s3.sql` changes those rows to
  `S3`. Drain upload sessions (above) and copy the objects first, then run the
  migration against the right database (below).
- Do not apply `V18` to an environment whose objects are still only in MinIO,
  including production before its cutover. Plain `make db.migrate` applies it.
- Rollback `down/U18__restore_media_storage_provider_to_minio.sql` moves every
  `S3` row to `MINIO`, including rows created after `V18`. Follow the steps
  below.

#### Run the migration against production

`make db.migrate` uses the address in `pom.xml`, `localhost:5434/chatdb`. For
any other database, call Flyway from `chat-app-backend` and override it:

```sh
read -rs POSTGRES_PASSWORD && export POSTGRES_PASSWORD
./mvnw compile flyway:info \
  -Dflyway.url=jdbc:postgresql://<host>:<port>/<database> \
  -Dflyway.user=<user>
```

Check that the `Database:` line in the output names the production database and
that the pending migrations are the ones you expect. Then run the same command
with `flyway:migrate` in place of `flyway:info`. It applies every pending
migration, not only `V18`.

#### Roll back to MinIO

Objects written after the cutover exist only in the S3 store. `U18` points their
rows at MinIO, so they must be copied back first.

1. Drain upload sessions and completion requests (above).
2. Pause media processing and check that RabbitMQ has no ready or
   unacknowledged jobs, so the worker writes no more objects.
3. Make MinIO writable again and copy the newer objects from the S3 store back to
   it, preserving content type. Validate them by key and size.
4. Run the `U18` SQL by hand against the database.
5. Switch the backend and worker back to MinIO, then resume uploads.

Flyway still records `V18` as applied after a manual `U18`. To cut over again,
run the `V18` SQL by hand.

### Phase 5B - Execute migration after Phase 4 is decided

- Take an inventory by bucket, object count, bytes, and object-key prefix.
- Copy S3-to-S3 with a resumable tool such as `rclone`; preserve content type
  and other required metadata.
- Validate every object by key and size, with checksums where available.
- Use a short write freeze for final delta sync and endpoint cutover, after
  [draining upload sessions](#drain-upload-sessions-before-changing-the-stored-provider). Avoid
  long-lived application dual-write unless zero downtime is a hard requirement;
  dual-write creates partial-failure and reconciliation problems.
- Keep the old store read-only through the rollback window.
- Test rollback before deleting the source data.

#### Cut over an existing media-processing queue

1. Pause new media submissions and wait for in-flight publishers to finish.
   Keep the existing worker on `MINIO`, using the old endpoint, credentials,
   and queue. Check that RabbitMQ has zero **ready** and **unacknowledged**
   media-processing jobs before stopping that worker.
2. Complete the storage copy and validation. Switch the backend and worker to
   the S3-compatible store together. Set `MEDIA_PROCESSING_STORAGE_PROVIDER=S3`
   on the worker, configure its endpoint and credentials, and verify its
   startup probe before resuming uploads.
3. If a `MINIO` job reaches an `S3` worker, the handler reports
   `PROCESSING_FAILED` with `STORAGE_PROVIDER_MISMATCH` in its logs and returns
   normally. RabbitMQ acknowledges that delivery; it is not retried or
   dead-lettered automatically. Recover affected media by submitting a new job
   against the store that actually contains the source object.

The drain is needed for an existing queue, including when moving a local
MinIO installation to RustFS. New local stacks can use `.env.example` as is.

## Operational Concerns

- Object storage redundancy is not a backup. Maintain a separately recoverable
  copy and test restore.
- Pin server images by version and digest and monitor security advisories.
- Configure lifecycle cleanup for abandoned multipart uploads.
- Alert on disk capacity, failed healing/repair, request error rate, latency,
  and incomplete multipart growth.
- Keep presigned URL TTLs short and credentials out of browser-visible config.
- Put TLS in front of every non-local S3 endpoint.
- Estimate video egress separately from storage; playback can dominate cost.
- Test upgrades with old objects and in-progress multipart uploads.

## Confirmed Decisions

- The replacement covers **both local development and production**; MinIO was
  the original baseline in both environments, while local Compose now uses
  RustFS.
- The chosen direction is **RustFS for local development/CI** and a
  **managed S3-compatible provider for production**.
- The production provider is **Cloudflare R2**.
- Existing MinIO objects are durable application data and must be migrated.
- AGPL-3.0 infrastructure is acceptable, so Garage remains eligible.
- A one-time outage of up to 24 hours is tolerable if necessary.
- Production runs on VPS/dedicated hosted servers and has active external
  users.
- Production media currently occupies approximately 100 GB–1 TB.
- Three servers are available for a self-hosted production storage cluster.
- The production VPS is in Asia and most users are in Vietnam/Southeast Asia;
  the exact VPS region still needs to be recorded.
- During final cutover, existing media may remain readable while new uploads
  are paused for up to 30 minutes.
- Capacity and traffic must be measured for the current state and estimated for
  the next 12 months.
- Backup, data residency, encryption/KMS, and disaster recovery are not the
  first selection criteria, but production must still meet the minimum baseline
  below.

## Recommended Availability and Recovery Targets

A 24-hour window is acceptable as an **emergency ceiling** or for a pre-launch
system. It is too long as the normal target for production maintenance because
uploads, images, audio, files, and video playback would be unavailable.

Recommended initial targets for this chat application:

| Measure                                 | Recommended initial target                                                                               |
| --------------------------------------- | -------------------------------------------------------------------------------------------------------- |
| Planned storage maintenance             | No user-visible outage where possible; otherwise no more than 30 minutes per event                       |
| One-time migration cutover              | Bulk copy while MinIO remains online, then no more than 30 minutes of upload write-freeze for final sync |
| Hard migration ceiling                  | 2 hours normally; use the approved 24 hours only if online copy/cutover proves unsafe                    |
| Emergency recovery time objective (RTO) | Restore media service within 4 hours                                                                     |
| Recovery point objective (RPO)          | Lose no more than 24 hours of newly written media                                                        |
| Rollback window                         | Keep old MinIO data read-only for at least 7 days after cutover                                          |

Because the service has active external users, use online bulk copy plus a
short final upload write-freeze. The approved 24-hour window is a contingency,
not the planned outage.

Minimum production baseline even when advanced DR is deferred:

- TLS in transit and provider/storage-level encryption at rest;
- no customer-managed KMS requirement in the first migration;
- one separately recoverable copy of media data;
- at least 7 days of backup/rollback retention, without violating the
  application's configured 60-day media deletion policy;
- a documented restore procedure and one successful restore test before
  deleting the old MinIO copy;
- deploy storage in the same legal region as the application until a specific
  residency requirement is defined.

## Remaining Questions / Measurements

- TODO: Measure current MinIO bucket bytes, object count, largest object, daily
  uploads, monthly downloads/egress, and peak requests.
- TODO: Estimate those measurements at 12 months from expected users and
  growth.
- TODO: Record the exact production VPS provider/region, then compare latency
  and cross-provider transfer charges to APAC R2 and AWS S3 endpoints.
- TODO: For the three self-hosting servers, record disks per server, usable
  capacity, network capacity, and whether they are in independent failure
  domains.
- TODO: Estimate Cloudflare R2 cost and run the contract tests against it.
- TODO: Keep the self-hosted fallback documented in case the managed production
  path is rejected later.
- TODO: After production has moved to R2 and no `MINIO` jobs or rows remain,
  rename the legacy worker names (`media-processing.storage.minio.*`,
  `MEDIA_PROCESSING_MINIO_*`, the `MINIO` provider default and its
  `minioadmin` / `localhost:9100` defaults) to S3 names. They were kept only so
  existing env files and queued jobs keep working.

Proceed with **RustFS locally** and **Cloudflare R2** for production. Answer
these items before the production cutover.

## Sources

Accessed 2026-10-01:

- [MinIO repository and maintenance status](https://github.com/minio/minio)
- [Docker Hub image removal and temporary Quay fallback](https://www.stablebuild.com/blog/minio-images-disappeared-from-docker-hub)
- [RustFS S3 compatibility matrix](https://docs.rustfs.com/en/reference/s3-compatibility)
- [RustFS multi-node production guidance](https://docs.rustfs.com/en/installation/linux/multiple-node-multiple-disk)
- [RustFS 1.0 GA announcement](https://rustfs.com/blog/announcing-rustfs-1-0-0-ga/)
- [RustFS repository feature status](https://github.com/RustFS/RustFS)
- [SeaweedFS S3 API matrix](https://github.com/seaweedfs/seaweedfs/wiki/Amazon-S3-API)
- [SeaweedFS repository](https://github.com/seaweedfs/seaweedfs)
- [SeaweedFS Enterprise feature boundary](https://seaweedfs.com/)
- [Garage introduction and license](https://garagehq.deuxfleurs.fr/intro.html)
- [Garage S3 compatibility](https://deuxfleurs-org-garage-38.mintlify.app/api/s3-compatibility)
- [Garage production deployment guidance](https://garagehq.deuxfleurs.fr/documentation/cookbook/real-world/)
- [Ceph RGW S3 compliance](https://docs.ceph.com/en/squid/dev/radosgw/s3_compliance/)
- [Ceph RGW deployment](https://docs.ceph.com/en/squid/cephadm/services/rgw/)
- [Apache Ozone S3 interface](https://ozone.apache.org/docs/2.0.0/interface/s3.html)
- [Zenko CloudServer repository](https://github.com/scality/cloudserver)
- [AWS S3 presigned URLs](https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-presigned-url.html)
- [Cloudflare R2 presigned URLs](https://developers.cloudflare.com/r2/api/s3/presigned-urls/)
- [Backblaze B2 S3-compatible API](https://www.backblaze.com/docs/cloud-storage-s3-compatible-api)
