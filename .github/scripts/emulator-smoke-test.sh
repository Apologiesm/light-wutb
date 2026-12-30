#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner on the booted emulator.
set -uo pipefail

APK="android/app/build/outputs/apk/release/app-x86_64-release.apk"
PKG="com.lightwutb.app"
OUT="emulator-artifacts"
mkdir -p "$OUT"

fail() {
  echo "FAIL: $1"
  adb exec-out screencap -p > "$OUT/smoke-screenshot.png" 2>/dev/null || true
  adb logcat -d -v threadtime > "$OUT/logcat.txt" 2>/dev/null || true
  echo "----- last logcat lines -----"
  tail -n 150 "$OUT/logcat.txt" 2>/dev/null || true
  exit 1
}

echo "== Installing $APK =="
adb install -r -t "$APK" || fail "adb install failed"

echo "== Preparing emulator =="
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 82 >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb logcat -c || true

echo "== Launching $PKG/.MainActivity =="
adb shell am start -W -n "$PKG/.MainActivity" | tee "$OUT/launch.txt"

echo "== Waiting 25s for WebView, YouTube, Rust engine and watch stats =="
sleep 25

echo "== Capturing screenshot, logcat and process state =="
# Resolve PID before heavy dumps; pidof/adb can be flaky on CI emulators.
resolve_pid() {
  local pid=""
  pid="$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r\n' || true)"
  if [ -z "$pid" ]; then
    pid="$(adb shell pidof -s "$PKG" 2>/dev/null | tr -d '\r\n' || true)"
  fi
  if [ -z "$pid" ]; then
    pid="$(adb shell ps -A 2>/dev/null | awk -v pkg="$PKG" '$NF==pkg {print $2; exit}' | tr -d '\r\n' || true)"
  fi
  if [ -z "$pid" ]; then
    pid="$(adb shell "ps | grep \" $PKG$\" | awk '{print \$2}' | head -n 1" 2>/dev/null | tr -d '\r\n' || true)"
  fi
  printf '%s' "$pid"
}

PID="$(resolve_pid)"
adb exec-out screencap -p > "$OUT/smoke-screenshot.png" || echo "WARN: screenshot capture failed"
adb logcat -d -v threadtime > "$OUT/logcat.txt" || true
adb shell dumpsys activity activities > "$OUT/activities.txt" 2>/dev/null || true

if [ -z "$PID" ]; then
  PID="$(resolve_pid)"
fi
echo "$PID" > "$OUT/pid.txt"
if [ -z "$PID" ]; then
  # Last-resort: confirm the process was alive during the smoke window via logcat.
  if grep -qE "LightWutb(WebView|AdBlock|Stats).*" "$OUT/logcat.txt" && \
     ! grep -A6 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG" && \
     ! grep -q ">>> $PKG <<<" "$OUT/logcat.txt"; then
    echo "WARN: pid lookup failed but LightWutb logs are present and no crash markers found; continuing smoke assertions"
    PID="unknown"
  else
    fail "$PKG is not running after launch"
  fi
else
  echo "PASS: $PKG is alive (pid $PID)"
fi

if grep -A6 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG"; then
  fail "FATAL EXCEPTION / AndroidRuntime crash in $PKG"
fi
if grep -q ">>> $PKG <<<" "$OUT/logcat.txt"; then
  fail "native crash signal (tombstone) for $PKG"
fi
if grep -q "LightWutbCrash" "$OUT/logcat.txt"; then
  fail "CrashCatcher recorded an uncaught exception"
fi
echo "PASS: zero FATAL EXCEPTION / AndroidRuntime / native crashes"

if grep -qE "LightWutbAdBlock.*Rust adblock engine ready=true" "$OUT/logcat.txt"; then
  echo "PASS: Rust adblock engine initialized (native .so loaded)"
