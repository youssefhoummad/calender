# تقويم — handover

An Arabic-first calendar for one user (the owner). Kotlin + Jetpack Compose, Android app plus a
desktop harness that renders screenshots and runs the check suite. Everything here is the working
tree as it stood on 19 Dec 2026, at version 0.5.0 (versionCode 53). 0.4.44 differs only in the two
system bars and the pinned clock in SC1, both described below.

There is no git history in this archive; the tree is the state, not the story.

## Toolchain

    export JAVA_HOME=~/jdk17
    export PATH=$JAVA_HOME/bin:$PATH
    export LANG=C.UTF-8
    export ANDROID_HOME=~/android-sdk
    export ANDROID_SDK_ROOT=~/android-sdk
    GRADLE=~/gradle/gradle-8.9/bin/gradle
    AAPT2=~/android-sdk/build-tools/35.0.0/aapt2
    APKSIGNER=~/android-sdk/build-tools/35.0.0/apksigner

No network is needed once the SDK and Gradle are in place. The app module is `:app` (Android),
the harness is `:desktop` (JVM, Compose Desktop).

## Run the checks

    $GRADLE :desktop:installDist
    ./desktop/build/install/desktop/bin/desktop scenario /tmp/checks/report.txt

About 60 seconds, 254 checks, one line each: `PASS | ID | title | detail` or `FAIL | …`. Exit code
is 0 either way, so read the log, do not trust the exit code. A build is not ready to send unless
the log ends with 254 passes and no FAIL.

Faster loop while editing: `$GRADLE :desktop:run --args="scenario /tmp/checks/report.txt"` works
but costs about 115s because it pays Gradle startup; prefer `installDist` then the binary.

## Render screenshots

    ./desktop/build/install/desktop/bin/desktop shots /tmp/shots

Writes every named shot as PNG at 1080 px wide (phone size, density 3). The shot helper lives in
`desktop/src/main/kotlin/com/temzit/calender/shots/Main.kt`:

    shot(name, dark, widthDp, heightDp, fontScale, alarms, backup) { state to route }

* `fontScale` is Android's font-size setting: 1.0 default, 1.3 largest. Anything that must not
  break at large text has to be rendered at 1.3 and looked at.
* `heightDp` taller than the phone lets a long list render in one frame (the settings and import
  shots use 2200). Those frames are 6600 px tall and any viewer shrinks them to ~2000, which
  averages 1px Arabic strokes into the background and makes a correct screen look washed out. For
  delivery, crop the region at 1:1 with PIL instead of shipping the tall frame; that is how the
  import and month-grid renders were shown.
* Single-purpose tools: `desktop k4probe <cycles>` (back-press attribution probe, see K4),
  `desktop fieldtest`, `desktop icon`.

## Build a release

    # 1. bump: app/build.gradle.kts — taqwimVersionName and versionCode
    # 2. checks
    $GRADLE :desktop:installDist && ./desktop/build/install/desktop/bin/desktop scenario /tmp/checks/report.txt
    # 3. apk
    $GRADLE :app:assembleDebug        # ~90s cold, ~40s warm
    cp app/build/outputs/apk/debug/app-debug.apk /downloads/taqwim/taqwim-<version>-debug.apk
    # 4. source zip (exclude build output)
    zip -qr /downloads/taqwim/taqwim-<version>-source.zip . -x '*/build/*' 'build/*' '.gradle/*' '.git/*'
    # 5. hashes and identity
    sha256sum /downloads/taqwim/taqwim-<version>-debug.apk /downloads/taqwim/taqwim-<version>-source.zip
    $AAPT2 dump badging /downloads/taqwim/taqwim-<version>-debug.apk | head -1
    $APKSIGNER verify --print-certs /downloads/taqwim/taqwim-<version>-debug.apk | head -2

Send the APK and the source zip as real attachments, never as paths in prose. The signing
certificate must match the previous build or the update will not install in place.

**Signing.** Release builds are signed with a keystore that is kept outside this tree, at a
stable path on the build box, and its passwords are in the owner's vault: a source archive never
carries it and a rebuild signs with the same certificate. The build reads a properties file
(mode 600, outside the source tree) named by `TAQWIM_RELEASE_KEYSTORE_PROPERTIES`. Without it a
release build comes out unsigned rather than falling back to a debug key, which is deliberate.

Since 0.5.0 the app is `com.temzit.calender` under its own key, so it installs as a new app and
does not update the old `app.taqwim` build in place.

## Strings (0.5.0)

Every word the app shows lives in `app/src/android/res/values/strings.xml`: single `<string>`
entries for sentences and labels, and `<string-array>` entries for the tables (Gregorian months,
Hijri months, full and short weekday names). Nothing Arabic is written in a Kotlin file any more
except two things that are not UI text: the sample event titles in `data/SampleData.kt`, which are
fixture data for the checks and renders now that a first run seeds nothing, and the PRODID line of
an exported .ics file, which is file format.

The build task `generateStrings` reads that XML and writes three tables from it in one pass:
`StrKeys` (the key constants both modules compile against), `StrAndroidIds` (key → `R.string` /
`R.array`, app module) and `StrDesktopValues` / `StrDesktopArrays` (the harness, which has no
Android resources). `Strings.install(...)` is called once per process - from `MainActivity` with
the real resources, from the harness with the generated tables - and `str(key, args...)` fills
positional placeholders. A counted sentence is therefore one resource, not a sentence assembled in
code, and the checks render exactly the text the APK ships.

