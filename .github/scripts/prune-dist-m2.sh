#!/usr/bin/env bash
# Remove the artifacts built by this repository from dist/m2 so that only
# third party downloads are cached between CI runs.
set -ev
rm -rf dist/m2/biz/aQute/bnd dist/m2/org/bndtools
if [[ -d dist/m2 ]]; then
    find dist/m2 -type d -name '*-SNAPSHOT' -prune -exec rm -rf {} +
fi
