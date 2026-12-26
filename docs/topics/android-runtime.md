# Android Runtime

Topic: android-native-kotlin

Status: **Android source uses one native Kotlin HTTP server, one
application-scoped controller, and a Compose control surface. Production Play
0.2.1/code 6 was independently confirmed on 2026-10-29. The verified signed
0.2.5/code 10 candidate, including nineteen languages, is available on the
active internal Play track. The physical Pixel updated through Play while
retaining preferences and its folder grant; French/Japanese external HTTP
serving and stop passed. Code 9 is API-completed in production, with Google
review/public availability separate. The maintainer authorized code 10 at
100% on 2026-10-30; its full-production commit was rejected because changes
remain in review. See the [publishing topic](android-play-publishing.md) and
Tacticals 022/024 for exact release evidence and claim limits.**

On **2026-11-26**, Play Console showed **0.2.4/code 9** in production and
flagged the user-perceived crash rate.
See [Play crash investigation](#play-crash-investigation).

On **2026-11-01**, Console identified the All Files Access
rejection as 0.2.4/code 9. The evidence-backed appeal and refreshed listing /
declaration are submitted; outcomes remain pending. Source now improves storage
mode discovery, removable-volume selection and broad-root warnings, with local
and physical validation complete. These source changes are **not in a new
published binary**. See the [publishing topic](android-play-publishing.md#all-files-access-review)
and [Tactical 025](../tactical/025-android-storage-access-review.md).

The accepted plan, implementation sequence, and detailed emulator evidence are
recorded in
[Tactical 010](../tactical/010-native-kotlin-android-server.md). This topic owns
continuing Android runtime truth after that bounded tactical. ChromeOS
extension detection, Android fallback, and platform-choice behavior are owned
by [`chromeos-extension-launcher.md`](chromeos-extension-launcher.md), with
active implementation sequencing in
[Tactical 011](../tactical/011-extension-launcher-and-chromeos-network-readiness.md).
The separate Play-free Linux controller path is owned by
[`chromeos-crostini-launcher.md`](chromeos-crostini-launcher.md).
Future UPnP/public-listening work is owned separately by
[`internet-exposure-and-port-mapping.md`](internet-exposure-and-port-mapping.md).

## Product decision

Android is ordinary native Android software:

```text
Compose UI / debug RPC / boot / notification
                    |
                    v
       AndroidServerController
          |                 |
          v                 v
  KotlinHttpServer     service, wake locks,
          |            battery and process policy
          v
 ReadOnlyFileTree
   +-- SAF document tree
   +-- authorized filesystem tree
```

The desktop and Android servers deliberately have separate implementations.
Desktop owns its HTTP runtime in Rust; Android owns its runtime in Kotlin. The
former Node/TypeScript CLI and engine have been retired. Android's former
QuickJS/JNI/native-I/O path is fully deleted and is historical evidence only,
not a dormant implementation or extension point.

Broad compatibility comes from an explicit behavior contract, socket-level
tests, and black-box product checks. When a cross-platform server feature is
added or changed, update each applicable implementation and its tests, or
record why the behavior is intentionally platform-specific.

## Accepted lifecycle settings contract

**Accepted and implemented 2026-08-01.** Android exposes one **Server
lifetime** choice with three mutually exclusive modes:

| Mode | Contract |
|---|---|
| **While app is open** | Stop when 200 OK leaves the foreground. |
| **Continue in background** | Keep the application-owned server alive without a notification while Android permits it; Android may suspend or reclaim it at any time. |
| **Reliable background** | Run through a foreground service with a visible ongoing notification; recommend this for long transfers and unattended serving. |

Reliable background requires app notification permission and an enabled server
notification channel. The choice is committed only after that prerequisite is
met. If notifications are later disabled, a reliable run stops with a clear
reason; it must never silently degrade into the best-effort mode. There is no
separate notification-status wall of text in Advanced—the prerequisite and its
action belong directly to the Reliable background choice.

The remainder of Advanced uses explicit peer sections rather than accidental
indentation:

- **Screen-off availability** owns Off, Wi-Fi-only, and CPU+Wi-Fi wake policy.
  Wake locks are available only with Reliable background so a hidden
  best-effort process cannot consume persistent CPU or Wi-Fi power. It defaults
  to Off; keeping the radio or CPU awake is always an explicit opt-in.
- **Automation & safety** owns start on boot, low-battery shutdown, and its
  threshold. Start on boot requires Reliable background; low-battery protection
  remains useful for any running server.
- **Power diagnostics** remains a separate read-only section.

Selecting Reliable background requests notification permission when needed and
otherwise leaves the previous lifetime mode selected. Selecting start on boot
may drive the same permission flow, but boot start is not enabled until Reliable
background is valid. All service, boot, debug, and UI entry points enforce the
same rules rather than relying on Compose alone.

## Current implementation

- `KotlinHttpServer` owns bounded JVM sockets, request parsing, response
  serialization, streaming, connection limits, keep-alive, and deterministic
  shutdown.
- `ReadOnlyFileTree` separates protocol behavior from Android storage.
  `SafFileTree` serves a persisted Storage Access Framework grant;
  `FilesystemFileTree` serves a canonical, containment-checked path only while
  Android's real all-files permission is present.
- `Ok200Application` owns one `AndroidServerController`. The activity/view
  model, foreground service, boot receiver, notification Stop action,
  low-battery monitor, and debug RPC all command that same controller.
- **While app is open** stops when the application process is backgrounded,
  but not during activity recreation. **Continue in background** leaves the
  application-owned server running without an Android service or wake lock and
  makes no survival guarantee. **Reliable background** uses one foreground
  service with a visible ongoing notification for the complete run.
- Reliable mode is unavailable while app notifications or the server channel
  are disabled. Every UI, service, boot, and debug entry point enforces that
  requirement. Notification loss stops a reliable run within the service check
  interval, releases its wake locks, disables boot start, and records a clear
  next-launch explanation; it never silently becomes best effort.
- Advanced presents peer **Server lifetime**, **Screen-off availability**,
  **Automation & safety**, and **Power diagnostics** sections. It retains
  no-lock, Wi-Fi-lock, and CPU+Wi-Fi-lock policies; start on boot; low-battery
  shutdown and threshold; storage actions; and battery, charging, screen,
  Doze, power-save, and optimization diagnostics. Wake locks and boot start are
  available only with valid Reliable background.
- The Compose screen exposes ordinary folder selection and a visible peer
  **Storage / SD card** action that opens Android permission Settings when
  broad access is missing and the filesystem picker when it is granted,
  a prominent desktop-consistent start/stop switch, localhost/LAN binding,
  port `0`, directory listing, CORS, SPA fallback, authoritative plain-HTTP
  URLs, and the collapsed Android-only Advanced section. Folder, network, and
  serving-behavior settings form a visible **Server settings** group. While
  running, its lock explanation is visible and tapping any disabled control
  offers a direct **Stop server** action. The header uses the actual 200 OK
  artwork rather than a text approximation. CORS defaults to Off, and
  user-facing folder copy avoids Android implementation acronyms such as SAF.
- Android-owned user-facing copy lives in `res/values/strings.xml`, including
  Compose text and accessibility descriptions, notification/channel text,
  lifecycle messages, storage errors, and the direct-filesystem picker. The
  unqualified locale is `en-US`; Gradle generates the app locale configuration
  from resource folders, and debug builds include `en-XA`/`ar-XB` pseudo-locales
  for expansion and right-to-left checks. A source-level unit guard rejects the
  common hard-coded-copy patterns on these surfaces.
- The application compiles against and targets Android 16 (API level 36). It
  already uses edge-to-edge Compose layout and has no legacy back interception,
  so the target-SDK behavior changes require no compatibility opt-outs. Apps
  targeting 36 retain implicit LAN access through `INTERNET`, including when
  running on Android 17; do not add or request `ACCESS_LOCAL_NETWORK` until the
  eventual target-37 migration implements its runtime permission flow.

## HTTP and storage contract

The Android server is a single-root, single-listener, read-only server. Its
tested contract includes:

- `GET`, `HEAD`, and CORS preflight `OPTIONS`; clear rejection of unsupported
  methods;
- index precedence, bounded directory listings, MIME types, ETags,
  Last-Modified validation, ranges, and SPA fallback;
- strict decoding and path containment, including symlink escape rejection for
  filesystem roots;
- bounded request lines/headers, client concurrency, keep-alive, streaming, and
  port `0`; and
- SAF grant validation and real all-files permission checks before serving.

The listener serves plain HTTP. Every Android open/copy surface preserves the
full `http://` URL and labels LAN addresses as **HTTP only**; HTTPS/TLS is not
implemented. Clients must use the displayed scheme exactly.

Android-specific storage and lifecycle policy is intentional. SAF remains
available without broad storage access. `MANAGE_EXTERNAL_STORAGE` remains an
optional explicit path because serving arbitrary user-selected shared-storage
folders is a core product capability; Play policy eligibility must be reviewed
at release time. The Android OS root `/` is never a valid serving root.

### Storage access policy evidence

**Decision (maintainer, 2026-11-01): retain All Files Access and defend
whole-storage serving as an intended core product capability.** Users should
be able to serve a selected internal shared-storage volume, removable SD-card
volume, or Downloads directory in place, preserving its hierarchy and including
new content without repeated grants or moving/copying files into a special
folder. The resulting user experience is part of the product requirement;
selected-subfolder serving alone does not meet it. Permission removal remains
a fallback for a later explicit decision if the evidence-backed review cannot
resolve eligibility, not the default remediation.

Android's
[document-tree restrictions](https://developer.android.com/training/data-storage/shared/documents-files)
on Android 11+ prevent tree grants for primary shared-storage root, Downloads
itself, and SD-card roots considered reliable by the manufacturer. Ordinary
subfolders remain grantable, and a grant covers subsequently created descendants.
Separate folder/file grants do not provide an automatically complete volume
tree, including root-level files and newly added sibling folders.

Physical investigation found a Moto X4 on Android 9/API 28 and a Moto G Power
(2022) on Android 12/API 31, both with removable cards. The X4 predates the
modern restrictions. Initial Debug/loopback checks established that an ordinary
Downloads subfolder and new descendants work without broad access, while all
three complete roots are blocked by the picker. A subsequent **signed Release
0.2.4/code 9** normal-UI run on Android 12 reproduced those blocked selections,
used the real Android Settings grant, and served owned non-media fixtures over
actual Wi-Fi with HTTP 200 and identical bytes. Primary storage and Downloads
were selected directly; SD-card content was reached beneath the selected
`/storage` root. The GitHub APK matches the rejected AAB's source/version, but
was not delivered by Play. A captioned, redacted 30-second video of this run
was uploaded and linked in the submitted appeal and declaration. Raw captures,
exact submission text, private device/card/account identities and the unlisted
URL stay in ignored `.local/play-storage-review/2026-11-01/`.

The exact-release run exposed a real picker limitation: this Moto cannot list
`/storage`, and the old fallback does not discover its card. Current source
uses Android 11+'s `StorageManager.storageVolumes` and readable mounted-volume
directories for OS-labeled removable shortcuts, without guessed card IDs or
permission bypass. The ordinary picker remains available. Broad-root exposure
confirmation now includes immediate removable roots as well as primary storage
and `/storage`; canonical subfolders retain their existing behavior.

Source validation passed build/JVM/lint/localization gates, all seven
instrumentation tests on owned API 35/German and API 28/Japanese emulators, and
physical Android 12 permission/discovery/direct-SD-root serving with HTTP 200.
Three changed messages were independently translated and reviewed in all eighteen
shipping non-English locales. Source tests are distinct from the signed-release
video and do not imply a new store artifact. **LAN access defaults on** in both
the release and current source; start/stop is explicit and settings allow
localhost-only serving. No network default was changed by this work.

No persisted setting, root representation, SAF grant, HTTP contract, deep link,
controller protocol or update path changed. Independently released extensions,
desktop/mobile apps and controllers retain the existing compatibility window;
old/new combinations need no rollout ordering. New SDK calls are guarded at
API 30, and API 28 instrumentation covers the older discovery fallback.
Existing configuration compatibility fixtures passed on both tested APIs.
There is no legacy support removal scheduled.

[All Files Access](https://developer.android.com/training/data-storage/manage-all-files)
can enable shared-storage and SD/USB-root access, but does not grant other apps'
private storage or Android OS root access. Describe the feature as serving
Android-accessible shared storage, not every file on the device. MediaStore
does not replace arbitrary non-media directory-tree access. Play eligibility
remains a separate review question; see the publishing topic before any retry.

## Compatibility boundary

Core concepts shared with desktop are one root, port/assigned port, bind scope,
directory listing, CORS, SPA fallback, primary lifecycle control, visible URLs,
and clear errors. Android additionally owns SAF, runtime permissions,
foreground-service/notification rules, wake policy, battery policy, boot, and
Doze diagnostics. Desktop additionally owns tray/autostart, updater, native
messaging, and desktop packaging.

Uploads, TLS termination, authentication, multi-server management, and a
general JavaScript plugin/runtime layer are not part of the Android server.
They require explicit product decisions rather than accidental parity work.

## Evidence

- JVM socket tests cover files (including percent-encoded UTF-8 paths),
  bodyless missing-file `HEAD`, directories, caching, ranges, CORS, SPA,
  malformed/traversal requests, oversized headers, keep-alive, concurrency,
  idempotent stop, and symlink containment.
- The Kotlin adapter passes all 28 cases in shared HTTP contract `1.0.0`. The
  first common run closed three cross-runtime drifts: encoded separators are
  rejected rather than reinterpreted as path boundaries, SPA fallback does
  not mask a missing asset with a dotted final component, and
  `If-Modified-Since` now returns `304` at whole-second HTTP-date precision.
- Android CI now runs the native instrumentation suite at both the declared
  minimum API 26 and target API 36. Tag builds compare the exact signed APK/AAB
  against checked-in package, SDK, permission, deep-link, native-library, and
  upload-certificate expectations; Bundletool validates the AAB, the APK/AAB
  and mapping receive one checksum manifest, and the exact Release APK must
  install, launch, expose its primary server switch, and handle
  `ok200://launch` on an API-36 emulator before GitHub publication. Hosted
  [Android CI run `30983876710`](https://github.com/kzahel/web-server-chrome/actions/runs/30983876710)
  passes the source gate and the complete instrumentation suite at both API 26
  and API 36. The artifact and exact Release-smoke gates remain intentionally
  pending the next Android tag.
- The versioned compatibility corpus supplies oldest, current, unknown-future,
  and invalid SharedPreferences forms to instrumentation on both API
  boundaries. Settings reads now recover to bounded defaults when a key has
  the wrong stored type; port and battery-threshold reads also normalize
  invalid ranges. The first hosted execution found and closed a test-packaging
  defect: the corpus belongs to the instrumentation APK and must be read from
  its asset context, not the target application context. Both hosted API
  boundaries pass after commit `686c22f`.
- `scripts/release-check.sh android` now runs the source gate, compiles the
  instrumentation APK, prints the signed tag-only artifact gates, and hands off
  optional phone/LAN/Chromebook evidence without treating a skip as a pass.
- `jstorrent-dev` passed filesystem and SAF HTTP checks, persisted-grant update
  checks, all-files revocation, foreground/background transitions, all wake
  modes, notification Stop, low-battery shutdown, valid and revoked-grant boot,
  rotation, and deep-link reuse.
- `jstorrent-tablet` passed the three Compose instrumentation tests plus a
  filesystem start/serve/stop smoke at 2560x1600. Visual review covers the core
  and expanded Advanced layouts with a real 720dp content cap; forced deep idle
  also produced truthful screen/Doze diagnostics.
- Post-removal Gradle builds only `:app`; compile, JVM tests, lint, and Compose
  instrumentation pass. The clean debug APK contains no bundled JavaScript,
  QuickJS/JNI, or C++ runtime.
- On the attached Pixel 9, the top switch completed a stop/start cycle, the
  listener bound `0.0.0.0:8080`, and a separate Mac on the same Wi-Fi fetched
  `http://192.168.1.101:8080/` with `200 OK`. The corresponding HTTPS address
  is intentionally unsupported.
- The Android 14 `jstorrent-dev` AVD passes five Compose/metadata/settings tests
  after the three-mode revision, including persistence of every lifetime mode
  and direct locked-settings interception coverage. After clearing app data,
  the debug settings probe reports CORS disabled and screen-off availability
  Off, confirming both fresh defaults at the persistence boundary.
- The localization-readiness pass passes Kotlin compilation, the JVM suite and
  its hard-coded-copy source guard, Android lint, and all five targeted AVD
  instrumentation tests. Visual checks under expanded `en-XA` and mirrored
  `ar-XB` pseudo-locales show resource-backed copy, adequate expansion room,
  correct RTL layout, and bidi-isolated `200 OK` brand order; the AVD was
  restored to `en-US` afterward.
- On the attached Pixel 9, Continue in background served successfully over LAN
  after Home with no `WebServerService`; While app is open stopped on Home.
  With notifications denied, reliable lifetime, wake-lock, and boot-start debug
  entry points all refused configuration. Granting permission allowed Reliable
  background to create foreground notification ID 1 and the selected Wi-Fi
  lock; revoking permission stopped the listener and service, released the
  reliable run, disabled boot start, and persisted the next-launch notice.
- With compile and target SDK 36, Kotlin compilation, the JVM suite, Android
  lint, the minified release APK, and the release AAB all build successfully.
  All five instrumentation tests pass on both the Android 14 phone AVD and the
  attached Pixel 9 running Android 17. AndroidX JUnit 1.3.0 and Espresso 3.7.0
  replace the older test stack whose reflective `InputManager` access is not
  compatible with API 37. The target-36 debug build also bound
  `0.0.0.0:8080` on the Pixel and served a test file to the Mac over Wi-Fi;
  afterward the temporary root was removed and the app was restored to fresh
  conservative settings.
- GitHub Actions run `30708830098` passed the debug build, JVM tests, lint,
  API-30 instrumentation, upload-key release build, and GitHub Release jobs for
  `android-v0.2.0`. The public release contains a 2,155,127-byte APK, a
  4,146,396-byte AAB, and the compressed R8 mapping. The APK reports version
  `0.2.0`, version code 5, and target SDK 36; its verified signing-certificate
  SHA-256 digest matches `v0.1.2`.
- GitHub Actions run `30734434763` passed the guarded tag/version/changelog
  check, debug build, JVM tests, lint, API-30 emulator instrumentation, signed
  release build, artifact uploads, and GitHub Release publication for
  `android-v0.2.1`. Bundletool validates the 4,157,113-byte AAB; its manifest
  and the 2,158,203-byte APK report package `app.ok200.android`, version
  `0.2.1`, version code 6, minimum SDK 26, and target SDK 36. The APK verifies
  with the same upload-certificate SHA-256 digest as `v0.2.0`,
  `ccb5af8e44d626e9aefb1f0fbd8496dbf23ad27da9347248e71fb3ce70044915`.
  APK and AAB content scans find no QuickJS, old JNI/C++ server payload,
  bundled engine, or debug-RPC provider. Artifact SHA-256 values are
  `a96bf8fdf2eb66e82c192f4fb976603388662274bddc14881d3f4b4fee44b0e6`
  (AAB),
  `4b01d1212c02a7432896a19ef2187659cca3e00e63ce5984e94fc70f37d257c9`
  (APK), and
  `b1e123a51eabe5c95128f79159d82c71a03abf0893c4fa8bfaec920926968c87`
  (2,214,059-byte compressed R8 mapping).
- A temporary sparse 3 GiB file in the Pixel's SAF root reported the full
  64-bit content length, and a range beginning at byte 3,221,225,450 returned
  the correct `206`, `Content-Range`, and marker bytes. The file was removed
  after the probe. File bodies remain fixed-buffer streams; multipart ranges
  remain intentionally unsupported.
- On physical ChromeOS 150, the public `v0.2.0` app bound `0.0.0.0:8080` and an
  external Mac fetched the exact file through the Chromebook's physical LAN
  IPv4 and port. The app incorrectly displayed ARC's private
  `100.115.92.2:8080`, which was not reachable from that client. A repeatable
  debug probe confirmed that ChromeOS auto-DNATs inbound TCP/UDP to Android's
  active ARC Wi-Fi address, while Android sees neither the Chromebook host's
  physical IPv4 nor a route-derived substitute for it. The Android global IPv6
  was directly reachable from the external client.
- The follow-up source correction replaces interface enumeration with the
  active Android `Network` and `LinkProperties`, returns structured IPv4/IPv6
  records, refreshes through a default-network callback, and withholds
  cellular/VPN addresses from LAN presentation. On ChromeOS it suppresses all
  Android-owned IPv4 addresses, retains a same-port Chromebook IPv4
  instruction, adds the directly reachable bracketed IPv6 URL, and retains
  loopback. On the same physical Chromebook, the UI exposed no ARC address and
  an external Mac fetched the exact fixture over both the Chromebook IPv4 and
  Android IPv6. LAN-off allowed loopback and refused both external families.
  All five Compose/metadata/lifecycle instrumentation tests also passed on the
  Chromebook. Tactical 011 owns delivery of this accepted source fix.

## Release artifact validation

The Android release gate resolves build-tools 36.0.0 explicitly and verifies
all numbered/SDK-range APK signing certificate entries against the unchanged
pinned upload certificate. Public-key digests are never certificate proof.
AAB signing, package/version, manifest, permissions and native-payload checks
remain required. Failed tag builds retain validator diagnostics. See
[Tactical 021](../tactical/021-store-publishing-parity.md) for hosted repairs
and internal distribution evidence; no released runtime is stranded by these
publishing-only changes.

## Play crash investigation

On 2026-11-26, Play Console showed a **1.85%** user-perceived crash rate for
the last 28 days, **0.76 percentage points** above Play's 1.09% threshold.
The 0.2.4 production release card showed 1.75%. The user-perceived crash
report for October 29 through November 26 contained nine foreground events,
all on 0.2.4/code 9 and the Infinix SMART Series X6725 running Android 15
(API 35). Play showed one affected user per cluster. The reports do not
establish whether the clusters overlap.
[Google Play's crash-rate thresholds](https://support.google.com/googleplay/android-developer/answer/9844486)

| Events | Crash path | Evidence |
|---:|---|---|
| 6 | Android configuration change | Null receiver in `ConfigurationController.updateLocaleListFromAppContext`, with framework frames throughout the sample. Android's source reads the first app resource locale before calling `equals`. |
| 3 | Direct filesystem picker | `OverrideResources.getQuantityText` on the affected device reaches ICU with a null locale. The first app frame is `FolderPickerDialog.kt:311` in the 0.2.4 tag, where the picker resolves the folder-count plural. |

Both stacks point to locale handling on the affected device. The exact
configuration that produced the null locale and any shared trigger remain
unverified. The framework crash matches Android issue 399131926. Android's
source is consistent with an empty app resource locale list yielding a null
first locale. Google marks the issue fixed without identifying which firmware
contains the fix. [Android configuration source](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/%2B/refs/heads/androidx-autofill-release/android-35/android/app/ConfigurationController.java),
[Android issue 399131926](https://issuetracker.google.com/issues/399131926)

The checksum-verified 0.2.4 release APK rendered the filesystem picker counts
in English and German on a stock API 35 emulator. Changing the app locale from
the system default to German and then to English also completed without an app
crash in logcat. Reproduction on Infinix firmware is still open.

The unreleased picker now omits the count label if the Android plural lookup
throws a null-pointer exception. Folder browsing, selection, and the hidden
files toggle remain available. The workaround changes only picker rendering,
so existing folder settings and extension launches work across app versions.
The 0.2.4 and 0.2.5 artifacts both predate this workaround. The framework
crash runs during Android's own configuration handling and remains outside the
picker recovery.

The Android source gate and all eight instrumentation tests passed on API 35.
The regression test verified both localized counts with working resources and
the fallback when Android's quantity lookup throws.

### 2026-12-26: foreground-service starts and backup-mode process

Play vitals on 2026-12-26 reported two live clusters, with 0.2.6/code 11 the
highest affected version:

| Reports (28 days) | Crash path | Affected |
|---:|---|---|
| 30, about 4 users | `ForegroundServiceStartNotAllowedException` in `WebServerService.onCreate` | API 35-37, codes 6, 9 and 11; bursts of 4-8 per day on a Galaxy F17 5G and a Galaxy Tab S11 Ultra |
| 1, 1 user | `ClassCastException` reading `Ok200Application` in `WebServerService` | API 36, code 11, on the same Galaxy F17 5G model |

**Foreground start.** `onCreate()` entered the foreground for every service
creation, including a sticky restart or a stale notification Stop delivered
while Android disallowed foreground promotion. The exception was uncaught, and
`START_STICKY` let Android try again. Now only an explicit start enters the
foreground. Refusals at the service, controller, and boot receiver are logged
and contained, and a refused start reports the existing "Unable to start
server" error. Changing a running server to Reliable background keeps its
previous mode if Android refuses the service start. A start that returns no
service component counts as a refusal.

**Pending starts.** Android also crashes a process when a service it accepted
for the foreground goes away before calling `startForeground()`. The controller
therefore defers stopping the service while a start is pending. The service
attempts `startForeground()` for every start command, then immediately leaves
the foreground if the start was cancelled or notifications are unavailable.
The controller numbers start and stop requests, so queued work from an older
request cannot undo a newer one. A notification Stop that Android delivers
after accepting a newer start is ignored.

**Application class.** Android's restricted backup/restore process hosts
components in a plain `Application`, which reproduced the reported exception.
The activity now closes in that process, and the service and boot receiver
return without starting a server.

**Behavior change:** every start command is `START_NOT_STICKY`. If Android
kills the process during a Reliable background run, the server stays stopped
until the user starts it or an enabled boot start runs. On the stock API 35
emulator, 0.2.6 did resume serving after a process kill, so this gives up a
recovery that worked there in exchange for not crash-looping elsewhere.

No persisted setting, manifest permission, HTTP contract, deep link, or
controller protocol changed. A sticky restart left over from an older version
stops cleanly, so no upgrade ordering is needed.

Local verification used Debug builds on an API 35 emulator:

- Delaying service creation past Android's 10-second foreground window
  reproduced the vitals exception in 0.2.6 source for Start, Stop, and
  action-less commands. The fixed build survived with no service left behind.
- Cancelling an accepted start, or disabling the notification channel, before
  promotion crashed the first version of this fix with
  `ForegroundServiceDidNotStartInTimeException`. The final version survived.
- Launching the activity and service inside a real full-backup process
  reproduced the `ClassCastException` in 0.2.6 source. The fixed build did not
  crash. The boot receiver's guard has JVM coverage only.

The Android source gate passed, as did all 17 instrumentation tests with All
Files Access granted. Without it, three tests that need a running server skip on
Android 11 and later. Neither fix has been verified on the affected Samsung
firmware or on API 36 and 37.

## Known gaps and next direction

- Play automation is owned by [Android Play publishing](android-play-publishing.md).
  New receipt-bearing candidates support internal publication and same-bundle
  production promotion; older releases remain manual-only. Store-delivered
  acceptance, declarations and review remain separate from build/source proof.
- Before targeting Android 17/API 37, add and test the
  `ACCESS_LOCAL_NETWORK` runtime-permission flow. Target-36 apps must not
  request that permission and retain implicit LAN access through `INTERNET`.
- The first-interface ChromeOS defect is fixed, physically accepted, and
  included in the inspected `android-v0.2.1` signed release candidate. Do not
  claim Play delivery until the maintainer advances that AAB and verifies the
  store-served build. mDNS is deferred; the accepted behavior is the honest
  manual Chromebook IPv4 instruction plus each directly reachable IPv6 URL.
  UPnP WAN mapping is not part of this fix.
- A user-facing IPv6 listener toggle is a possible future feature. It is not
  part of the immediate ChromeOS address correction; until its listener and
  lifecycle semantics are designed, URL discovery must report actual reachable
  IPv4 and IPv6 addresses without treating either family as a substitute for
  the other.
- Treat preservation of existing preferences and SAF grants as best effort.
  There is no migration-release or recovery requirement; invalid access asks
  the user to select a folder again.
- Nineteen offline app locales are qualified through the maintained translation,
  independent review and native-validation pipeline in the localization topic.
- Keep Android and desktop feature work synchronized through their contract and
  black-box tests, not shared runtime source.


## Localization foundation and German

[Tactical 020](../tactical/020-localization-foundation-and-german.md) adds
English/German app release inputs and a source-aware translation pipeline.
The [localization topic](localization.md) and
[workflow](../../scripts/LOCALIZATION.md) own locale availability, independent
review, native catalogs and qualification evidence. Website/store translations
remain separate. [Tactical 022](../tactical/022-german-release-and-device-smoke.md) records the
later actual Play-delivered internal build's physical German smoke and the
1% production submission; it does not infer public approval or endurance. Presentation preferences do not change server
settings, folder grants, HTTP behavior or extension/controller protocol values;
unknown peer diagnostics retain their original text.
