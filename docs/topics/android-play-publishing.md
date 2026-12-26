# Android Play publishing

Topic: store-publishing

Status: **Automated tag-to-production Play publishing is active** (accepted
2026-12-07). The November 2026 All Files Access review cleared (Console
reconciled on 2026-12-07 with nothing in review, last publication 2026-11-04,
and Policy status "No issues found"; see [Tactical 024](../tactical/024-nineteen-language-publication.md#outcome-reconciliation-2026-12-07)
and [Tactical 025](../tactical/025-android-storage-access-review.md)).
The unretried 0.2.5/code 10 production promotion was superseded by the
tag-driven releases below:

- **Android 0.2.6 / code 11 (2026-12-07):** First release through the automated
  tag-to-production pipeline: [tag build 47807502758](https://github.com/kzahel/web-server-chrome/actions/runs/47807502758)
  → [release dispatch 47808760982](https://github.com/kzahel/web-server-chrome/actions/runs/47808760982)
  → [publication 47808800341](https://github.com/kzahel/web-server-chrome/actions/runs/47808800341)
  (internal `completed` and production `completed` / 100%, superseding code 9,
  deployment `8346159841`, AAB SHA-256
  `a559e64300060e42c03fb12e2c883c0120d9403fc91ff8384ce7f9cfb61d2c0b`). Live
  production delivery was subsequently observed in Play Vitals for code 11.
- **Android 0.2.7 / code 12 (2026-12-26):** Submitted through the same
  tag-to-production pipeline: [tag build 51984752355](https://github.com/kzahel/web-server-chrome/actions/runs/51984752355)
  → [release dispatch 51986094665](https://github.com/kzahel/web-server-chrome/actions/runs/51986094665)
  → [publication 51986118025](https://github.com/kzahel/web-server-chrome/actions/runs/51986118025)
  (internal `completed` and production `completed` / 100%, superseding code 11,
  deployment `8866572015`, AAB SHA-256
  `d003613570932272b2e9f0025f658618201be76e014b793874ce208f627d7195`, status
  `submitted`). API submission is distinct from Google Play review approval and
  public store availability; Play-delivered physical acceptance and post-rollout
  Vitals monitoring for code 12 remain open.

Historical evidence from earlier manual/staged campaigns lives in
[Tactical 024](../tactical/024-nineteen-language-publication.md) (nineteen
languages and 0.2.4/0.2.5 reconciliation), Tactical 022 (German release), and
Tactical 021 (infrastructure qualification). Scheduled advancement stays
report-only. Private account identities stay in operational inventory.

## All Files Access review

**Accepted decision, 2026-11-01:** retain `MANAGE_EXTERNAL_STORAGE` and defend
in-place whole-storage serving as a core capability. The [runtime decision](android-runtime.md#storage-access-policy-evidence)
distinguishes ordinary selected-subfolder serving from complete internal
shared-storage, Downloads, and SD-card trees. Android 11+ SAF restrictions
prevent the latter grants; MediaStore does not supply equivalent arbitrary
non-media tree access. This is evidence for Google's eligibility assessment,
not a guarantee of approval. Do not claim backup, remote editing, protected
app-private access, or every file on the device.

The linked enforcement email and Console were inspected through Machine Control.
Console confirmed All Files Access Permission policy: **Access to device storage
not required**, with the previous version remaining available. Submission activity
identified the rejected October 29 submission as 0.2.4/code 9, rejected November 1.
The original technical declaration explained only activation (SAF by default and
a checkbox), rather than why narrower alternatives lose the complete-tree mode.
The old listing likewise omitted whole-storage serving.

The maintainer explicitly authorized the video, supporting changes and appeal.
The **incorrect decision** appeal was submitted November 1, 2026 at **12:57 PM
Console time**. Both the “Appeal submitted” result and “View submitted appeal”
receipt were independently read back. The 935-character explanation identifies
the blocked roots, root-level/new top-level content, non-media access, user
controls, and the published exception where alternatives substantially impair
core functionality. It links the unlisted 30-second review video. Google says
replies go to the account owner and may take up to seven days. No extra contacts
were added. Exact text, private account/issue identifiers and video URL remain
in ignored operational receipts, not public Git history.

The declaration now has a 422/500-character feature answer, a 493/500-character
technical answer and the new video URL; **Core functionality** remains selected.
Save success and exact field values were verified. English listing source is
maintained in [`android/play/store-listing/en-US`](../../android/play/store-listing/en-US/).
The 77-character short description and 2,323-character full description were
saved and read back before submission. Publishing overview confirms **Changes
in review / 3 changes sent for review**: both descriptions and the pre-existing,
previously authorized **0.2.4 Start full rollout**. The updated All Files
declaration appears under information to be considered in that review. No
new version, bundle, staged fraction, image asset, or privacy URL was introduced.
Managed publishing remains off; approval may publish the submitted changes.

The actually linked [privacy policy](https://graehlarts.com/privacy.html) was
updated and deployed from its owning website repository. It explains Android
permission scope, selected roots, read-only HTTP, network exposure, revocation,
protected private data, and no developer-operated file upload. **Android LAN
access defaults on**; serving starts explicitly and the user can disable LAN
before starting. An initial draft incorrectly said off and was corrected before
submission, including in the live policy. The separate Apple-oriented policy
page in this repository is not the Play-linked policy.

The uploaded video uses the signed, non-debuggable GitHub release APK for
0.2.4/code 9 from the rejected AAB's source. It shows Android 12's three blocked
picker selections, the real Settings grant, and external same-Wi-Fi downloads
from internal storage, Downloads and an SD-card file reached through `/storage`.
This is not a Play-delivered APK acceptance run. Anonymous video lookup verified
reviewer access. The current release's direct SD-root discovery limitation and
the separately tested source fix are explicit in Tactical 025.

Outcome: Console reconciliation on 2026-12-07 confirmed nothing remained in
review, last publication 2026-11-04, and Policy status "No issues found". The
unretried 0.2.5/code 10 production target was superseded by 0.2.6/code 11 (and
subsequently 0.2.7/code 12) through the tag-driven pipeline above. Retain the
immutable historical release artifacts and exact-release receipts in case Google
requests future re-verification. Permission removal still requires a new
explicit product decision and persisted-root/boot migration planning. Google's
[policy](https://support.google.com/googleplay/android-developer/answer/10467955?hl=en)
and [declaration guidance](https://support.google.com/googleplay/android-developer/answer/9214102?hl=en)
remain the external eligibility contract.

## Release contract

Android tags build signed APK/AAB candidates after source and instrumentation
checks, then publish them to Play without further action (accepted December 7,
2026: a pushed tag is the release decision). The existing signer, package, supported OS
range and asset names remain unchanged. Additive build.json binds the AAB
SHA-256 to its exact source, tag, version and successful build run; SHA256SUMS
covers the receipt too. Published candidate assets must never be replaced.
Android releases use latest=false so the existing desktop GitHub Latest/updater path is preserved.

Play publication always runs as `android-play-publish.yml` dispatched from
main, because the Workload Identity condition admits only that. For a tag,
`android-play-release.yml` performs the dispatch after tag Android CI succeeds:
internal `completed`, then a `promote` job moves the same bundle to production
as selected by `ANDROID_PLAY_AUTO_PRODUCTION` (default `completed`; `staged`,
`none` or `off`). Before Google auth, the
publisher requires a successful exact-source main CI run, a successful tag-push
Android CI run, a tag on main, matching tagged Gradle versions and matching
permanent GitHub release assets. Older candidates lacking a receipt remain
manual-only; this is an intentional fail-closed compatibility boundary.

Internal publication may upload. Production only promotes a bundle Play
already holds, comparing Play's SHA-256 with the same candidate. Credentials
are short-lived OIDC/WIF tokens, with separate app-scoped testing/production
service accounts and exact workflow/ref/environment restrictions. Build jobs
receive no Play credentials. The production environment no longer
requires a GitHub reviewer; halt keeps a separate main-only environment.

Each operation uses one edit, validates before commit, discards uncommitted
edits on failure, and never retries an ambiguous commit. ERROR_IF_IN_REVIEW
preserves an existing Google review. Downgrades, unrelated drafts, unfinished
rollouts and decreasing rollout fractions fail closed. See Google's
[edit commit contract](https://developers.google.com/android-publisher/api-ref/rest/v3/edits/commit).
A successful submission is not a claim of approval or store availability.

## Staged rollout

`android/play-rollout.json` provides standard-7d: 1%, 5%, 20%, 50%, 100%, with
24/24/48/48 hours minimum dwell. An explicit promotion pins its steps in the
GitHub deployment ledger (`play-production`, task `play-release`). Later edits
to the plan file do not change an active rollout. No scheduled job starts a
rollout. Console drift pauses automation until explicitly reconciled.

The daily advancer defaults to report mode. Act mode makes at most one step
or halts a regression. Rates use user-weighted daily user-perceived crash/ANR
metrics, a minimum 200 user-days, absolute limits and comparison with the
previous production version. Reporting uses the API's daily Los Angeles
calendar/freshness, not a UTC approximation. JSTorrent's report-count fallback
is available when Play publishes no rates: it compares affected user-days
with the previous version scaled to rollout fraction. It is a weaker signal
than exposure-based rates and is identified in the receipt. Missing/stale
freshness holds. Keep report mode until the app's live evidence is reviewed.

## Operations and recovery

Follow `docs/runbooks/android-play-publishing.md`. Listing, declarations,
pricing, countries, tester membership and app review remain separate Console
concerns. Existing extension/controllers and store apps keep updating
independently under the compatibility corpus; no coordinated app update is
required by publishing infrastructure.

Every attempted CLI operation with a receipt path leaves a sanitized failure
receipt too. Mutating failures explicitly require reconciliation before retry;
an exception does not establish whether the store committed the change.
For an uncertain commit, inspect Play and the receipt before another dispatch.
If Play changed but ledger recording failed, record/acknowledge the exact
current rollout through the rollout workflow before scheduled advancement.
Do not rebuild, replace candidate assets, lower version codes or cancel an
in-review submission to make a retry succeed. Manual Console releases remain
supported; the advancer detects and pauses on divergence.
