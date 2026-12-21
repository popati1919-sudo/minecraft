#!/usr/bin/env bash
set -euo pipefail
mode="${1:?choose floodgate or native}"
[[ "$mode" == floodgate || "$mode" == native ]]
root="$(cd "$(dirname "$0")" && pwd)"
source "$root/upstream.env"
work="$(mktemp -d)"
out="$root/results/$mode"
mkdir -p "$out"
exec > >(tee "$out/build.log") 2>&1
trap 'status=$?; echo "exit=$status" >> "$out/status.txt"; rm -rf "$work"' EXIT
printf 'mode=%s\nEduGeyser=%s\nEduFloodgate=%s\nGeyser26.4=%s\nFloodgate26.4=%s\n' "$mode" "$EDUGEYSER_SHA" "$EDUFLOODGATE_SHA" "$GEYSER_264_SHA" "$FLOODGATE_264_SHA" > "$out/status.txt"
checkout() {
  local url="$1" sha="$2" dest="$3"
  git clone --no-checkout "$url" "$dest"
  git -C "$dest" checkout --detach "$sha"
}
checkout https://github.com/EduGeyser/EduGeyser.git "$EDUGEYSER_SHA" "$work/geyser"
checkout https://github.com/EduGeyser/EduFloodgate.git "$EDUFLOODGATE_SHA" "$work/floodgate"
git -C "$work/floodgate" apply --check "$root/patches/floodgate-26.4.patch"
git -C "$work/floodgate" apply "$root/patches/floodgate-26.4.patch"
git -C "$work/floodgate" diff > "$out/floodgate-applied.diff"
if [[ "$mode" == native ]]; then
  # Use the official 26.4.1 implementation, not a fake protocol/version bump.
  # Stop at conflicts rather than deleting Education codecs, identity or transport.
  git -C "$work/geyser" remote add upstream https://github.com/GeyserMC/Geyser.git
  git -C "$work/geyser" fetch upstream "$GEYSER_264_SHA"
  if ! git -C "$work/geyser" -c user.name="Larry SMP CI" -c user.email="ci@example.invalid" merge --no-commit --no-ff "$GEYSER_264_SHA"; then
    git -C "$work/geyser" status --short > "$out/geyser-merge-status.txt"
    git -C "$work/geyser" diff --name-only --diff-filter=U > "$out/geyser-conflicts.txt"
    git -C "$work/geyser" diff --cc > "$out/geyser-conflicts.diff"
    echo "Native port needs manual conflict resolution; no compatible jar claimed." | tee -a "$out/status.txt"
    exit 2
  fi
  git -C "$work/geyser" diff --cached --stat > "$out/geyser-merge-stat.txt"
fi
git -C "$work/geyser" submodule update --init --recursive
git -C "$work/floodgate" submodule update --init --recursive
cd "$work/geyser"
# The common module contains Education data types shared by Floodgate.
version="$(sed -n 's/^version=//p' gradle.properties)"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-SNAPSHOT)?$ ]]
./gradlew --no-daemon :common:publishToMavenLocal :core:test :velocity:build
cd "$work/floodgate"
# Match the actual locally compiled Education common version.
python3 - "$version" <<'PY'
import pathlib,re,sys
p=pathlib.Path("build-logic/src/main/kotlin/Versions.kt")
s,n=re.subn(r'const val geyserVersion = "[^"]+"', 'const val geyserVersion = "'+sys.argv[1]+'"', p.read_text())
assert n==1
p.write_text(s)
PY
./gradlew --no-daemon :spigot:build :velocity:build
# Archive the original license notices alongside jars, and keep experimental labels.
mkdir -p "$out/jars"
cp "$work/geyser/LICENSE" "$out/jars/EduGeyser-LICENSE"
cp "$work/floodgate/LICENSE" "$out/jars/EduFloodgate-LICENSE"
cp "$work/geyser/bootstrap/velocity/build/libs/EduGeyser-Velocity.jar" "$out/jars/"
cp "$work/floodgate/spigot/build/libs/edufloodgate-spigot.jar" "$work/floodgate/velocity/build/libs/edufloodgate-velocity.jar" "$out/jars/"
(cd "$out/jars"; sha256sum *.jar > SHA256SUMS)
echo "Compilation complete, runtime compatibility NOT verified." >> "$out/status.txt"
