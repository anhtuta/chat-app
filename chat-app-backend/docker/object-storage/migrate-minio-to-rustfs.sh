#!/bin/sh
set -euo pipefail

source_endpoint="${MINIO_SOURCE_ENDPOINT:-http://minio-migration-source:9000}"
source_bucket="${MINIO_SOURCE_BUCKET:-chat-media}"
source_region="${MINIO_SOURCE_REGION:-us-east-1}"
source_access_key="${MINIO_SOURCE_ACCESS_KEY:-minioadmin}"
source_secret_key="${MINIO_SOURCE_SECRET_KEY:-minioadmin}"

target_endpoint="${RUSTFS_TARGET_ENDPOINT:-http://rustfs:9000}"
target_bucket="${RUSTFS_TARGET_BUCKET:-chat-media}"
target_region="${RUSTFS_TARGET_REGION:-us-east-1}"
target_access_key="${RUSTFS_TARGET_ACCESS_KEY:-rustfslocal}"
target_secret_key="${RUSTFS_TARGET_SECRET_KEY:-rustfslocalsecret}"

config_file="/tmp/rclone.conf"

cat >"${config_file}" <<EOF
[source]
type = s3
provider = Minio
env_auth = false
access_key_id = ${source_access_key}
secret_access_key = ${source_secret_key}
endpoint = ${source_endpoint}
region = ${source_region}
force_path_style = true

[target]
type = s3
provider = Minio
env_auth = false
access_key_id = ${target_access_key}
secret_access_key = ${target_secret_key}
endpoint = ${target_endpoint}
region = ${target_region}
force_path_style = true
EOF

# `verify` mode: compare the two buckets without writing to either.
# Every source object must exist on the target with the same bytes and content type.
# Objects that exist only on the target are allowed (uploads made after the copy).
if [ "${1:-}" = "verify" ]; then
  # The bootstrap probe is operational data, not migrated media.
  exclude="_health/**"

  # Writes one "key -> content type" line per object. Both values stay JSON-encoded, so a
  # content type with quoted parameters (codecs="...") is compared in full.
  list_content_types() {
    rclone lsjson --config "${config_file}" --recursive --files-only --exclude "${exclude}" "$1" >/tmp/listing.json
    sed -n 's/^{"Path":"\(.*\)","Name":.*"MimeType":"\(\([^"\\]\|\\.\)*\)".*/\1 -> \2/p' /tmp/listing.json >"$2"
  }

  list_content_types "source:${source_bucket}" /tmp/source.types
  list_content_types "target:${target_bucket}" /tmp/target.types
  source_count="$(wc -l </tmp/source.types)"
  if [ "${source_count}" -eq 0 ]; then
    echo "FAIL: no objects found in source bucket ${source_bucket}." >&2
    exit 1
  fi

  status=0

  echo "Comparing content of ${source_count} source objects (downloads both copies)..."
  rclone check --config "${config_file}" --download --one-way --exclude "${exclude}" \
    "source:${source_bucket}" "target:${target_bucket}" || status=1

  echo "Comparing content types..."
  if grep -Fxv -f /tmp/target.types /tmp/source.types >/tmp/mismatched.types; then
    echo "Source objects whose content type is missing or different on the target:" >&2
    cat /tmp/mismatched.types >&2
    status=1
  fi

  if [ "${status}" -eq 0 ]; then
    echo "PASS: ${source_count} source objects match on content and content type."
  else
    echo "FAIL: source and target differ, see above." >&2
  fi
  exit "${status}"
fi

echo "Verifying source bucket ${source_bucket} on ${source_endpoint}..."
rclone lsf --config "${config_file}" "source:${source_bucket}" >/dev/null

echo "Ensuring target bucket ${target_bucket} exists on ${target_endpoint}..."
rclone mkdir --config "${config_file}" "target:${target_bucket}"

echo "Copying objects from ${source_bucket} to ${target_bucket}..."
rclone copy \
  --config "${config_file}" \
  --metadata \
  --transfers 8 \
  --checkers 16 \
  "source:${source_bucket}" \
  "target:${target_bucket}"

echo "Local MinIO -> RustFS migration completed."
