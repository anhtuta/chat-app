#!/usr/bin/env bash
# Runs a Playwright suite or the Gatling smoke simulation on a disposable stack: build, start, migrate, seed, test, tear down.
# Usage: run-ephemeral.sh smoke|mutate|multi|gatling   (see docs/testing/execution-policy.md)
set -euo pipefail

suite="${1:-}"
case "$suite" in
  smoke) tag="@smoke" ;;
  mutate) tag="@mutate" ;;
  multi) tag="@multi_instance" ;;
  gatling) ;;
  *) echo "Usage: $0 smoke|mutate|multi|gatling" >&2; exit 2 ;;
esac

root="$(cd "$(dirname "$0")/../.." && pwd)"
project="chat-e2e"

# The seeders connect with this password (SeedConstants).
export POSTGRES_PASSWORD=5555

# The empty env file keeps the developer's .env out of the stack.
compose() {
  docker compose -p "$project" --project-directory "$root/chat-app-backend" --env-file /dev/null \
    -f "$root/chat-app-backend/docker-compose.yml" -f "$root/chat-app-backend/docker-compose.e2e.yml" \
    --profile multi-instance "$@"
}

# Ports are fixed, so only one ephemeral stack can run at a time.
existing="$(compose ps -aq)"
if [ -n "$existing" ]; then
  echo "An ephemeral stack already exists: another run is active, or one was killed before teardown." >&2
  echo "If no run is active, remove it with: docker compose -p $project down -v" >&2
  exit 1
fi

teardown() {
  status=$?
  trap - EXIT
  if [ "$status" -ne 0 ]; then
    echo "❌ Ephemeral run failed; last app logs:"
    compose logs --tail 100 instance-1 instance-2 || true
  fi
  echo "🧹 Removing the ephemeral stack..."
  compose down -v --remove-orphans || status=1
  exit "$status"
}
trap teardown EXIT

if [ "$suite" != "gatling" ]; then
  # No-op when the browser is already installed. CI runners also need its system libraries.
  (cd "$root/e2e" && pnpm exec playwright install ${CI:+--with-deps} chromium)
fi

echo "🔨 Building frontend..."
(cd "$root/chat-app-frontend" && pnpm run build)

echo "🚀 Starting the ephemeral stack..."
compose up -d --build --wait instance-1

for seeder in UserSeeder GroupSeeder MessageSeeder; do
  echo "🌱 Running $seeder..."
  compose exec -T -e SEED_DB_URL=jdbc:postgresql://postgres:5432/chatdb instance-1 \
    java -cp app.jar -Dloader.main="com.hello.seed.$seeder" \
    org.springframework.boot.loader.launch.PropertiesLauncher
done

if [ "$suite" = "gatling" ]; then
  echo "🧪 Running the Gatling smoke simulation..."
  cd "$root/gatling"
  GATLING_BASE_URL=http://localhost:19010 mvn -B -ntp gatling:test \
    -Dgatling.simulationClass=com.hello.chatapp.performance.simulation.ChatAppHttpSmokeSimulation
  exit
fi

export E2E_BASE_URL=http://localhost:19010 E2E_SKIP_WEBSERVER=1
if [ "$suite" != "smoke" ]; then
  export E2E_ALLOW_MUTATION=1
fi
if [ "$suite" = "multi" ]; then
  compose up -d --build --wait instance-2
  export E2E_MULTI_INSTANCE=1 E2E_SECOND_BASE_URL=http://localhost:19011
fi

echo "🧪 Running $tag tests..."
cd "$root/e2e"
pnpm test --grep "$tag"
