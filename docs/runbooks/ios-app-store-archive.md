# iOS App Store Archive

Use this runbook to turn an accepted iOS source commit into an inspected App
Store archive and IPA. It does not register an App ID, create an App Store
Connect record, create or revoke credentials, upload a build, add testers,
submit for review, or publish an approved version.

The continuing product contract and sanitized status live in
[`../topics/ios-runtime.md`](../topics/ios-runtime.md). The release campaign and
external authority gates live in
[`../tactical/017-ios-store-readiness.md`](../tactical/017-ios-store-readiness.md).
Private account choices and credential locations do not belong here.

## Version and build policy

`MARKETING_VERSION` and `CURRENT_PROJECT_VERSION` in `ios/project.yml` are the
canonical values. Marketing versions use `X.Y.Z`. Build numbers are positive
integers and increase for every App Store Connect upload, including rejected
or TestFlight-only candidates. Never reuse an uploaded build number.

Every candidate needs a matching heading in `ios/CHANGELOG.md`. Regenerate and
commit `ios/OK200.xcodeproj` whenever either value changes. An already installed
release must continue to decode the oldest/current/additive-future settings
fixtures; a version bump does not authorize a persisted-data cutover.

## Non-mutating preflight

From a clean checkout with full Xcode, xcodegen, and ripgrep installed:

```bash
ios/scripts/release-archive.sh --check
```

This verifies the tools, bundle ID, version/build shape, changelog entry,
deployment target, and iPhone/iPad device families. It reports only whether a
distribution identity and the named signing inputs are available; it does not
print account identifiers or credential values.

The ordinary source gate remains unsigned and credential-free:

```bash
scripts/release-check.sh ios
```

## Unsigned archive rehearsal

Use the unsigned mode to exercise the archive structure and exact-artifact
inspection before any signing checkpoint:

```bash
ios/scripts/release-archive.sh --unsigned
```

The command reruns the complete source gate, creates an unsigned Release
`.xcarchive`, and inspects its bundle ID, version/build, deployment target,
device families, arm64 slice, compiled icons, privacy manifest, absence of
DEBUG hooks, and absence of embedded third-party frameworks. Output goes under
the ignored `ios/build/AppStoreRelease/` tree and is never uploadable.

## Private signing configuration

Copy `ios/release.env.example` to ignored `ios/release.local.env`, or export
the same variables from an attended shell. Configure only:

- `IOS_TEAM_ID` for the selected Apple developer team; and
- `IOS_PROVISIONING_PROFILE_SPECIFIER` for the installed, app-specific App
  Store profile.

The Apple Distribution identity and private key must already be available in
the current keychain search list. The script does not import a `.p12`, unlock a
keychain, create a profile, or enable automatic provisioning. It fails if the
explicit identity or configuration is missing.

Do not put passwords, `.p12` data, provisioning-profile data, or `.p8` contents
in the local environment file. Keep it mode-restricted because the team and
profile names are still private account context.

## Signed archive and export

After the signing checkpoint and from a clean tracked worktree:

```bash
ios/scripts/release-archive.sh --signed
```

The command runs the complete source gate, archives with manual Apple
Distribution signing, inspects the archive, generates an ignored export plist,
exports one App Store IPA, and inspects the IPA again. Distribution inspection
requires:

- a valid Apple Distribution signature;
- an exact team/bundle application identifier;
- `get-task-allow=false`;
- an unexpired App Store provisioning profile with no device list;
- no enterprise provisioning; and
- the same runtime, privacy, icon, architecture, and DEBUG-hook checks as the
  unsigned rehearsal.

The output directory is immutable for the command: if it already exists, the
script fails and requires a new explicit `IOS_RELEASE_OUTPUT_DIR`. It writes
the commit, Xcode version, sanitized inspection reports, and IPA SHA-256 under
its ignored `evidence/` directory. The reports say that team/profile matching
passed but do not include their identifiers or signer name.

## Apple validation

Once the correct App Store Connect app record exists, an attended operator may
add `ASC_API_KEY_ID`, `ASC_API_ISSUER_ID`, and `ASC_API_KEY_PATH` to the local
environment and run:

```bash
ios/scripts/release-archive.sh --signed --validate
```

This asks Apple's current `altool` to validate the exported IPA and stores its
response only in the ignored evidence directory. It does not upload a build.
The API-key path must name a mode-restricted local `.p8`; never put its contents
in this repository or a command-line argument.

## Release tag

Prepare a release only from clean `main`. Update `ios/store/en-US/whats_new.txt`
(the App Store "What's New" text, at most 4,000 characters) and add the
`## X.Y.Z (build)` entry to `ios/CHANGELOG.md`. The checked local release helper
requires that changelog/version/build tuple, rejects existing local or remote
tags, and reruns the complete release gate:

