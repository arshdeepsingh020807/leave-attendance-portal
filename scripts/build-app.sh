#!/usr/bin/env bash
# Builds the production jar with the single-page app bundled, exactly as the Dockerfile does.
# Set MVN to override the Maven command (default: the wrapper).
set -euo pipefail
cd "$(dirname "$0")/.."
npm --prefix frontend run build
rm -rf backend/src/main/resources/static
mkdir -p backend/src/main/resources/static
cp -R frontend/dist/. backend/src/main/resources/static/
(cd backend && ${MVN:-./mvnw} -B -q -DskipTests package)
echo "Built backend/target/leavedesk.jar"
