#!/usr/bin/env bash
# Builds every service for amd64 and arm64 and pushes the images to Docker Hub.
# IMAGE_TAG can hold more than one tag, separated by spaces.
set -euo pipefail
cd "$(dirname "$0")/.."

DOCKERHUB_USERNAME="${DOCKERHUB_USERNAME:-slubambo}"
IMAGE_TAG="${IMAGE_TAG:-latest}"
PLATFORMS="${PLATFORMS:-linux/amd64,linux/arm64}"
BUILDER_NAME="${BUILDER_NAME:-multiarch}"

docker buildx inspect "$BUILDER_NAME" >/dev/null 2>&1 || docker buildx create --name "$BUILDER_NAME" >/dev/null

# Every folder with an application is a service
for config in */src/main/resources/application.yml; do
  service="${config%%/*}"
  tags=()
  for tag in $IMAGE_TAG; do
    tags+=(-t "$DOCKERHUB_USERNAME/springboot-ms-$service:$tag")
  done
  docker buildx build --builder "$BUILDER_NAME" --platform "$PLATFORMS" \
    --build-arg "SERVICE=$service" \
    "${tags[@]}" --push .
done
