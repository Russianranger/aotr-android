#!/bin/bash
# Compiles the app's unpacker for a computer, into "classes", and fetches the libraries it uses into "libs".
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir -p classes libs
for jar in org/tukaani/xz/1.12/xz-1.12.jar org/apache/commons/commons-compress/1.28.0/commons-compress-1.28.0.jar \
           commons-io/commons-io/2.20.0/commons-io-2.20.0.jar org/apache/commons/commons-lang3/3.18.0/commons-lang3-3.18.0.jar \
           org/json/json/20240303/json-20240303.jar; do
    curl -sSfL --retry 3 -o "libs/$(basename $jar)" "https://repo1.maven.org/maven2/$jar"
done
javac --release 8 -nowarn -d classes -cp "libs/*" app/src/main/java/com/aotr/launcher/core/*.java tools/installers/*.java
