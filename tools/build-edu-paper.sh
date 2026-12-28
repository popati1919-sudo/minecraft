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
# Preserve the official Education fork, including its bundled libraries.
mkdir -p ../edu-build/src/main/java
curl --retry 3 -fsSL 'https://github.com/EduGeyser/EduFloodgate/releases/download/v2.2.5-edu.13/edufloodgate-spigot.jar' -o ../edu-build/base.jar
cd ../edu-build
echo 'ba035b59f5bd824c06cb6eb819b0875fe4ef06e7275fae3609514e2e5f194a85  base.jar' | sha256sum -c -
cp ../edu-src/"$src"/{ClassNames,ProxyUtils}.java src/main/java/
sed -i 's/^import com.google.common.base.Preconditions;/import org.geysermc.floodgate.shadow.com.google.common.base.Preconditions;/' src/main/java/ClassNames.java
echo "rootProject.name='edu-paper-compat'" > settings.gradle
cat > build.gradle <<'END'
plugins { id 'java' }
repositories {
    mavenCentral()
    maven { url='https://repo.papermc.io/repository/maven-public/' }
    maven { url='https://libraries.minecraft.net/' }
}
dependencies {
    compileOnly files('base.jar')
    compileOnly 'io.papermc.paper:paper-api:26.4.1.build.+'
    compileOnly 'com.mojang:authlib:1.5.21'
    compileOnly 'io.netty:netty-transport:4.1.118.Final'
    compileOnly 'com.google.code.findbugs:jsr305:3.0.2'
    compileOnly 'org.checkerframework:checker-qual:3.49.2'
}
compileJava.options.compilerArgs.add('-proc:none')
END
gradle --no-daemon compileJava
cp base.jar fixed.jar
jar uf fixed.jar -C build/classes/java/main .
jar=fixed.jar
test -s "$jar"
unzip -tq "$jar"
javap -classpath "$jar" -c -p org.geysermc.floodgate.util.ClassNames > "$RUNNER_TEMP/edu-paper.txt"
grep -F startOfflineClientVerification "$RUNNER_TEMP/edu-paper.txt"
grep -F bungeeCord "$RUNNER_TEMP/edu-paper.txt"
mkdir -p ../edu-fix
cp "$jar" ../edu-fix/edufloodgate-paper.jar
cp ../edu-src/LICENSE ../edu-fix/LICENSE.txt
