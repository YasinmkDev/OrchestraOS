#!/usr/bin/env bash
# OrchestraOS — manual test-APK pipeline (NO Gradle).
# kotlinc -> d8 -> aapt2 -> zipalign -> apksigner, raw SDK tools only.
# Exists because this VM kills the Gradle daemon; on a normal machine use Gradle.
#
# Scope of this test binary (be honest about it):
# - All non-Compose sources are compiled and dexed for real.
# - Real jars in the dex: kotlin-stdlib, kotlinx-coroutines, androidx core/core-ktx.
# - The Firebase AI Logic / App Check boundary is compiled against API-shaped
#   stubs (the real SDK ships as AARs that only Gradle merges, and the app
#   needs a google-services.json that is not in the repo). Cloud routing is
#   therefore INERT in this binary; perception, PII masking, UI compilation,
#   action execution and speech input are the real code.
# - The Compose MainActivity is excluded, so this APK has NO launcher UI.
#   Enable the agent via Settings > Accessibility > OrchestraOS.
set -euo pipefail

PROJ="$(cd "$(dirname "$0")/.." && pwd)"
TOOLS="$HOME/workspace/tools"
BT="$TOOLS/android-sdk/build-tools/35.0.0"  # 34.0.0's d8 (R8 8.2.2-dev) crashes on androidx core 1.15 classes
AJ="$TOOLS/android-sdk/platforms/android-34/android.jar"
export JAVA_HOME="$TOOLS/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC="$TOOLS/kotlin22/kotlinc/bin/kotlinc"
STUBS="$PROJ/tools/stubs"
OUT="$PROJ/build/manual"
DEPS="$OUT/deps"
COROUTINES="$DEPS/kotlinx-coroutines-core-jvm-1.9.0.jar"

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res-compiled" "$OUT/deps-x" "$DEPS"

# 0) Fetch binary dependencies if missing (everything lives under the
#    project build dir — /tmp is wiped between VM sessions).
[ -f "$DEPS/core-1.15.0.aar" ] || curl -sL -o "$DEPS/core-1.15.0.aar" \
  https://dl.google.com/dl/android/maven2/androidx/core/core/1.15.0/core-1.15.0.aar
[ -f "$DEPS/core-ktx-1.15.0.aar" ] || curl -sL -o "$DEPS/core-ktx-1.15.0.aar" \
  https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/1.15.0/core-ktx-1.15.0.aar
[ -f "$DEPS/annotation-1.9.1.jar" ] || curl -sL -o "$DEPS/annotation-1.9.1.jar" \
  https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.9.1/annotation-1.9.1.jar
[ -f "$COROUTINES" ] || curl -sL -o "$COROUTINES" \
  https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar

# 1) Extract classes.jar from the real androidx AARs.
for aar in core core-ktx; do
  mkdir -p "$OUT/deps-x/$aar"
  (cd "$OUT/deps-x/$aar" && unzip -qo "$DEPS/$aar-1.15.0.aar" classes.jar)
done
CORE_JAR="$OUT/deps-x/core/classes.jar"
COREKTX_JAR="$OUT/deps-x/core-ktx/classes.jar"
ANNOT_JAR="$DEPS/annotation-1.9.1.jar"

# 2) Test-variant manifest: add package attr, drop the Compose launcher activity.
python3 - "$PROJ/app/src/main/AndroidManifest.xml" "$OUT/AndroidManifest.xml" <<'PY'
import re, sys
src = open(sys.argv[1]).read()
src = src.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
                  '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.osactionagent">')
src = re.sub(r'<activity[^>]*android:name="\.MainActivity".*?</activity>', '', src, flags=re.S)
launcher = '''<activity android:name=".LauncherActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    '''
src = src.replace('</application>', launcher + '</application>')
open(sys.argv[2], 'w').write(src)
print("test manifest written")
PY

# 3) Classpath compilation (kotlinc 2.2.21) — app sources (minus Compose) + Firebase stubs.
find "$PROJ/app/src/main/java" -name '*.kt' ! -name 'MainActivity.kt' > "$OUT/sources.txt"
"$KOTLINC" \
  "$STUBS/StubGms.kt" "$STUBS/StubTasksAwait.kt" "$STUBS/StubFirebase.kt" \
  "$STUBS/StubAiType.kt" "$STUBS/StubAi.kt" "$STUBS/StubAppCheck.kt" \
  @"$OUT/sources.txt" \
  -cp "$AJ:$COROUTINES:$CORE_JAR:$COREKTX_JAR:$ANNOT_JAR" \
  -include-runtime -d "$OUT/app.jar"
echo "kotlinc OK -> $OUT/app.jar"

# 4) Dexing (d8, min-api 29).
"$BT/d8" --min-api 29 --lib "$AJ" --output "$OUT/dex" \
  "$OUT/app.jar" "$COROUTINES" "$CORE_JAR" "$COREKTX_JAR" 2>&1 | grep -v "^Warning" | head -20 || true
ls -la "$OUT/dex/classes.dex"

# 5) Resources + manifest packaging (aapt2).
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$OUT/res-compiled/res.zip"
"$BT/aapt2" link -I "$AJ" --manifest "$OUT/AndroidManifest.xml" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code 1 --version-name "0.1.0-test" \
  -o "$OUT/base.apk" "$OUT/res-compiled/res.zip"
echo "aapt2 link OK -> $OUT/base.apk"

# 6) Add dex -> unaligned archive (the deliverable name from the mandate).
cp "$OUT/base.apk" "$OUT/OrchestraOS-unaligned.apk"
(cd "$OUT/dex" && zip -q "$OUT/OrchestraOS-unaligned.apk" classes.dex)
echo "unaligned APK -> $OUT/OrchestraOS-unaligned.apk"

# 7) Align + debug-sign -> final test APK in the workspace root.
"$BT/zipalign" -f -p 4 "$OUT/OrchestraOS-unaligned.apk" "$OUT/OrchestraOS-aligned.apk"
"$BT/apksigner" sign \
  --ks "$TOOLS/debug.keystore" --ks-pass pass:android \
  --ks-key-alias androiddebugkey --key-pass pass:android \
  --out "$HOME/workspace/OrchestraOS-test.apk" "$OUT/OrchestraOS-aligned.apk"
echo "signed -> $HOME/workspace/OrchestraOS-test.apk"

# 8) Verify.
"$BT/apksigner" verify --print-certs "$HOME/workspace/OrchestraOS-test.apk" | head -3
"$BT/aapt2" dump badging "$HOME/workspace/OrchestraOS-test.apk" | head -6
ls -la "$HOME/workspace/OrchestraOS-test.apk"