## Flags and defaults

* `TaqwimState.searchLayout` — default `SearchLayout.FieldFirst`. `Scoped` and `Current` are kept
  and reachable through this flag so they can be rendered; she chose the field-first one. Do not
  delete the others without her word.
* `TaqwimState.searchEntry` — counts entries into the search tab. The field requests focus and
  raises the keyboard when it changes, so the keyboard opens once per entry and never on a
  recomposition (that is what stops it stealing focus back after a result).
* `TaqwimState.selectSection(next)` — the only way to change tabs; it does the counting.
* `CalEventCard(now = …)` — the past/now/soon treatment. Call sites pass `state.nowInstant()`.
  Omitting `now` draws the card exactly as it was before the treatment existed.
* `eventPhase(event, nowInstant)` in `components/Calendar.kt` — the pure decision behind the pill:
  `Past`, `Live`, `Soon` (starting within 24 h), `Plain`. Instants, not clock times: a 9:00
  meeting three days out is not live.
* `TaqwimState.hijriMethod` — `HijriMethod.UmmAlQura` (java.time's table) or `HijriMethod.Tabular`
  (the 30-year arithmetic cycle in `calendar/Hijri.kt`), persisted under the setting key
  `hijriMethod`. `Display.hijriMethod` is what every date string reads. `hijriOffset` sits on top.
* `TaqwimState.calendarVisible` / `toggleCalendarVisible()` — the month grid's collapse. Both the
  chevron and a vertical swipe of 40dp+ on the month card call it; it never touches `selectedDate`
  or `visibleMonth`.

## Where things live

    app/src/main/kotlin/com/temzit/calender/
      App.kt                 shell, routes, back handler wiring, the only scrim
      model/Model.kt         CalEvent, Timing, CalendarAccount, Route, SearchLayout
      state/TaqwimState.kt   the single state object: navigation, events, search, ICS, settings
      calendar/              ArabicFormat (digits, counted nouns, Hijri), EventTimeRules,
                             Hijri.kt (the two conversion methods), Hijri math
      theme/Layout.kt        the width and height rules: window class, pane count, pane order,
                             month-grid and cell widths, reading measure, hour height
      components/            Calendar.kt (month grid, day cell, crescent, event card),
                             Components.kt (buttons, chips, fields), TimeGrid.kt, Dialogs.kt, Icons.kt
      screens/               HomeScreen, SearchScreen, HijriScreen, OtherScreens (agenda, settings,
                             import/export)
      data/                  store, ICS, ArabicSearch, ShareBridge, LocationBridge, Backup
    desktop/src/main/kotlin/com/temzit/calender/shots/
      Scenario.kt            the whole check suite (one file, top to bottom)
      Main.kt                shot list, freshState(), sample data builders
      Back.kt                the desktop stand-in for Android's BackHandler
      BackProbe.kt           long-run probe for the K4 attribution

## Standing constraints from her

* Palette is roles, not colours. Light: #F7F7F9 background, #FFFFFF surface, #1C1C1E text,
  #FF3B30 accent, #8E8E93 secondary, #E5E5EA divider. Dark maps them (#0B0B0D, #1C1C1E, #F7F7F9,
  #FF453A, #8E8E93, #2C2C2E).
* Arabic RTL everywhere; Latin digits only, absolutely — NU14 scans every source file for
  U+0660–U+0669 and `Display.digits` normalises at the boundary.
* Arabic glyphs need lineHeight ≥ 1.6 × fontSize or they clip.
* Counted nouns go through `ArabicFormat`'s one helper (1 واحد, 2 مثنى, 3–10 plural, 11+ singular).
* No permission may be added without need; READ/WRITE_CALENDAR were added once, by her.
* A build that writes anywhere must never choose a calendar nobody picked.
* Anything that deletes or replaces her data needs a confirm that states what is lost, in numbers,
  with cancel as the safe default.
* Do not send a build you would not hand her.

## Open items

1. **K4, the back-press race.** About one lost press in several hundred cycles. It now attributes
   itself: `form-did-not-open`, `lostNoRegistration`, `lostAfterRegistration` (the app registered
   but left the registry empty, i.e. registered disabled), or `wrongRoute`, with the cycle number
   and the route. Seen once with `lost registrations=2 route=Create(editingId=ev-2)`: the form had
   opened, two registrations had happened, and the registry was empty at the press. That points at
   the registration lagging the state change by a frame. The structural fix would be to keep one
   handler registered always and have `handleBack()` return whether it consumed the press, with the
   platform finishing the activity when it returns false. Not done; it changes platform back
   behaviour and needs care.
2. Month header at font scale 1.3: the three arrows are vertically centred against the title and
   the Hijri range, so they sit between the two lines. Orderly but not level with the title; a top
   alignment would change it.
3. Spec items 9–13 are next, item 8 and the two notification settings (tone, repeat) are done: the remaining settings (colour, language, text size, occasions,
   privacy, about), event attachments, home-screen widgets, the leave-time reminder, occasions
   calendars. Item 8, tablet and landscape, shipped in 0.4.32: see "Wide screens" below.
5. Crescent on 1 Ramadan is 9 dp in the Hijri ink. She has seen it; the alternative (the Gregorian
   number's ink) was offered and not taken up.

## Wide screens (item 8, 0.4.32)

`theme/Layout.kt` holds every width rule as plain arithmetic, and the screens call it, so the LT
checks read the same numbers the layout uses.

* Width classes: Compact below 600dp, Medium 600–839, Expanded 840 and up. `isShort(heightDp)` is
  true below 480dp, which is a phone on its side.
* Panes: one below 600dp, two at and above it. The month grid is the leading pane in both
  directions (right in Arabic), the selected day's events the trailing one, each scrolling on its
  own, with a 1dp divider owned by the second pane. `panesInLayoutOrder()` is the layout order and
  `visualLeftPane(rtl)` says which one lands on the left.
* The grid column is capped at 420dp, which keeps a day cell at 52dp from 600dp up; the day list
  is held to a 600dp reading measure by `CalReadable` (in `components/Components.kt`), which also
  wraps search, agenda, settings, event details, the event form, calendars and the Hijri screen.
* A phone on its side moves the view switcher into the top bar and drops the hour height from 52dp
  to 40dp, so the day list is beside the grid instead of below it. At 720×360 the content height
  is 242dp, which is what forced the two-pane decision there.
* In the two-pane month screen the collapse control and the swipe are not offered: the card is the
  whole pane, and a collapsed pane would be an empty one.

Shots: `74-tablet-portrait` and `75-phone-landscape` now render the designed layout; `79`–`85` add
the tablet in dark, the tablet on its side, the landscape phone in both themes, the week grid and
the settings screen at tablet width.

## Notification tone and repeat (0.4.33)

* `AlertSound` (in `alerts/Alerts.kt`) is the tone: جرس، نغمة، نبض، خشبي، صامت, stored under the
  setting key `alertSound`, unknown values falling back to the bell. Android fixes a channel's
  sound at creation, so **each tone is its own channel** (`taqwim.reminders.<key>`);
  `ensureChannel()` creates the chosen one and deletes the other four plus the legacy
  `taqwim-events` channel. The receiver reads the tone from the `taqwim-alarms` preferences
  (`KEY_SOUND`), mirrored there by `applySound()` and by every `sync()`, so a notification always
  posts to the tone chosen at the time it fires, not at the time it was scheduled.
* The four tones are `res/raw/sound_bell|chime|pulse|wood.ogg`, generated for this app. Silent
  keeps the vibration: silent means no sound, not no alert.
* `AlertChain` is repeat-until-dismissed: the reminder fires, then a repeat every five minutes,
  twelve repeats, so thirteen alerts over one hour (`MAX_REPEATS = 12`). Each repeat is a one-shot
  `setExactAndAllowWhileIdle` alarm under its own request code (`AlertChain.code(base, index)`),
  so nothing depends on the process staying alive. When exact alarms are denied the same chain is
  scheduled with `setAndAllowWhileIdle` and the alerts card already says the system may delay them.
* The stop is dismissal: the notification carries `setDeleteIntent` and an «إيقاف» action, both
  landing on `AndroidAlarms$ChainStopReceiver`, which cancels the pending repeat and forgets the
  record. Opening the app does not stop it.
* Open chains are kept in the `taqwim-alarms` preferences as `KEY_CHAINS`, one record per reminder.
  After a reboot or an update `resyncFromDatabase()` drops the chains of deleted events
  (`AlertChain.live`) and restores the rest through `AlertChain.resumeAll`, which keeps one chain
  per reminder (the furthest index) and never resumes a chain in the past. A chain is over at its
  hour, inclusive.
* The notification id is the reminder's request code, so a repeat replaces the alert instead of
  stacking a second copy in the shade.

## Chip rows (0.4.34)

Every row of chips goes through `CalChipRow` (in `components/Components.kt`): one `Row` with
`horizontalScroll`, the same component the search screen's calendar chips and the import screen's
destination chips use. Chips used to be laid out in a `FlowRow` in the tone card, which wrapped:
four tones on one line and «صامت» alone under them, at 320, 360 and 393dp. A wrapping row's height
depends on the width; a scrolling row's does not. `Layout.chipRowWidthDp`, `chipRowRoomDp`,
`wrappedChipRowLines`, `chipRowLines` and `chipRowScrolls` hold the arithmetic the AS5 check reads,
and shots 89/90 look at the row at 320 and 393dp.

## Tone preview and the repeat switch (0.4.35)

* `TonePreview` (in `alerts/Alerts.kt`) is what a tone chip does to the speaker: one tap, one
  play. The same tone tapped again replays it; a different tone stops the previous one first, so
  two tones never sound together; «صامت» stops whatever is playing and plays nothing, which is why
  the chip still selects. `ToneSelection.tap` is the chip's whole job — select, `applySound()`,
  preview — and the checks call that same function with a recording bridge.
* The preview is the app's own audio: `AndroidAlarms.tonePlayer()` plays the raw tone through a
  `MediaPlayer` on `USAGE_MEDIA`, one player at a time, released when the tone ends. It never posts
  a notification and never touches a channel. The media stream is what a normal preview uses, so
  the silent switch does not silence it and Do Not Disturb applies its own media policy; nothing
  forces the volume up.
* The repeat switch is `repeatAlerts` in `TaqwimState`, stored under `AlertChain.SETTING_KEY_REPEAT`
  ("alertRepeat", on unless it is "0"). Off means one alert at the event time and no chain.
* Off also kills a chain that is already running: `applyRepeat()` mirrors the switch to the
  `taqwim-alarms` preferences and, when it is off, cancels every pending repeat and forgets the
  records. Independently, `afterAlert` reads the switch when an alert fires, so a chain whose
  pending alarm survived dies at its next alert. A reminder already scheduled therefore follows
  the switch at its next fire, not only the ones scheduled after the change.
* The switch is the same `CalSegmented` control every other on/off setting on that screen uses,
  not a platform switch, so the screen does not grow a second control style.

## The accent presets (0.4.36)

* `theme/Accent.kt` holds the six presets — الأحمر (default), الأزرق، الأخضر، البرتقالي، البنفسجي،
  السماوي — each with its own accent for light and for dark. `soft` and `pressed` are derived
  (8% / 88% on light, 14% / 84% on dark), never one hex reused. `Accents.palette(accent, dark)`
  is the only way a screen gets its colours: `App.kt` builds the palette once from
  `state.accentKey`, so every screen follows the choice by construction.
* The bar for on-accent text is measured from the shipped red, not invented:
  `Accents.onAccentBar(dark)` = the contrast white on the red accent already gives (3.55 light,
  3.41 dark), and `accentOnSurfaceBar(dark)` = the red's contrast on the surface (3.55 / 4.99).
  White is preferred; when white cannot clear the bar the on-accent ink flips to near-black
  (`Accents.Ink`), which is why teal and the dark greens/oranges carry dark numbers on the accent.
  The dark blues and purples are lighter than the platform values (#3399FF, #C77DFF) because the
  usual #0A84FF and #BF5AF2 came in under the red's surface contrast on the dark background.
* The control is dot-only swatches (`AccentSwatches` in `components/Components.kt`): six 40dp
  targets in one `Row` with `SpaceBetween`, no scrolling, the selected one ringed in its own accent
  with a surface gap, and the chosen colour's name written under the row. Chips with names put two
  of the six past the edge of a 360dp phone; she chose the dots.
* LC5 is a measurement, not an argument: it renders the swatch row at 320, 360 and 393dp inside
  the same 32dp inset the card gives it and counts the pixels of each preset's accent, so a dot
  that leaves the frame fails.

## The system bars (0.4.45)

She installed 0.4.44 and both system bars were black. They were black because nothing drew them:
`MainActivity` wrapped the app in `safeDrawingPadding()`, so the app stopped short of both bars and
painted nothing behind them, and the theme's transparent bar colours are ignored anyway once Android
15 (targetSdk 35) forces edge-to-edge.

`theme/SystemBars.kt` now owns both bands. `SystemBarsFrame` paints a status band in
`colors.background`, the app, and a navigation band in `colors.surface` — the bottom bar's own
surface, so the bar and the control above it meet without a seam. The activity passes the real
`WindowInsets` heights and sets `isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`
from each band's measured luminance (`useDarkIcons`), not from the theme's name. `App` takes the
same heights as parameters and passes zero on the phone; the harness passes
`HarnessStatusBarHeight` (24dp) and `HarnessNavigationBarHeight` (48dp), which is what makes the
bands visible in a render at all.

`desktop bars <dir>` renders the month screen framed by both bands, light and dark, and prints the
WCAG contrast of the ink against each band (light 15.90 / 17.01, dark 18.38 / 15.90, against a bar
of 4.5). The harness draws the system icons itself: without them the bands read as padding, because
each takes a colour the app already shows.

## Privacy (in the tree, not yet packaged)

`data/Privacy.kt` holds the card's four statements, the delete action and the confirmation's words,
so the screen and the checks read the same strings. The card sits between الملفات and إدارة
التقاويم; the destructive row opens a modal `CalActionSheet`.

* `TaqwimState.deleteAllLocalData()` removes the app's own events, calendars, cancelled
  occurrences and settings, marks the seeders so the sample data does not come back, and resets
  the in-memory choices to their defaults. It returns how many events it removed.
* `EventStore.ownsItsEvents()` is the safety rule: the Android provider store returns false, and
  the deletion then removes nothing from it, because those events are the phone's. Without that
  flag, «حذف كل البيانات المحلية» would have deleted her Android calendar events, which the
  confirmation promises it does not.
* Sheets are drawn by the shell, in `App`, not inside the screens: `HomeSheets(state, inset)` for the
  day and event sheets, `SettingsSheets(state, backup, inset)` for the two confirmations. The bar is
  drawn by the shell outside the screens' area, so a sheet composed inside a screen could never dim
  it — and inside a `LazyColumn` item a full-size sheet lands in the list as a block.
* Each sheet takes `bottomInset`, which `App` sets to `CalBottomBarHeight` when a bar is on screen.
  That keeps the card above the bar while the scrim covers the whole window, so the bar is dimmed
  but still visible. PR4 and PR5 measure it: the bar band reads 251.3 bright and 181.3 under the
  scrim (72%, the 0.28 scrim exactly).

## Hardening pass (0.4.38)

The owner asked for a full pass over the code. What changed, and why:

* `EventRows.decodeReminders` reads with `toIntOrNull` and drops what is not a number: a damaged
  reminder column used to throw while the calendar was being read (ER1).
* `Ics.decode` wraps each VEVENT in `runCatching`, so one block this build cannot read is skipped
  instead of aborting the whole file — a `VALUE=DATE` field of the wrong length used to throw
  out of the import (ER2).
* The backup JSON reader has a nesting cap (`Json.MAX_DEPTH`) and refuses a `\u` escape that runs
  off the end of the file, so a crafted or truncated file comes back as «not a snapshot» rather
  than as a stack overflow or an index error (ER3).
* `Backup.MAX_TEXT_LENGTH` (4 MB) bounds what is read at all, and `AndroidBackup.readCapped`
  stops reading at that size: the document picker lets her choose any file, and reading a video
  whole would end the app (ER4).
* `CalendarIntent` type-checks every extra and turns an out-of-range number into "no time"
  instead of an exception (ER5).
* `Backup.restoreOrRollback` holds what is there before a restore and puts it back if the write
  throws; `AndroidBackup` reports which of the three outcomes happened, so «أُعيدت بياناتك كما
  كانت» is a fact rather than a hope (ER6, ER7).
* `MainActivity.readCalendarRequest` wraps the extras read: another app's bad parcelable lands as
  «nothing to open», not as a crash on launch. Not covered by a check — it needs Android's
  `BadParcelableException`.
* `ProviderStore`'s insert/update/reminders writes are wrapped: a grant revoked while the app is
  open lands as a failed write with a reason, not a crash. Not covered by a check — it needs the
  Android provider.
* The manifest sets `allowBackup="false"` and `fullBackupContent="false"`. Android's auto-backup
  would have copied the database to her Google Drive, which contradicts what the privacy card
  promises her. Verified in the built APK with `aapt2 dump xmltree`.

Dead code removed: `CalSectionHeader` and `CalWeekStrip` (nothing called them), `AndroidBackup`'s
`pendingCallback` (written, never read), and three font files nothing referenced
(`noto_kufi_arabic_medium`, `noto_kufi_arabic_semibold`, `noto_sans_arabic_bold`) — 614 KB of the
APK, which went from 10,319,808 to 9,986,925 bytes.

## Performance

`desktop bench` times three things in one process: the month's occurrences expanded and grouped
(200×), 40 frames of the home screen composed and rasterised at phone size, and 200 reads of a
2000-event database through `JdbcEventStore`. On the build box (0.4.38): 14.5 ms, 338.0 ms,
1301.6 ms.

The harness numbers are not device frame times: they include software rasterisation at 1080×2400.
The database line moved 12% between two runs of identical code, so differences smaller than that
are noise, not a result. A cached `remember` around the month's expansion was tried and measured
against the uncached version in the same run; it came out slower within that noise, so it was
reverted rather than shipped unproven.

## Sample data and the backup (0.4.41)

* Nothing is seeded any more: a first run is empty.
* `SampleCleanup.sweep` removes the rows an older build seeded, identified by the seeder's own
  three markers together — id, title and creation instant — and never by a looser test. It runs on
  the first launch of this build and again after every restore, because an old backup carries those
  rows back in. A calendar is only removed when no surviving event points at it, and a row that
  cannot be tied to the markers is left in place and reported.
* What a backup covers: every event (timed and all-day) with its calendar, location, notes,
  reminders and recurrence rule; the recurrence exceptions, so an edited occurrence stays edited and
  a cancelled one stays cancelled; the calendars themselves; and the choices in
  `Backup.SNAPSHOT_SETTINGS`. It does not cover the phone's own calendars or the events read from
  the provider (those are the phone's, and restoring over them would be wrong), the scheduled
  alarms (they are rebuilt from the events on the next launch), or the notification permission.

## The check suite

Written as `check(id, title, condition, detail)` in `Scenario.kt`. Every check reports its own
evidence in the detail column, so a failure explains itself without a debugger.

**ER** — ER1 تذكيرات تالفة لا تُسقط القراءة, ER2 كتلة ICS معطوبة تُتخطى, ER3 نسخة تالفة/عميقة/مقطوعة تُرفض بلا استثناء, ER4 ملف أكبر من الحد يُرفض, ER5 قيم من نوع آخر أو خارج المدى تُهمَل, ER6 استعادة تفشل تُعيد ما كان, ER7 الاستعادة السليمة تُطبَّق


**PR** — PR4 ستارة تأكيد الحذف تغطي شريط التنقل (مقيسة من البكسل), PR5 ستارة تأكيد الاستعادة كذلك, PR1 كلمات التأكيد تقول إن تقاويم أندرويد لا تُمس, PR2 حذف البيانات المحلية يفرغ كل شيء ولا يعيد البذور, PR3 مخزن لا يملك أحداثه لا يُحذف منه شيء


**LC** — LC1 قائمة الألوان ثابتة والأحمر أولاً, LC2 اللون يصل إلى السمة في الوضعين والأحمر كما هو, LC3 كل لون يحفظ التباين بحد الأحمر في الوضعين, LC4 اللون يبقى بعد إعادة التشغيل, LC5 الستة داخل الشاشة على 320 و360 و393 مقيسة من الرسم


**TP** — TP1 لمسة واحدة تُشغّل النغمة مرة واحدة وتختارها, TP2 لمس النغمة نفسها يعيد تشغيلها, TP3 نغمة أخرى توقف السابقة ولا تتزامن نغمتان, TP4 «صامت» يُختار ويوقف ما يُعزف بلا تشغيل, TP5 كل لمسة تختار وتطلب نقل القنوات مرة واحدة


**TR** — TR1 التكرار مفعّل ابتداءً والإيقاف يبقى بعد إعادة التشغيل, TR2 مفعّل: سلسلة كل خمس دقائق · متوقف: تنبيه واحد, TR3 إيقاف التكرار يُلغي سلسلة قائمة, TR4 البطاقة تقول الحالتين


**AS** — AS5 صف النغمات سطر واحد على 320 و360 و393 (الملتف يحتاج سطرين), AS1 قناة لكل نغمة والصامت بلا صوت, AS2 النغمة المجهولة تعود إلى الجرس, AS3 تبديل النغمة يحذف القنوات الأخرى, AS4 النغمة تبقى بعد إعادة التشغيل


**AC** — AC1 التكرار كل 5 دقائق وينتهي عند الساعة, AC2 الإلغاء وحذف الحدث يوقفان السلسلة, AC3 بعد إعادة التشغيل سلسلة واحدة لكل تذكير, AC4 الكلام يقول 5 دقائق وساعة وإيقاف


**LT** — LT1 تصنيف العرض مرة واحدة, LT2 عمودان من 600dp, LT3 الشبكة أولاً من جهة القراءة, LT4 خلية اليوم 44–72dp, LT5 ميزانية ارتفاع الهاتف الأفقي, LT6 عرض القراءة 600dp


**#** — 1 الانتقال إلى شهر آخر, 10 حذفه والتراجع عن الحذف, 2 اختيار تاريخ معين, 3 إنشاء حدث في ذلك التاريخ, 4 تغيير وقت الحدث, 5 إضافة تنبيه, 6 تعيين الحدث لتقويم معين, 7 حفظ الحدث, 8 العثور عليه في قائمة الأحداث, 9 تعديله


**A** — A1 تذكيران لحدث واحد في وقتهما, A2 تعديل الوقت يعيد جدولة نفس التذكيرات بلا تكرار, A3 حذف الحدث يلغي تذكيرات, A4 تذكير فات وقته لا يُجدول, A5 حدث طوال اليوم ينبّه على ساعة موثقة في منطقته, A6 الخطة بعد إعادة التشغيل هي نفسها من قاعدة البيانات, A7 حالات إذن الإشعارات وأزرارها


**AL** — AL1 البطاقة تطلب الإذن ثم تعرض إذن التنبيهات الدقيقة, AL2 الاختبار يقيس التأخير الفعلي, AL3 الوضع الصامت يُشرح كإعداد نظام لا كعطل


**B** — B1 back at the root leaves the app, B2 back from event details returns to the month, B3 back from a new event returns to the month, B4 back from editing returns to the event it came from, B5 back from another section returns to the calendar, B6 back closes the day sheet before the screen, B7 back closes the event sheet, B8 back closes a date or time picker first


**C** — C1 تقويم جديد: إنشاء وتسمية ولون، ثم إعادة فتح, C2 حذف تقويم فيه أحداث مرفوض، وفارغ مسموح, C2b لا يمكن حذف آخر تقويم, C3 تغيير لون التقويم يتبع الأحداث, C4 فلتر البحث حسب التقويم, C5 إعداد الهجري والمظهر يبقى بعد إعادة التشغيل


**CB** — CB1 اليوم الكامل: dtend حصري ويعود كما جاء, CB2 الحدث الموقوت يحفظ اللحظات والمنطقة والتذكيرات, CB3 حدث بلا تذكير لا يُخترع له تذكير, CB4 حدوث السلسلة يصل كحدوث لا كسلسلة, CB5 الصفوف المحذوفة لا تُعرض


**CI** — CI1 INSERT بعنوان ووقت يفتح المحرر معبأً بالكامل, CI2 INSERT فارغ يفتح محرراً عادياً لا حدثاً في الحقبة, CI3 INSERT ليوم كامل يُعلَّم طوال اليوم, CI4 VIEW يفتح التقويم على اليوم المطلوب, CI5 URI غريب لا يُقرأ كحدث ولا يُعطّل شيئاً, CI6 INSERT_OR_EDIT يُعامل كإضافة


**CN** — CN1 مفاتيح أندرويد تُترجم إلى أسماء, CN2 المفتاح المجهول لا يُعرض كما هو, CN3 لا اسم يعني لا اسم، لا مفتاح, CN4 الاسم المعروض لا يحمل مفتاح أندرويد أبداً


**CO** — CO1 النسخ يكتب في الوجهة ولا يمسّ المخزن الحالي, CO2 النسخ الثاني لا ينسخ شيئاً, CO3 بلا وجهة لا يبدأ النسخ, CO4 نسخة السلسلة تُذكر ولا تُنسخ كحدث منفصل


**D** — D1 المسودة تبقى بعد رجوع بالخطأ, D2 وقت النهاية قبل البداية يُصحَّح ويُحفظ مدةً معقولة, D3 أكثر من تذكير على الحدث نفسه, D4 هدف اللمس 48dp في الشريط العلوي


**DP** — DP1 نسخ الحدث ينتج حدثاً جديداً لا نسخة من نفس الصف


**ED** — ED1 تحريك البداية يجّر النهاية بنفس المدة, ED2 نهاية قبل البداية أو عندها تصير بداية + المدة, ED3 لا رسالة خطأ لوقت النهاية بعد إصلاحه, ED4 حدث جديد يفتح على الوقت الحالي لا على منتصف الليل


**H** — H1 التحويل الهجري: أول رمضان في مكانه والإزاحة بالضبط, H2 طي الشهر يحفظ اليوم المختار والشهر


**I** — I1 زر Today — العودة إلى اليوم, I2 زر + — إنشاء حدث, I3 شريط العرض — تغيير طريقة العرض, I4 التقويم — إظهار أو إخفاء, I5 البحث — نتائج مباشرة, I6 التنقل السفلي — الانتقال إلى القسم, I7 إخفاء تقويم من الإعدادات, I8 الشهر — سحب أفقي — تغيير الشهر (اتجاه السحب في RTL)


**IC** — IC1 التصدير ملف iCalendar صحيح البنية, IC2 الموقوت يحمل منطقته واليوم الكامل يُكتب تاريخاً, IC3 الاستيراد يعيد ما صدّرناه كما هو, IC4 السطر المطوي يعود كاملاً عند القراءة


**IM** — IM1 بلا وجهة لا يُستورد شيء, IM2 الأحداث تُضاف إلى التقويم المختار لا إلى أول تقويم, IM3 اسم تقويم الملف يُقرأ ليُختار المطابق


**IU** — IU1 مسار النسخ: وحدتان بالمللي ثانية وبالترتيب الصحيح, IU2 تقويم الأعياد داخل النافذة يظهر كاملاً, IU3 التبديل أو الثواني يُسقط الأعياد، فالفحص يكشف الخطأ


**K** — K1 النسخة الاحتياطية تُكتب وتُقرأ كما هي, K2 الاستعادة بعد المسح ترجع كل صف كما كان, K3 ملف غير مفهوم يُرفض بلا كتابة شيء, K4 زر الرجوع 200 مرة بلا فقدان ضغطة, K5 الاستيراد يستبدل: الملف هو ما يبقى, K6 لوحة المفاتيح تفتح مرة عند دخول البحث لا مع كل إعادة رسم, K7 حالة البطاقة: انتهى ثم الآن ثم قريبا ثم بلا وسم


**L** — L1 كل بلوك يبدأ في ساعة حدث حقيقي وبمدة الحدث, L2 بلوك 03:45–09:30 لا يأتي إلا من حدث بهذه الساعات, L3 ساعة البدء 07:00 متاحة دائماً


**MI** — MI1 النسخ الأول ينسخ الكل والثاني لا ينسخ شيئاً, MI2 الرجوع إلى المخزن الأول لا ينسخ مرة ثانية, MI3 الماركر يخص مخزنه: حدث منسوخ مسبقاً لا يُنسخ مرة أخرى, MI4 بلا وجهة لا يبدأ النسخ, MI5 حدوث السلسلة لا يُنسخ كأحداث منفصلة ويُبلَّغ عن عدده, MI6 اسم التقويم وحده لا يكفي: الحساب يظهر معه


**N** — N1 عدد التقويم يحسب السلسلة مرة والعرض يحسب نسخها, N2 المنبّهات تُبنى من النسخ لا من صف السلسلة, N3 قائمة الأحداث تعرض النسخة القادمة لا التاريخ الأول


**NS** — NS1 شرط الأعمدة يقبل NULL لا يساويه بالصفر, NS2 الشرطان يُجمعان بشرط واحد, NS3 الخلية الفارغة تُعرض NULL لا صفراً


**NU** — NU1 لا رقم مشرقي في أي نص يبنيه التطبيق, NU10 شيب المدة: ساعة، ساعتان، 45 دقيقة، ساعة و30 دقيقة, NU11 رقم الأسبوع ثابت داخل الأسبوع ويتغير يوم الاثنين, NU14 لا رقم مشرقي في أي ملف مصدر, NU4 إزاحة الهجري تنقل التاريخ وتعود, NU5 نطاق الشهر الهجري يُبنى من التواريخ المُزاحة, NU6 ساعة 12: صباحاً ومساءً, NU7 منتصف الليل والظهر لا يصيران صفراً, NU8 الرجوع إلى 24 ساعة يعيد النص نفسه, NU9 التذكير: دقيقة/دقيقتان/دقائق وساعة/ساعتان


**PC** — PC1 الإدراج لا يكتب أي عمود يخصّ محوّل المزامنة, PC2 الفحص يمسك العمود الممنوع إذا عاد, PC3 الأعمدة التي يكتبها التطبيق هي التسعة المتوقعة


**R** — R1 التكرار الأسبوعي يتوسع على أسابيعه, R2 حذف نسخة واحدة لا يحذف السلسلة ولا غيرها, R3 تعديل نسخة واحدة لا يعيد كتابة غيرها, R4 تعديل هذا وما بعده يقسم السلسلة بلا مساس بالماضي, R5 تعديل الكل يغير السلسلة نفسها, R6 حذف السلسلة يحذف نسخها المعدلة واستثناءاتها فقط, R7 قاعدة التكرار تُقرأ وتُكتب كما هي, R8 أجزاء القاعدة غير المدعومة تبقى كما هي


**S** — S1 schema: الأعمدة والأنواع في قاعدة البيانات, S2 create → close → reopen: الحدث موجود بكل حقوله, S3 البذور مرة واحدة فقط, S4 حذف كل التكرارات يحذف السلسلة واستثناءاتها


**SC** — SC1 التذكير القديم يصير دقيقاً بعد الإذن ولا يتضاعف, SC2 البطاقة تقول كم تذكيراً أُعيدت جدولته وهل بدقة, SC3 التذكير المحذوف يُلغى ويُزال من المعروض

SC1 plans its reminder against a **fixed instant** (`2026-12-19T06:00:00Z`), not the wall clock. It
builds its event at `TODAY.plusDays(2)` and `TODAY` is pinned to 2026-12-17, so on the day the real
date reached 2026-12-19 the check ran after the 08:30 reminder had already passed and measured an
empty plan (`0 من 0`) instead of the rescheduling it exists to prove: it went green at 08:28 and red
at 08:36 with nothing touching that code. The assertion is unchanged; only the "now" it is measured
against is pinned. Any check that plans against `Instant.now()` needs the same treatment.


**SE** — SE1 «احمد» تجد «أحمد», SE2 التشكيل لا يمنع المطابقة, SE3 ة/ه و ى/ي و ئ/ي تتطابق, SE4 البحث يجد بالعنوان وباسم التقويم وباليوم


**SH** — SH1 نص المشاركة يحمل العنوان والوقت والمكان, SH2 المشاركة تخرج من ورقة النظام، وبلا ورقة لا تدّعي النجاح


**SN** — SN1 كل حالة فراغ لها كلامها، والحالة السليمة بلا كلام, SN2 الرسائل تفرّق بين الإذن والفراغ, SN3 الفشل يُذكر سببه كما ردّه النظام, SN4 المخزن المحلي لا يعرض رسالة فراغ


**ST** — ST1 المخزن المحلي يختار تقويماً ويحفظ بلا سؤال, ST2 في مخزن أندرويد لا يُفترض تقويم ولا يُحفظ بلا اختيار, ST3 بعد اختيار تقويم يُسمح بالحفظ, ST4 تقويم محلي وحده: واحد، قابل للكتابة، والحدث يبقى فيه


**T** — T1 توقيت داخل فجوة تغيير الساعة (من قاعدة البيانات), T2 توقيت متكرر في ساعة الرجوع (من قاعدة البيانات), T3 أحداث اليوم الكامل لا تتحرك مع تغيير الساعة (من قاعدة البيانات), T4 الحدث الموقوت يُعرض بتوقيت منطقته (من قاعدة البيانات), T5 التقويم الهجري والميلادي معاً, T6 separator in the timestamp line, T7 عنوان الأسبوع من الأيام المعروضة لا من حالة الشهر


**TH** — TH1 المظهر ثلاثة أوضاع، والتلقائي ليس فاتحاً ولا داكناً ثابتاً, TH2 اختيار فاتح أو غامق يبقى كما هو


**W** — W1 حدثان متداخلان في عمودين, W10 التنقل بين الأسابيع والأيام, W11 شريط طوال اليوم يمتد على الأعمدة الفارغة, W12 شريطان متجاوران لا يبتلع أحدهما الآخر, W2 ثلاثة أحداث في نفس الساعة = ثلاثة أعمدة, W3 حدثان غير متداخلين يأخذان العمود كاملاً, W4 سلسلة متداخلة: لا حدثان متداخلان في نفس العمود, W5 حدث طوال اليوم لا يدخل شبكة الساعات, W6 حدث في آخر اليوم يُرسم على ساعته, W7 خط الوقت الحالي ليوم اليوم فقط, W8 سبعة أعمدة على الهاتف المرجعي وثلاثة على الضيق, W9 الضغط على ساعة فارغة يفتح النموذج على تلك الساعة


## The ICS import (0.6.0)

What he reported on 21 Dec 2026: importing an .ics did nothing - no message, no events. Two
separate causes, both fixed in 0.6.0:

* **No calendar existed**, so the import card had no chip to pick and its button stayed disabled:
  the whole path was silent. The flow is now his own: pick the file, and a sheet asks which
  calendar it goes into - every calendar he has, or «تقويم جديد», whose name field starts as the
  file's `X-WR-CALNAME` when the file carries one. Only then is anything written.
  `beginIcsImport` → `icsImportChooser` → `importInto(id)` or `createCalendarForImport(name, color)`
  → `importIcs(text, id)`. Cancel is `cancelIcsImport`, and it writes nothing.
* **No intent filter for calendar files.** An .ics opened from a file manager, a browser or a chat
  app had no activity to reach, so Android started nothing. `AndroidManifest.xml` now registers
  VIEW for `text/calendar` and `application/ics`, VIEW for `content://` and `file://` with an
  `application/octet-stream` type or no type at all and a `.*\.ics` path, and SEND for the same
  types. `CalendarIntent.isCalendarFile` decides the same way in code, and
  `CalendarRequest.ImportFile` carries the uri; `MainActivity.readCalendarFile` reads it off the
  UI thread, capped like a backup, and hands the text to the same `beginIcsImport`.

After an import the calendar opens on the first imported day (`selectedDate`, `visibleMonth`,
`selectCalendar` section) and the snackbar says how many events were added. A destination calendar
that was hidden is unhidden, because an import nobody can see is the same failure as a silent one.

Checks: IM1–IM3 and IF1–IF12. The fixture is `desktop/src/main/resources/fixtures/all-day-arabic-2027.ics`
- all-day VEVENTs with X-WR-* properties, a multi-day range and Arabic summaries, which is the
shape the real file had. His own file is not in the tree.

`AL3` counted its fixture day from the fixed `TODAY`, so once the real date passed it, the plan held
nothing to cap and the check failed for a reason that had nothing to do with alarms; it counts from
`LocalDate.now(zone)` now.

**The release keystore for 0.6.0 is not on this box.** `~/keystores/calender-release.properties`
and the .jks it names were lost with the rebuilt box; the vault holds only the password and the
alias. 0.5.0 was signed with cert SHA-256 `62e3609263be3742c1494640d9dd630cb92ac418a013ff93a9dcccfba34b86c3`
(CN=calender, O=temzit, C=MA), so a build signed with any other key will not install over it.
