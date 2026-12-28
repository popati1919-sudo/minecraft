#!/usr/bin/env bash
# EduFloodgate edu.13 + GeyserMC/Floodgate #694 (MIT). Only Paper changes.
set -euo pipefail
cd edu-src
upstream=822957f856c8321a8dd53c6a2902db9b17286a31
src=spigot/src/main/java/org/geysermc/floodgate/util
replace_source() {
  local file="$src/$1.java"
  test "$(git hash-object "$file")" = "$2"
  curl --retry 3 -fsSL "https://raw.githubusercontent.com/GeyserMC/Floodgate/$upstream/$file" -o "$file"
  test "$(git hash-object "$file")" = "$3"
}
replace_source ClassNames b9662481af75f614c83832cec65d49b45ca05733 6bf02e756c77c5ec26708aa268aa70eda41ec245
replace_source ProxyUtils d9d7791dab38b642065a5cb51463fa3cb9fb1813 13a30126741fc5e65a5364514a38f6505ca505cf
chmod +x gradlew
./gradlew --no-daemon :spigot:build
jar=$(find spigot/build/libs -maxdepth 1 -name '*floodgate-spigot.jar' -print -quit)
test -s "$jar"
unzip -tq "$jar"
javap -classpath "$jar" -c -p org.geysermc.floodgate.util.ClassNames > "$RUNNER_TEMP/edu-paper.txt"
grep -F startOfflineClientVerification "$RUNNER_TEMP/edu-paper.txt"
grep -F bungeeCord "$RUNNER_TEMP/edu-paper.txt"
mkdir -p ../edu-fix
cp "$jar" ../edu-fix/edufloodgate-paper.jar
cp LICENSE ../edu-fix/LICENSE.txt
