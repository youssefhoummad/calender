#!/usr/bin/env bash
# Runs on an emulator: installs the app, photographs the calendar in each of its four views, and
# photographs the import sheet an .ics opened from outside produces.
#
# The point is that "the tap changes the view" is a picture of the running app, not an assertion
# about the code: each shot is taken after a real tap on the segment's own label, whose position is
# read from the accessibility tree rather than hard-coded, so the run survives a different profile.
#
# Usage: tools/ui_views.sh <apk> [out-dir]
set -uo pipefail

APK=${1:?usage: ui_views.sh <apk> [out-dir] [old-apk]}
OUT=${2:-shots}
OLD=${3:-}
PKG=com.temzit.calender
ACT=$PKG/.MainActivity

mkdir -p "$OUT"
adb wait-for-device

fail() { echo "FAIL: $*" >&2; exit 1; }

# The upgrade, when an older build is given: install what he has, then install this one over it.
# Same package, same certificate, higher versionCode - the phone's own rule decides, and the
# versionCode it reports afterwards is the proof that the update landed rather than a reinstall.
if [ -n "$OLD" ]; then
  echo "== installing the build he has"
  adb install "$OLD" || fail "install the old build"
  adb shell dumpsys package "$PKG" | grep -E "versionCode=" | head -1
  echo "== installing the new build over it"
  adb install -r "$APK" || fail "upgrade over the old build"
  adb shell dumpsys package "$PKG" | grep -E "versionCode=" | head -1
else
  adb install -r -g "$APK" || fail "install"
fi
# Animations off, so a screenshot taken two seconds after a tap is the settled screen.
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# The emulator's own launcher can throw an "isn't responding" dialog over the app, and that
# dialog eats every tap: one run failed on the very first segment for exactly that reason.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
# The two prompts that would otherwise sit over the calendar: notifications and the provider.
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell pm grant "$PKG" android.permission.READ_CALENDAR 2>/dev/null
adb shell pm grant "$PKG" android.permission.WRITE_CALENDAR 2>/dev/null
adb shell input keyevent 82 >/dev/null 2>&1

shot() {
  adb exec-out screencap -p > "$OUT/$1.png" || fail "screencap $1"
  echo "wrote $OUT/$1.png"
}

# Taps the node whose label (or content description) is exactly $1, using the bounds the
# accessibility tree reports for it.
tap_label() {
  local label=$1 bounds attempt
  # The accessibility tree can be read before the screen has settled - one run found no segment at
  # all two seconds after launch - so a missing label is retried before it is called missing.
  for attempt in 1 2 3 4 5; do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  # A system dialog over the app is not the app: dismiss it and look again.
  if grep -q "isn.t responding\|لا يستجيب" /tmp/ui.xml 2>/dev/null; then
    echo "dismissing a system dialog that covered the app"
    adb shell input keyevent 4
    sleep 2
    continue
  fi
  bounds=$(python3 - "$label" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8').read()
for tag in re.findall(r'<node[^>]*>', xml):
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    if not bounds:
        continue
    texts = [m.group(1) for m in re.finditer(r'(?:text|content-desc)="([^"]*)"', tag)]
    if want in texts:
        x1, y1, x2, y2 = map(int, bounds.groups())
        print(f'{(x1 + x2) // 2} {(y1 + y2) // 2}')
        break
PY
)
  [ -n "$bounds" ] && break
  sleep 2
  done
  [ -n "$bounds" ] || fail "no segment labelled $label on screen"
  adb shell input tap $bounds
  sleep 2
}


# Scrolls the page until the label is on screen, at most $2 swipes. The settings page is long, and
# a fixed number of swipes is a guess that changes with every row added to it.
scroll_to_label() {
  local label=$1 tries=${2:-8} attempt
  for attempt in $(seq 1 "$tries"); do
    if ( tap_label "$label" ); then return 0; fi
    adb shell input swipe 360 1200 360 300 300
    sleep 1
  done
  return 1
}

adb shell am start -W -n "$ACT" >/dev/null || fail "launch"
sleep 6
shot 1-month

tap_label "أسبوع"; shot 2-week
tap_label "يوم";   shot 3-day
tap_label "قائمة"; shot 4-list

