#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Collect unmodified source files by commit without running third-party code or build scripts.
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
out="$tmp/sources"
mkdir "$out"
git archive --prefix=id4-studio/ --format=tar.gz HEAD > "$out/id4-studio.tar.gz"
cp OFFLINE.md "$out/"
cp app/src/main/assets/NBT-Evo-ID4-1.7.2-beta-manual.zip "$out/"
echo "$(git rev-parse HEAD)  ID4 Studio" > "$out/REVISIONS"

source_archive() {
  local repo="$1" rev="$2" name="$3"
  shift 3
  git init -q --bare "$tmp/$name"
  git -C "$tmp/$name" fetch -q --no-tags --depth=1 "https://github.com/$repo.git" "$rev"
  test "$(git -C "$tmp/$name" rev-parse 'FETCH_HEAD^{commit}')" = "$rev"
  git -C "$tmp/$name" archive --prefix="$name/" --format=tar.gz "$rev" -- "$@" > "$out/$name.tar.gz"
  echo "$rev  $repo" >> "$out/REVISIONS"
}
source_archive cars-done/NBT-EVO-ID4-AACP 55ecde617c2fc496a0893a643c98ee1f75e1bea6 cars-done \
  app BUILDING.md INSTALL.md NOTICE.md LICENSE.md LICENSE-GPL-3.0.txt GPL-PERMISSIONS.md \
  THIRD-PARTY-LICENSES.txt installer/make_zip.py installer/make_package.py installer/manual.txt installer/README.md
source_archive Mbed-TLS/mbedtls 068ff080b369adfac81509f9b57b2afabaf82dc5 mbedtls-3.6.7
source_archive LoupVaillant/Monocypher 0d85f98c9d9b0227e42cf795cb527dff372b40a4 monocypher-4.0.2
source_archive lwip-tcpip/lwip 77dcd25a72509eb83f72b033d219b1d40cd8eb95 lwip-2.2.1
source_archive xiph/opus ddbe48383984d56acd9e1ab6a090c54ca6b735a6 opus-1.5.2
source_archive FreewareAdvancedAudio/faad2 673a22a3c7c33e96e2ff7aae7c4d2bc190dfbf92 faad2-2.11.2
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
