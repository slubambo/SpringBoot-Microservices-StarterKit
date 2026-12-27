#!/usr/bin/env bash
# Builds every service for amd64 and arm64 and pushes the images to Docker Hub.
# IMAGE_TAG can hold more than one tag, separated by spaces. Each image comes with a list of what is
# in it, and a note of how it was built. IMAGE_DIGESTS can name a file to write the digests to.
set -euo pipefail
cd "$(dirname "$0")/.."

DOCKERHUB_USERNAME="${DOCKERHUB_USERNAME:-slubambo}"
IMAGE_TAG="${IMAGE_TAG:-latest}"
PLATFORMS="${PLATFORMS:-linux/amd64,linux/arm64}"
BUILDER_NAME="${BUILDER_NAME:-multiarch}"

metadata="$(mktemp)"
trap 'rm -f "$metadata"' EXIT

docker buildx inspect "$BUILDER_NAME" >/dev/null 2>&1 || docker buildx create --name "$BUILDER_NAME" >/dev/null

# Every folder with an application is a service
for config in */src/main/resources/application.yml; do
  service="${config%%/*}"
  tags=()
  for tag in $IMAGE_TAG; do
    tags+=(-t "$DOCKERHUB_USERNAME/springboot-ms-$service:$tag")
  done
  docker buildx build --builder "$BUILDER_NAME" --platform "$PLATFORMS" \
    --build-arg "SERVICE=$service" --sbom=true --provenance=mode=max --metadata-file "$metadata" \
    "${tags[@]}" --push .
  if [ -n "${IMAGE_DIGESTS:-}" ]; then
    digest="$(sed -nE 's/.*"containerimage.digest": *"sha256:([0-9a-f]{64})".*/\1/p' "$metadata")"
    [ -n "$digest" ] || { echo "There is no digest for $service." >&2; exit 1; }
    echo "$digest  docker.io/$DOCKERHUB_USERNAME/springboot-ms-$service" >> "$IMAGE_DIGESTS"
  fi
done
