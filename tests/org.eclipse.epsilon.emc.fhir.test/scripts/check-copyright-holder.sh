#!/usr/bin/env bash
#
# Fails while the copyright-holder placeholder is still present in any FHIR EMC
# source file. The placeholder @@COPYRIGHT-HOLDER@@ is deliberately left in the
# EPL-2.0 headers until the copyright holder is confirmed (pending Michael
# Lawley's answer — see openspec change epsilon-upstream-integration). Once the
# holder is known, replace every occurrence and this check will pass.
#
# Usage:  bash releng/check-fhir-copyright-holder.sh
# Exit:   0 if no placeholder remains, 1 (with a file list) if it does.

set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
TOKEN='@@COPYRIGHT-HOLDER@@'

# Search the FHIR EMC modules only.
mapfile -t hits < <(grep -rl --include='*.java' -- "$TOKEN" \
    "$HERE/plugins/org.eclipse.epsilon.emc.fhir" \
    "$HERE/plugins/org.eclipse.epsilon.emc.fhir.logical" \
    "$HERE/plugins/org.eclipse.epsilon.emc.fhir.conformance" \
    "$HERE/plugins/org.eclipse.epsilon.emc.fhir.dt" \
    "$HERE/plugins/org.eclipse.epsilon.emc.fhir.doc" \
    "$HERE/tests/org.eclipse.epsilon.emc.fhir.test" 2>/dev/null || true)

if [ "${#hits[@]}" -gt 0 ]; then
    echo "ERROR: copyright-holder placeholder '$TOKEN' still present in ${#hits[@]} file(s):" >&2
    for f in "${hits[@]}"; do echo "  $f" >&2; done
    echo "Replace the placeholder with the confirmed copyright holder, then re-run." >&2
    exit 1
fi

echo "OK: no '$TOKEN' placeholder remains in the FHIR EMC sources."
exit 0
