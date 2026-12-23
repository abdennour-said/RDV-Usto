#!/bin/bash
# Builds the macOS installer of RDV USTO: dist/RDV USTO-1.0.dmg (open it, drag the app to Applications).
# Run from the project folder:   bash installer/build-mac.sh
# Needs: JDK 17+ with jpackage (the JDK NetBeans uses), Maven (the one inside NetBeans works).
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home)}"
MVN="${MVN:-/Applications/netbeans/java/maven/bin/mvn}"
[ -x "$MVN" ] || MVN=mvn

echo "1/3  Building the application jar and its libraries…"
"$MVN" -q -o package -DskipTests

echo "2/3  Gathering the files…"
rm -rf target/installer && mkdir -p target/installer/input dist
cp target/rdv-usto-1.0-SNAPSHOT.jar target/libs/*.jar target/installer/input/
# Touch ID helper (Swift, universal: Apple Silicon and Intel). Rebuilt when swiftc is there (Xcode Command
# Line Tools), otherwise the copy already in native/mac/bin is used.
if command -v swiftc >/dev/null; then
  T="$(mktemp -d)"
  swiftc -O -target arm64-apple-macos11  native/mac/RdvTouchID.swift -o "$T/arm"
  swiftc -O -target x86_64-apple-macos11 native/mac/RdvTouchID.swift -o "$T/x86"
  mkdir -p native/mac/bin && lipo -create "$T/arm" "$T/x86" -output "native/mac/bin/RDV USTO" && rm -rf "$T"
fi
mkdir -p target/installer/input/touchid
cp "native/mac/bin/RDV USTO" target/installer/input/touchid/ && chmod +x "target/installer/input/touchid/RDV USTO"

echo "3/3  Making the app and the disk image (about one minute)…"
# Only the Java modules the app uses: a smaller app (jdk.localedata = French and Arabic dates,
# jdk.crypto.ec = secure connections to the AI services, java.naming / java.management = MySQL driver).
"$JAVA_HOME/bin/jpackage" \
  --type dmg \
  --name "RDV USTO" \
  --app-version 1.0 \
  --vendor "USTO-MB" \
  --description "Portail de rendez-vous de l'USTO-MB" \
  --input target/installer/input \
  --main-jar rdv-usto-1.0-SNAPSHOT.jar \
  --main-class com.mycompany.rdv.usto.RdvUsto \
  --icon "installer/mac/RDV USTO.icns" \
  --resource-dir installer/mac \
  --mac-package-identifier dz.usto.rdv \
  --add-modules java.base,java.desktop,java.net.http,java.prefs,java.sql,java.naming,java.management,java.logging,jdk.httpserver,jdk.unsupported,jdk.localedata,jdk.charsets,jdk.crypto.ec,jdk.accessibility \
  --java-options "--enable-native-access=ALL-UNNAMED -Dapple.awt.application.name=RDV\ USTO -Dfile.encoding=UTF-8" \
  --dest dist

echo
echo "Done: dist/RDV USTO-1.0.dmg"
echo "The installed app reads its database settings from ~/.rdv-usto/db.properties (see db.properties.example)."
