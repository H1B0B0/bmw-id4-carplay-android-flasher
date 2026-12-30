#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Reuse the exact source snapshot from our own release. Never run third-party scripts.
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
out="$tmp/sources"
mkdir "$out"
git archive --prefix=id4-studio/ --format=tar.gz HEAD > "$out/id4-studio.tar.gz"
cp OFFLINE.md "$out/"
cp app/src/main/assets/NBT-Evo-ID4-1.7.2-beta-manual.zip "$out/"
echo "$(git rev-parse HEAD)  ID4 Studio" > "$out/REVISIONS"

test "$#" -eq 1
test "$(sha256sum < "$1" | cut -d' ' -f1)" = 8e2c763ac4c64a9df5d09ce033e444f57c670cd595ce592ac4908e7270d1cf34
for name in cars-done mbedtls-3.6.7 monocypher-4.0.2 lwip-2.2.1 opus-1.5.2 faad2-2.11.2; do
  tar -xOf "$1" "sources/$name.tar.gz" > "$out/$name.tar.gz"
done
tar -xOf "$1" sources/REVISIONS | tail -n +2 >> "$out/REVISIONS"
grep -Fx '55ecde617c2fc496a0893a643c98ee1f75e1bea6  cars-done/NBT-EVO-ID4-AACP' "$out/REVISIONS"
(
  cd "$out"
  tar -tzf cars-done.tar.gz > "$tmp/list"
  grep -Fx cars-done/app/tools/nosdk/prepare_carplay_deps.py "$tmp/list"
  if grep -q '^cars-done/installer/assets/' "$tmp/list"; then exit 1; fi
  for archive in *.tar.gz; do gzip -t "$archive"; done
  sha256sum *.tar.gz *.zip OFFLINE.md REVISIONS > SHA256SUMS
  sha256sum -c SHA256SUMS
)
tar --sort=name --owner=0 --group=0 --numeric-owner --mtime='@0' -cf ID4-Studio-Sources.tar -C "$tmp" sources
sha256sum ID4-Studio-Sources.tar > ID4-Studio-Sources.tar.sha256