```bash
scripts/release-ios.sh 0.1.1 3 --check
scripts/release-ios.sh 0.1.1 3
git push --atomic origin main ios-v0.1.1
```

The helper updates and commits `ios/project.yml` plus the generated project
only when the requested tuple differs from source, then creates the local tag
`ios-vX.Y.Z`. It never pushes. If source already has the tuple, it tags the
already accepted commit without manufacturing an empty commit. Build numbers
always increase; a rejected binary is replaced by the next patch version and
build, never by reusing either.

Tags from before December 2026 used `ios-vX.Y.Z-bN` (`ios-v0.1.0-b1`,
`ios-v0.1.0-b2`). They stay immutable; the workflow no longer accepts that form.

## Release workflow

Pushing `ios-vX.Y.Z` runs `.github/workflows/ios-release.yml` with no further
action:

1. `build-candidate` requires the tag commit on `main`, the matching
   `ios/project.yml` version and changelog entry, imports signing into an
   ephemeral keychain, validates the certificate/profile relationship,
   produces, inspects and Apple-validates the signed IPA, and keeps the IPA
   plus evidence as run artifacts.
2. `upload-candidate` (environment `ios-app-store-upload`) downloads,
   reinspects and uploads that exact IPA.
3. `submit` (same environment) runs `ios/scripts/app-store.mjs release X.Y.Z
   BUILD --submit`. It waits for Apple's processing, moves or creates App Store
   version X.Y.Z, attaches the build, sets What's New, sets automatic release
   after approval, carries the App Review contact forward with
   `ios/store/en-US/review_notes.txt`, and submits for review.

Listing text and screenshots are not synchronized: App Store Connect copies
them from the previous version, and the script only checks that the English
listing exists. The repository's `ios/store/en-US/description.txt` is the
August draft and differs from the live listing, so edit live listing text in
App Store Connect until this repository adopts the live text.

Manual dispatch from an `ios-v` tag rehearses without submitting:

- `build-only` builds and inspects the signed IPA;
- `validate` additionally asks Apple to validate it without creating a build;
- `upload` requires the exact `UPLOAD` confirmation and uploads for TestFlight
  only.

Dispatch `status` from `main` to list App Store versions and their states
through the API without changing anything.

`ios-app-store-upload` admits only `ios-v*` tags and, since December 2026, has
no required reviewer: the tag push is the release decision. Configure the
`IOS_TEAM_ID` and `IOS_ASC_APP_ID` repository variables and the secret names
listed in the private signing runbook; never put their values in workflow
source. The setup step proves the imported certificate is current, belongs to
the expected team, and is one of the profile's developer certificates. It also
proves that the profile is for the exact bundle, is distribution-only, has no
devices, is not enterprise provisioning, and is not expired. The distribution
certificate expires 2027-03-14; renew it and the profile before then.

Jobs remove the temporary `.p12`, profile copy, decoded `.p8`, and ephemeral
keychain on success or failure. The workflow never adds TestFlight testers or
changes price, territories or age-rating answers.

## Acceptance and handoff

Before any upload, review the ignored evidence and reject the candidate if any
expected identity, version, privacy, icon, entitlement, profile, architecture,
or hash check is absent. Copy only sanitized conclusions and the exact IPA hash
into Tactical 017 or a release evidence record.

An unsigned archive proves packaging structure only. A signed/local IPA does
not prove TestFlight or App Store delivery. After upload, the exact distributed
build still requires the physical Files, external-LAN, HTTP, preview,
stop/restart, invalid-root, and foreground/background campaign.

## Qualified first upload

[Tactical024](../tactical/024-nineteen-language-publication.md) records the
first complete `0.1.0 (2)` source/sign/archive/validate/upload run. The
`ios-app-store-upload` environment is configured for exact `ios-v*` tags; its
required maintainer review was removed for tag-driven releases in December
2026. Signing reuses the existing distribution identity
with an app-specific profile; private backup/configuration stay outside this
repository. An encrypted PKCS12 must pass a native macOS `security import`
check: a modern OpenSSL default export can fail macOS MAC verification even
with the correct password. Re-export the same identity in a compatible format
rather than rotating its certificate.

Keep profile-name regexes in quoted variables for Bash3.2. The signing
`--check` mode parses every helper individually before returning; `bash -n`
with multiple paths parses only its first file. The old build1 tag remains
immutable and the repaired candidate uses build2. Source code, settings and
HTTP compatibility remain unchanged.
