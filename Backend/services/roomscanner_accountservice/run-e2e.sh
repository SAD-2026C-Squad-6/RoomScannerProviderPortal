#!/usr/bin/env bash
# Runs the end-to-end test against a throwaway Postgres and Redis. Needs Docker; your dev databases are not touched.
set -euo pipefail
cd "$(dirname "$0")"

postgres=account-e2e-postgres
redis=account-e2e-redis
trap 'docker rm -f "$postgres" "$redis" >/dev/null 2>&1 || true' EXIT

docker run -d --rm --name "$postgres" -e POSTGRES_PASSWORD=e2e -p 127.0.0.1::5432 postgres:16-alpine >/dev/null
docker run -d --rm --name "$redis" -p 127.0.0.1::6379 redis:7-alpine >/dev/null

port() { docker port "$1" "$2" | head -1 | sed 's/.*://'; }

E2E_POSTGRES_PORT=$(port "$postgres" 5432) E2E_REDIS_PORT=$(port "$redis" 6379) \
    ./mvnw test -Dtest=SSORegistrationE2ETest