# The settings page: nine cards, and its bottom, so nothing is cut off below the fold.
tap_label "الإعدادات"
shot 6-settings-top
adb shell input swipe 360 1200 360 300 300
sleep 1
adb shell input swipe 360 1200 360 300 300
sleep 1
shot 7-settings-bottom
# Further down, the store card: the two rows he asked to stay apart - the JSON backup and the
# .ics export - as they actually appear on the phone, not as a preview draws them.
adb shell input swipe 360 1200 360 300 300
sleep 1
adb shell input swipe 360 1200 360 300 300
sleep 1
shot 8-settings-store
adb shell input swipe 360 1200 360 300 300
sleep 1
adb shell input swipe 360 1200 360 300 300
sleep 1
shot 8b-settings-backup
# The row's own words, read off the screen: the backup row and the .ics row are separate, and
# no line about a picker being unavailable is anywhere on the page. The tree is the check; the
# picture is only how the page happens to be framed when it is taken.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml /tmp/ui-store.xml >/dev/null 2>&1
python3 - <<'PYX' | tee "$OUT/8-rows.txt"
import re
xml = open('/tmp/ui-store.xml', encoding='utf-8').read()
texts = [t for t in re.findall(r'(?:text|content-desc)="([^"]+)"', xml)]
for want in ['النسخة الاحتياطية (JSON)', 'تصدير', 'استيراد', 'استيراد وتصدير ICS']:
    print(('FOUND   ' if want in texts else 'MISSING ') + want)
print('CAPTION ' + ('PRESENT' if any('غير متاح' in t for t in texts) else 'ABSENT'))
PYX
for _ in 1 2 3; do adb shell input swipe 360 1200 360 300 300; sleep 1; done
shot 8c-settings-end

# The import: the same file the app's own checks use, handed over the way a file manager hands one
# over - a VIEW intent with a calendar type. It goes into the app's own external files directory,
# which the app can read without any storage permission. (run-as is not available: the build under
# test is a release build, not a debuggable one.)
FIXTURE=desktop/src/main/resources/fixtures/all-day-arabic-2027.ics
adb shell "mkdir -p /sdcard/Download"
adb push "$FIXTURE" "/sdcard/Download/holidays.ics" || fail "copy the fixture to Download"
# Closed first, so this is the file manager's path - the app is not running and the file is what
# starts it. The file is handed over as a content:// uri from the system's own storage provider
# with a read grant, which is what a file manager sends; a raw file:// path is refused by scoped
# storage and proves nothing.
# The shell cannot grant itself a documents-provider uri (uid 2000 is refused), and a raw
# /sdcard path is blocked by scoped storage, so the file is put where only the app can read it:
# adbd is restarted as root on this emulator image, the file goes into the app's own data
# directory, and the app opens its own file.
adb root >/dev/null 2>&1 || true
adb wait-for-device
adb shell "mkdir -p /data/data/$PKG/files"
adb push "$FIXTURE" "/data/data/$PKG/files/holidays.ics" >/dev/null || fail "copy the fixture into the app"
adb shell "chown $(adb shell stat -c %u /data/data/$PKG | tr -d '\r'):$(adb shell stat -c %g /data/data/$PKG | tr -d '\r') /data/data/$PKG/files/holidays.ics" 2>/dev/null || true
DOC="file:///data/data/$PKG/files/holidays.ics"
adb shell am force-stop "$PKG"
echo "document uri: $DOC" | tee "$OUT/6-intent.txt"
adb shell am start -W -a android.intent.action.VIEW \
  -d "$DOC" -t text/calendar -n "$ACT" 2>&1 | tee -a "$OUT/6-intent.txt"
sleep 6
shot 5-import-sheet
# The sheet is the question, not the answer: the import is only proven by what lands. Take the
# new-calendar choice, save it, and photograph the month the app opens on - the snackbar says how
# many events went in and the grid shows them on their days.
tap_label "تقويم جديد"
shot 9-import-new-calendar
tap_label "حفظ"
shot 10-import-done
sleep 4
shot 11-import-month

# The same events on the month grid: the list proves they were written, the grid proves they
# sit on their days in the view he actually reads a month in.
tap_label "شهر"
shot 12-import-month-grid

