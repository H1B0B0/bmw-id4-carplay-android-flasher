#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Supply the original, unmodified ZIP from the corresponding source bundle.
set -eu
test "$#" -eq 1
test "$(wc -c < "$1")" -eq 3171886
test "$(sha256sum < "$1" | cut -d' ' -f1)" = 48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5
sh checks/run.sh "$1"
mkdir -p app/src/main/assets
cp "$1" app/src/main/assets/NBT-Evo-ID4-1.7.2-beta-manual.zip
