#!/usr/bin/env bash
# Copyright (c) 2026 Commonwealth Scientific and Industrial Research Organisation (CSIRO).
# SPDX-License-Identifier: EPL-2.0
#
# Downloads the FHIR packages listed in tests/org.eclipse.epsilon.emc.fhir.test/scripts/fhir-packages.txt into the local FHIR package cache
# ($FHIR_PACKAGE_CACHE, default ~/.fhir/packages) in the layout the HAPI/FHIR core package
# cache manager expects (<id>#<version>/package/...). Packages already present are skipped.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LIST="${1:-$HERE/fhir-packages.txt}"
CACHE="${FHIR_PACKAGE_CACHE:-$HOME/.fhir/packages}"
REGISTRY="${FHIR_PACKAGE_REGISTRY:-https://packages.fhir.org}"

mkdir -p "$CACHE"
while read -r line; do
  [[ -z "${line// }" ]] && continue
  case "$line" in \#*) continue ;; esac
  pv="${line//[[:space:]]/}"
  id="${pv%%#*}"
  version="${pv#*#}"
  dir="$CACHE/$pv"
  if [[ -d "$dir/package" ]]; then
    echo "have  $pv"
    continue
  fi
  echo "fetch $pv"
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL --retry 3 --retry-delay 2 --max-time 300 "$REGISTRY/$id/$version" -o "$tmp/pkg.tgz"
  mkdir -p "$tmp/out/package"
  tar -xzf "$tmp/pkg.tgz" -C "$tmp/out/package" --strip-components=1
  rm -rf "$dir"
  mv "$tmp/out" "$dir"
  rm -rf "$tmp"
done < "$LIST"
