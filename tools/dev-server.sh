#!/usr/bin/env bash
# dev server for horizons-lite sources
cd "$(dirname "$0")/.." || exit 1
python3 -m http.server 8421
# open http://localhost:8421/app/  (or assemble first: python3 scripts/assemble.py)
