#!/usr/bin/env bash
# Looks for known vulnerabilities in the images of the gateway and the services, including those in
# Java and the operating system. Fails when there is a serious one that an update would fix.
#
#   docker compose --profile '*' build --pull && ./scripts/scan-images.sh   # images on this computer
#   ./scripts/scan-images.sh --published                                    # images on Docker Hub
#
# What counts as serious, and which vulnerabilities to accept, is in .grype.yaml.
set -euo pipefail
cd "$(dirname "$0")/.."

# The scanner is named by its digest, so nobody can put something else in its place. It cannot
# reach Docker itself, and only sees the one image that it has to look at.
SCANNER="anchore/grype:v0.124.0@sha256:4a04a5aa499cf7b31034a7a64adc098d642ab35b76535db878503dfacf8e9a77"

case "${1:-}" in
  "" | --published) ;;
  *) echo "Usage: $0 [--published]" >&2; exit 1 ;;
esac

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

vulnerable=""
scanned=0
for image in $(docker compose --profile '*' config --images | grep /springboot-ms- | sort -u); do
  printf '\n== %s\n' "$image"
  if [ "${1:-}" = --published ] && ! docker pull -q "$image" >/dev/null; then
    echo "Skipped, because it is not on Docker Hub."
    continue
  fi
  docker save -o "$work/image.tar" "$image"
  chmod 644 "$work/image.tar"
  # The list of known vulnerabilities is downloaded once, and kept in a volume
  result=0
  docker run --rm -v "$work/image.tar:/image.tar:ro" -v "$PWD/.grype.yaml:/.grype.yaml:ro" \
    -v grype-vulnerabilities:/.cache/grype "$SCANNER" --quiet --config /.grype.yaml docker-archive:/image.tar \
    > "$work/result.txt" || result=$?
  case "$result" in
    0) echo "Fine." ;;
    2) grep -E '^NAME| (High|Critical) ' "$work/result.txt"; vulnerable="$vulnerable $image" ;;
    *) cat "$work/result.txt"; echo "The scan itself did not work." >&2; exit 1 ;;
  esac
  scanned=$((scanned + 1))
done

[ "$scanned" -gt 0 ] || { echo "There were no images to scan." >&2; exit 1; }
if [ -n "$vulnerable" ]; then
  printf '\nThese have serious vulnerabilities that an update would fix:\n'
  printf '  %s\n' $vulnerable
  echo "docs/security.md says what to do."
  exit 1
fi
printf '\nNo serious vulnerabilities that an update would fix.\n'
