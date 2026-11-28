#!/bin/bash
# Runs every unit test of the app's pure-Java logic on a desktop JDK 11+ (no Android needed).
# Usage: bash tools/run_tests.sh      (from the project root, needs: java, keytool)
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$ROOT/MediaHub/app/src/main/java/com/example/mediahub"
W="$(mktemp -d)"; mkdir -p "$W/com/example/mediahub" "$W/android/content/res" "$W/out"
cp "$SRC"/{M3uPlaylistParser,TrustBundle,SettingsModel,UpdateChecker,Net}.java "$W/com/example/mediahub/"
cp "$ROOT"/tools/*Test.java "$W/com/example/mediahub/"
# minimal stand-ins for the two Android classes that Net.java mentions
cat > "$W/android/content/Context.java" <<'J'
package android.content;
public abstract class Context { public android.content.res.AssetManager getAssets(){return null;} }
J
cat > "$W/android/content/res/AssetManager.java" <<'J'
package android.content.res;
public final class AssetManager { public java.io.InputStream open(String n) throws java.io.IOException { return null; } }
J
cd "$W"
# test certificates: a self-signed server, and a private CA that signs a server certificate
P="-storetype PKCS12 -storepass changeit -keypass changeit"
keytool -genkeypair -alias s -keyalg RSA -keysize 2048 -validity 2 -dname "CN=localhost" -ext san=dns:localhost -keystore ks.p12 $P 2>/dev/null
keytool -genkeypair -alias ca  -keyalg RSA -keysize 2048 -validity 3 -dname "CN=Test Root CA" -ext bc:c -keystore ca.p12 $P 2>/dev/null
keytool -genkeypair -alias srv -keyalg RSA -keysize 2048 -validity 3 -dname "CN=localhost" -keystore srv.p12 $P 2>/dev/null
keytool -certreq -alias srv -keystore srv.p12 -file srv.csr $P 2>/dev/null
keytool -gencert -alias ca -keystore ca.p12 -infile srv.csr -outfile srv.crt -ext san=dns:localhost -validity 3 -rfc $P 2>/dev/null
keytool -exportcert -alias ca -keystore ca.p12 -rfc -file ca.pem $P 2>/dev/null
keytool -importcert -alias ca -file ca.pem -keystore srv.p12 -noprompt $P 2>/dev/null
keytool -importcert -alias srv -file srv.crt -keystore srv.p12 $P 2>/dev/null
cp "$ROOT/MediaHub/app/src/main/assets/cacerts.pem" real.pem
javac -nowarn -d out $(find . -name '*.java') 2>&1 | grep -v '^Note' || true
for t in M3uParserTest SettingsModelTest TlsLenientTest TrustBundleTest UpdateCheckerTest; do
  echo "=== $t"; java -cp out com.example.mediahub.$t 2>&1 | grep -v JAVA_TOOL | grep -E "FAIL|PASSED|FAILED" || true
done
rm -rf "$W"
