#!/usr/bin/env bash
# Install the exact XcodeGen release that generates the committed
# ios/OK200.xcodeproj. Different releases write different project files, so an
# unpinned `brew install xcodegen` makes CI report drift nobody introduced.
#
# To move to a new release, update both values, regenerate, and commit the
# project together with this file. Generate from a checkout directory named
# `web-server-chrome`: XcodeGen records that folder name in the project.
set -euo pipefail

version="2.49.1"
sha256="85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b"

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 <install-directory>" >&2
  exit 2
fi

mkdir -p "$1"
install_dir="$(cd "$1" && pwd)"
download_dir="$(mktemp -d)"
trap 'rm -rf "$download_dir"' EXIT

curl --fail --silent --show-error --location --retry 3 \
  --output "$download_dir/xcodegen.zip" \
  "https://github.com/yonaskolb/XcodeGen/releases/download/$version/xcodegen.zip"
echo "$sha256  $download_dir/xcodegen.zip" | shasum -a 256 --check --quiet
unzip -q -o "$download_dir/xcodegen.zip" -d "$install_dir"

"$install_dir/xcodegen/bin/xcodegen" --version >&2
echo "$install_dir/xcodegen/bin"