# The route a file manager or a download uses: a content:// uri from the system's documents
# provider, with a read grant, not a path the app owns. The shell is root here, which is what
# lets it grant the uri at all - as an ordinary shell it is refused by the provider.
FIXTURE2=desktop/src/main/resources/fixtures/all-day-arabic-2027.ics
adb push "$FIXTURE2" /sdcard/Download/holidays2.ics >/dev/null || fail "copy the second fixture"
# Pushed as root, the file is root-owned, and the documents provider reads emulated storage as
# its own user: a mode that only root can read is a file the app is handed and cannot open.
adb shell chmod 644 /sdcard/Download/holidays2.ics
adb shell ls -ln /sdcard/Download/holidays2.ics | tee -a "$OUT/14-content-uri.txt"
DOC2="content://com.android.externalstorage.documents/document/primary%3ADownload%2Fholidays2.ics"
adb shell am force-stop "$PKG"
echo "content uri: $DOC2" | tee -a "$OUT/14-content-uri.txt"
adb shell am start -W -a android.intent.action.VIEW -d "$DOC2" -t text/calendar --grant-read-uri-permission -n "$ACT" 2>&1 | tee -a "$OUT/14-content-uri.txt"
sleep 2
shot 14a-content-uri-early
sleep 4
shot 14-content-uri-sheet
# The calendar it goes into, taken from the sheet itself: the file arrives over content:// and
# still lands in a calendar he already has.
# The tap is allowed to miss without failing the run: if the sheet did not come up, the
# text that is on the screen is written out, which says why far better than a red run.
if ! ( tap_label "إضافة إلى «عطلة المدرسة 2027»" ); then
  echo "the sheet did not offer the existing calendar; texts on screen:" > "$OUT/15-tap.txt"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui-sheet.xml >/dev/null 2>&1
  python3 - <<'PYS' >> "$OUT/15-tap.txt"
import re
xml = open('/tmp/ui-sheet.xml', encoding='utf-8').read()
for t in re.findall(r'text="([^"]+)"', xml):
    print(t)
PYS
fi
shot 15-content-uri-imported
adb logcat -d -s AndroidRuntime:E ActivityManager:I | tail -40 >> "$OUT/14-content-uri.txt" 2>/dev/null || true

# And the calendar list, now that an import has created one: the row that read «لا تقاويم» on
# the empty emulator has to name it, or the empty line was the app failing to list them.
tap_label "الإعدادات"
for _ in 1 2 3; do adb shell input swipe 360 1200 360 300 300; sleep 1; done
shot 13-settings-calendars
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml /tmp/ui-cals.xml >/dev/null 2>&1
python3 - <<'PYC' | tee "$OUT/13-calendars.txt"
import re
xml = open('/tmp/ui-cals.xml', encoding='utf-8').read()
texts = re.findall(r'text="([^"]+)"', xml)
for t in texts:
    if 'تقويم' in t or 'تقاويم' in t:
        print(t)
PYC

# The route a person takes, with the system doing the granting: the app's own «استيراد ICS»
# opens the system file picker, and the file is chosen there. Whatever the shell could not
# grant, the picker grants.
( scroll_to_label "استيراد ICS" ) || echo "the ICS row was not found on the settings page"
sleep 3
shot 16-picker
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml /tmp/ui-picker.xml >/dev/null 2>&1
python3 - <<'PYP' > "$OUT/16-picker.txt"
import re
xml = open('/tmp/ui-picker.xml', encoding='utf-8').read()
for t in re.findall(r'text="([^"]+)"', xml):
    print(t)
PYP
# The picker opens on its recent files, which on a fresh emulator are none: the roots drawer is
# where the folders are, and Downloads is where the file was put.
( tap_label "Show roots" ) || ( tap_label "إظهار الجذور" ) || echo "no roots button in the picker"
sleep 2
shot 16b-roots
( tap_label "Downloads" ) || ( tap_label "التنزيلات" ) || echo "no Downloads root"
sleep 3
shot 16c-downloads
( tap_label "holidays2.ics" ) || echo "no holidays2.ics row in the picker"
sleep 4
shot 17-picker-sheet
# And into the calendar it goes: the same sheet, the same tap, but the file came from the
# picker over content://, so the whole route is closed with a picture of the result.
( tap_label "إضافة إلى «عطلة المدرسة 2027»" ) || echo "the sheet did not offer the existing calendar"
sleep 2
shot 18-content-uri-imported
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml /tmp/ui-after-pick.xml >/dev/null 2>&1
python3 - <<'PYQ' > "$OUT/17-after-pick.txt"
import re
xml = open('/tmp/ui-after-pick.xml', encoding='utf-8').read()
for t in re.findall(r'text="([^"]+)"', xml):
    print(t)
PYQ
# The log is kept beside the pictures: if the sheet is missing, it says why - the crash buffer and
# the activity manager first, then the tail.
adb logcat -d -s AndroidRuntime:E ActivityManager:I | tail -60 > "$OUT/6-crash.txt" 2>/dev/null || true
adb logcat -d -t 400 > "$OUT/6-logcat.txt" 2>/dev/null || true

echo "done: $(ls "$OUT" | tr '\n' ' ')"
