#!/usr/bin/env bash
# Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
# yuphy IDE for macOS and Linux: the first start builds the program, the next ones just open it.
#
#   ./start.sh [folder]      open the program (and a project)
#   ./start.sh --rebuild     build it again
#   ./start.sh --installer   make an installer: .dmg on macOS, .deb on Linux
#   ./start.sh --run         run from the sources without packaging
#   ./start.sh --build-only  build and do not open
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

rebuild=no
installer=no
run=no
only=no
rest=()
for a in "$@"; do
  case "$a" in
    --rebuild) rebuild=yes ;;
    --installer) installer=yes ;;
    --run) run=yes ;;
    --build-only) only=yes ;;
    -h | --help) sed -n '4,9p' launchers/start.sh | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) if [ -d "$OLDPWD/$a" ]; then rest+=("$(cd "$OLDPWD/$a" && pwd)"); else rest+=("$a"); fi ;;
  esac
done

case "$(uname -s)" in
  Darwin) os=mac; app="build/compose/binaries/main/app/yuphy.app"; start="$app/Contents/MacOS/yuphy" ;;
  Linux) os=linux; app="build/compose/binaries/main/app/yuphy"; start="$app/bin/yuphy" ;;
  *) echo "This script is for macOS and Linux. On Windows run start.bat."; exit 1 ;;
esac
if [ "$os" = linux ] && [ "$(locale charmap 2>/dev/null)" != UTF-8 ] && [ "$(LC_ALL=C.UTF-8 locale charmap 2>/dev/null)" = UTF-8 ]; then
  export LC_ALL=C.UTF-8
fi
case "$(uname -m)" in
  x86_64 | amd64) arch=x64 ;;
  arm64 | aarch64) arch=aarch64 ;;
  *) echo "yuphy IDE runs on x64 and arm64 computers, this one is $(uname -m)."; exit 1 ;;
esac

# A JDK from 21 to 25 with a compiler and jpackage.
suits() {
  [ -x "$1/bin/javac" ] && [ -x "$1/bin/jpackage" ] || return 1
  local v
  v=$("$1/bin/javac" -version 2>&1 | sed -n 's/^javac \([0-9]*\).*/\1/p')
  [ -n "$v" ] && [ "$v" -ge 21 ] && [ "$v" -le 25 ]
}

own_jdk() {
  local d
  for d in .jdk/*/Contents/Home .jdk/*; do
    if suits "$d"; then (cd "$d" && pwd); return 0; fi
  done
  return 1
}

find_jdk() {
  local d
  own_jdk && return 0
  if [ -n "${JAVA_HOME:-}" ] && suits "$JAVA_HOME"; then echo "$JAVA_HOME"; return 0; fi
  if [ "$os" = mac ] && [ -x /usr/libexec/java_home ]; then
    d=$(/usr/libexec/java_home -v 21 2>/dev/null || true)
    if [ -n "$d" ] && suits "$d"; then echo "$d"; return 0; fi
  fi
  if command -v javac >/dev/null 2>&1; then
    d=$(javac -J-XshowSettings:properties -version 2>&1 | sed -n 's/^ *java\.home = //p' | head -n 1)
    if [ -n "$d" ] && suits "$d"; then echo "$d"; return 0; fi
  fi
  return 1
}

download_jdk() {
  local url="https://api.adoptium.net/v3/binary/latest/21/ga/$os/$arch/jdk/hotspot/normal/eclipse"
  echo "Java 21 was not found. Downloading it into this folder (about 200 MB)…"
  rm -rf .jdk.part
  mkdir -p .jdk.part .jdk
  if command -v curl >/dev/null 2>&1; then
    curl -fL --retry 3 --progress-bar -o .jdk.part/jdk.tar.gz "$url"
  elif command -v wget >/dev/null 2>&1; then
    wget -O .jdk.part/jdk.tar.gz "$url"
  else
    echo "Neither curl nor wget was found. Install one of them or a JDK 21, and start again."
    exit 1
  fi
  tar -xzf .jdk.part/jdk.tar.gz -C .jdk
  rm -rf .jdk.part
}

prepare_jdk() {
  if ! jdk=$(find_jdk); then
    download_jdk
    jdk=$(own_jdk) || { echo "The downloaded Java does not start. Install a JDK 21 by hand and start again."; exit 1; }
  fi
  export JAVA_HOME="$jdk"
}

gradle() {
  if ! bash ./gradlew --no-daemon --console=plain "$@"; then
    echo
    echo "The build has failed: the reason is above, after \"What went wrong\"."
    echo "If it is about the network, the build needs repo.maven.apache.org, dl.google.com, plugins.gradle.org"
    echo "and services.gradle.org. Behind a proxy, see \"Proxy\" in README.md."
    exit 1
  fi
}

if [ "$run" = yes ]; then
  prepare_jdk
  gradle run ${rest[@]+"--args='${rest[0]}'"}
  exit 0
fi

if [ "$installer" = yes ]; then
  prepare_jdk
  echo "Making an installer…"
  gradle packageDistributionForCurrentOS
  echo "Ready:"
  find build/compose/binaries/main -name '*.dmg' -o -name '*.deb'
  exit 0
fi

# what the program was built from: after an update it is built again by itself
mark=build/.built
sources=$(find src icons build.gradle.kts package.json -type f -exec cksum {} + | LC_ALL=C sort | cksum)
if [ ! -x "$start" ] || [ "$(cat "$mark" 2>/dev/null || true)" != "$sources" ]; then rebuild=yes; fi
if [ "$rebuild" = yes ]; then
  prepare_jdk
  echo "Building yuphy IDE. The first time takes several minutes: Gradle downloads what it needs."
  gradle createDistributable
  echo "$sources" >"$mark"
fi

[ "$only" = no ] || exit 0
echo "Opening yuphy IDE…"
if [ "$os" = mac ]; then
  open -n "$app" ${rest[@]+--args "${rest[@]}"}
else
  nohup "$start" ${rest[@]+"${rest[@]}"} >/dev/null 2>&1 &
fi
