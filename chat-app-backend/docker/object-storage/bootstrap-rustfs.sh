#!/bin/sh
set -eu

endpoint="${RUSTFS_ENDPOINT:-http://rustfs:9000}"
bucket="${CHAT_MEDIA_S3_BUCKET:-chat-media}"
region="${CHAT_MEDIA_S3_REGION:-us-east-1}"
cors_file="${RUSTFS_CORS_FILE:-/bootstrap/rustfs-cors.json}"

aws_s3api() {
  aws --endpoint-url "${endpoint}" --region "${region}" s3api "$@"
}

echo "Waiting for RustFS API at ${endpoint}..."
attempts=0
max_attempts="${RUSTFS_BOOTSTRAP_MAX_ATTEMPTS:-60}"
until aws_s3api list-buckets >/dev/null 2>&1; do
  attempts=$((attempts + 1))
  if [ "${attempts}" -ge "${max_attempts}" ]; then
    echo "RustFS API at ${endpoint} was not ready after ${max_attempts} attempts." >&2
    exit 1
  fi
  sleep 2
done

if aws_s3api head-bucket --bucket "${bucket}" >/dev/null 2>&1; then
  echo "Bucket ${bucket} already exists."
else
  echo "Creating bucket ${bucket}..."
  aws_s3api create-bucket --bucket "${bucket}" >/dev/null
fi

probe_key="_health/media-processing"
if ! aws_s3api head-object --bucket "${bucket}" --key "${probe_key}" >/dev/null 2>&1; then
  echo "Creating worker startup probe ${probe_key} in ${bucket}..."
  aws_s3api put-object --bucket "${bucket}" --key "${probe_key}" >/dev/null
fi

echo "Applying CORS policy from ${cors_file}..."
aws_s3api put-bucket-cors \
  --bucket "${bucket}" \
  --cors-configuration "file://${cors_file}" >/dev/null

echo "Verifying applied CORS policy..."
cors_policy="$(aws_s3api get-bucket-cors --bucket "${bucket}")"
for origin in \
  "http://localhost:3000" \
  "http://127.0.0.1:3000" \
  "http://localhost:9010" \
  "http://127.0.0.1:9010"
do
  if ! printf '%s\n' "${cors_policy}" | grep -q "${origin}"; then
    echo "CORS policy for ${bucket} is missing origin ${origin}." >&2
    exit 1
  fi
done
for method in GET PUT HEAD; do
  if ! printf '%s\n' "${cors_policy}" | grep -q "\"${method}\""; then
    echo "CORS policy for ${bucket} is missing method ${method}." >&2
    exit 1
  fi
done

echo "RustFS bucket bootstrap completed."
