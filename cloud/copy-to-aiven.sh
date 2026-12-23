#!/bin/bash
# Copies the app's database from this Mac to the online database (Aiven).
# The local database is only read. The online one must still be empty (the copy refuses to overwrite).
# Usage, from the project folder:   bash cloud/copy-to-aiven.sh
set -e
cd "$(dirname "$0")/.."
if [ ! -d target/libs ] || [ ! -d target/classes ]; then
  echo "Building the app first..."
  /Applications/NetBeans/java/maven/bin/mvn -q -o package -Dmaven.test.skip=true
fi
echo "Paste Aiven's \"Service URI\" (it starts with mysql://), then press Enter."
echo "(Nothing appears while you paste: it holds the password.)"
read -rs RDV_TARGET_URI
echo
export RDV_TARGET_URI
java -cp "target/classes:target/libs/*" dao.DbCopy