else
  grep -nE "LightWutbAdBlock|light_wutb_adblock|UnsatisfiedLinkError" "$OUT/logcat.txt" || true
  fail "Rust adblock engine did not report ready=true"
fi

if grep -qE "LightWutbAdBlock.*Rust adblock self-test block=true" "$OUT/logcat.txt"; then
  echo "PASS: Rust adblock JNI self-test blocked doubleclick.net"
else
  fail "Rust adblock JNI self-test did not pass"
fi

if grep -qE "LightWutbWebView.*Page finished: https://[^ ]*youtube\.com" "$OUT/logcat.txt"; then
  echo "PASS: WebView finished loading a YouTube page"
else
  grep -nE "LightWutbWebView" "$OUT/logcat.txt" || true
  fail "WebView did not finish loading YouTube"
fi

echo "== Checking usage stats via logcat =="
if grep -qE "LightWutbStats.*Screen time tracked:" "$OUT/logcat.txt"; then
  echo "PASS: foreground screen time is being tracked"
else
  # Best-effort fallback for debuggable builds.
  STATS="$(adb shell run-as "$PKG" cat shared_prefs/light_wutb_stats.xml 2>/dev/null | tr -d '\r' || true)"
  echo "$STATS" > "$OUT/stats.xml"
  if echo "$STATS" | grep -qE 'name="screen_seconds" value="[1-9][0-9]*"'; then
    echo "PASS: foreground screen time is being tracked (prefs)"
  else
    echo "$STATS"
    fail "screen time was not tracked"
  fi
fi

echo "== Verifying video & Shorts tracking via WebView DevTools Protocol =="
if [ -z "$PID" ] || [ "$PID" = "unknown" ]; then
  PID="$(resolve_pid)"
fi
if [ -z "$PID" ]; then
  fail "could not resolve $PKG PID for WebView DevTools forwarding"
fi
adb forward tcp:9222 "localabstract:webview_devtools_remote_${PID}" || fail "adb forward to WebView devtools socket failed"
CDP_VENV="/tmp/light-wutb-cdp-venv"
python3 -m venv "$CDP_VENV" || fail "python venv creation failed"
"$CDP_VENV/bin/pip" install --quiet websocket-client || fail "pip install websocket-client failed"
"$CDP_VENV/bin/python" .github/scripts/verify-watch-stats.py || fail "watch stats CDP verification failed"
sleep 2
adb logcat -d -v threadtime > "$OUT/logcat.txt" || true
STATS2="$(adb shell run-as "$PKG" cat shared_prefs/light_wutb_stats.xml 2>/dev/null | tr -d '\r' || true)"
echo "$STATS2" > "$OUT/stats-after-watch.xml"
if grep -qE "LightWutbWebView.*Tracked video: smokevid0001" "$OUT/logcat.txt" \
   && grep -qE "LightWutbWebView.*Tracked short: smokeshort0002" "$OUT/logcat.txt"; then
  echo "PASS: videos_watched and shorts_watched tracked via youtube_clean.js -> LightWutbTracker"
elif echo "$STATS2" | grep -qE 'name="videos_watched" value="[1-9][0-9]*"' \
   && echo "$STATS2" | grep -qE 'name="shorts_watched" value="[1-9][0-9]*"'; then
  echo "PASS: videos_watched and shorts_watched tracked (prefs fallback)"
else
  echo "$STATS2"
  grep -nE "LightWutbWebView" "$OUT/logcat.txt" || true
  fail "video/Shorts watch stats were not tracked"
fi

if grep -qE "LightWutbWebView.*Blocked ad/tracker request" "$OUT/logcat.txt"; then
  echo "PASS: live ad/tracker request was blocked during the smoke test"
else
  echo "NOTE: no live ad/tracker request was logged in the 25s window (Rust JNI self-test already proved blocking)"
fi

echo "== Light Wutb log lines =="
grep -E "LightWutb" "$OUT/logcat.txt" | tail -n 30 || true
echo "SMOKE TEST PASSED"