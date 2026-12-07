// Prepares and submits an App Store version through the App Store Connect API.
// Shares its command shape with Yep Anywhere's packages/ios/scripts/app-store.mjs
// (see the cross-project store publishing runbook in dotfiles).
//
//   node ios/scripts/app-store.mjs status
//   node ios/scripts/app-store.mjs release <X.Y.Z> <build> [--submit]
//
// release moves the editable version to <X.Y.Z> (creating one after a released
// version), waits for the uploaded build to finish processing, attaches it,
// sets What's New from ios/store/en-US/whats_new.txt, sets automatic release
// after approval, carries the App Review contact forward with the review notes
// from ios/store/en-US/review_notes.txt and, with --submit, submits for review.
// Listing text and screenshots are left as App Store Connect copied them from
// the previous version; they are not synchronized from this repository.
//
// Environment: IOS_ASC_APP_ID, ASC_API_KEY_ID, ASC_API_ISSUER_ID and either
// ASC_API_KEY_PATH or ASC_API_KEY_P8_BASE64. IOS_APP_STORE_RECEIPT optionally
// names a JSON receipt file.
import { createPrivateKey, sign } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { setTimeout as pause } from "node:timers/promises";
import { fileURLToPath } from "node:url";

const BUNDLE_ID = "app.ok200.ios";
const LOCALE = "en-US";
const repo = resolve(fileURLToPath(new URL("../..", import.meta.url)));
const store = join(repo, "ios/store", LOCALE);
const env = process.env;
const required = (name) => {
  if (!env[name]) throw new Error(`Missing ${name}`);
  return env[name];
};
const appId = required("IOS_ASC_APP_ID");
const keyId = required("ASC_API_KEY_ID");
const issuer = required("ASC_API_ISSUER_ID");
const key = createPrivateKey(
  env.ASC_API_KEY_PATH
    ? await readFile(env.ASC_API_KEY_PATH)
    : Buffer.from(required("ASC_API_KEY_P8_BASE64"), "base64"),
);
const origin = "https://api.appstoreconnect.apple.com";
const editable = new Set([
  "PREPARE_FOR_SUBMISSION",
  "DEVELOPER_REJECTED",
  "REJECTED",
  "METADATA_REJECTED",
  "INVALID_BINARY",
]);

function token() {
  const now = Math.floor(Date.now() / 1000);
  const encode = (value) =>
    Buffer.from(JSON.stringify(value)).toString("base64url");
  const payload = `${encode({ alg: "ES256", kid: keyId, typ: "JWT" })}.${encode(
    { iss: issuer, aud: "appstoreconnect-v1", iat: now, exp: now + 600 },
  )}`;
  const signature = sign("sha256", Buffer.from(payload), {
    key,
    dsaEncoding: "ieee-p1363",
  }).toString("base64url");
  return `${payload}.${signature}`;
}

async function api(method, path, body) {
  const url = new URL(path.startsWith("/") ? path : `/v1/${path}`, origin);
  if (url.origin !== origin) throw new Error("Unexpected Apple API origin");
  const response = await fetch(url, {
    method,
    body: body ? JSON.stringify(body) : undefined,
    headers: {
      "content-type": "application/json",
      authorization: `Bearer ${token()}`,
    },
    signal: AbortSignal.timeout(60_000),
  });
  const text = await response.text();
  if (!response.ok) {
    // Apple's error details name the rejected field; they carry no secrets.
    let detail;
    try {
      detail = JSON.parse(text)
        .errors.map((e) => `${e.code}: ${e.detail ?? e.title}`)
        .join("; ");
    } catch {
      detail = text.slice(0, 300);
    }
    throw new Error(
      `App Store Connect ${method} ${url.pathname} returned ${response.status}: ${detail}`,
    );
  }
  return text ? JSON.parse(text) : undefined;
}
const get = async (path) => (await api("GET", path)).data;
const patch = (type, id, attributes) =>
  api("PATCH", `${type}/${id}`, { data: { type, id, attributes } });
const create = async (type, attributes, relationships) =>
  (await api("POST", type, { data: { type, attributes, relationships } })).data;
const one = (type, id) => ({ data: { type, id } });
const versions = () =>
  get(`apps/${appId}/appStoreVersions?filter[platform]=IOS&limit=200`);
const text = async (name) => (await readFile(join(store, name), "utf8")).trim();

async function editableVersion(versionString) {
  const all = await versions();
  const open = all.find((v) => editable.has(v.attributes.appVersionState));
  const existing = all.find(
    (v) => v.attributes.versionString === versionString,
  );
  if (existing && existing !== open)
    throw new Error(
      `Version ${versionString} is already ${existing.attributes.appVersionState}`,
    );
  if (open) {
    if (open.attributes.versionString !== versionString)
      await patch("appStoreVersions", open.id, { versionString });
    return open;
  }
  return create(
    "appStoreVersions",
    { platform: "IOS", versionString },
    { app: one("apps", appId) },
  );
}

async function processedBuild(versionString, buildNumber) {
  const query = new URLSearchParams({
    "filter[app]": appId,
    "filter[version]": buildNumber,
    "filter[preReleaseVersion.version]": versionString,
  });
  // Apple usually finishes processing within 5-30 minutes of upload.
  for (let attempt = 0; attempt < 90; attempt++) {
    const [build] = await get(`builds?${query}`);
    const state = build?.attributes.processingState;
    if (state === "VALID") return build;
    if (state === "FAILED" || state === "INVALID")
      throw new Error(`Build ${versionString} (${buildNumber}) is ${state}`);
    console.log(
      `Waiting for build ${versionString} (${buildNumber}): ${state ?? "not yet visible"}`,
    );
    await pause(30_000);
  }
  throw new Error(`Build ${versionString} (${buildNumber}) did not process`);
}

async function whatsNew(version, firstRelease) {
  const localizations = await get(
    `appStoreVersions/${version.id}/appStoreVersionLocalizations`,
  );
  const localization = localizations.find(
    (l) => l.attributes.locale === LOCALE,
  );
  if (!localization?.attributes.description)
    throw new Error(
      `${LOCALE} listing was not copied to ${version.attributes.versionString}; fill it in App Store Connect`,
    );
  // Apple rejects What's New on an app's first version.
  if (firstRelease) return;
  const notes = await text("whats_new.txt");
  if (!notes || notes.length > 4000 || notes.startsWith("TODO"))
    throw new Error(
      "whats_new.txt must describe this update in 1 to 4000 characters",
    );
  await patch("appStoreVersionLocalizations", localization.id, {
    whatsNew: notes,
  });
}

// Contact details belong to each version. Carry them from the most recent
// version that has them so they never enter CI or this repository.
const reviewDetail = (version) =>
  api("GET", `appStoreVersions/${version.id}/appStoreReviewDetail`).then(
    (response) => response?.data ?? null,
    (error) => {
      if (/ returned 404/.test(error.message)) return null;
      throw error;
    },
  );
async function reviewDetails(version) {
  const fields = [
    "contactFirstName",
    "contactLastName",
    "contactPhone",
    "contactEmail",
    "demoAccountName",
    "demoAccountPassword",
    "demoAccountRequired",
  ];
  const complete = (detail) =>
    detail?.attributes.contactEmail && detail.attributes.contactPhone;
  const current = await reviewDetail(version);
  let source = complete(current) ? current : null;
  if (!source)
    for (const other of (await versions()).filter((v) => v.id !== version.id)) {
      const detail = await reviewDetail(other);
      if (complete(detail)) {
        source = detail;
        break;
      }
    }
  if (!source)
    throw new Error(
      "Set the App Review contact once in App Store Connect for this app",
    );
  const attributes = { notes: await text("review_notes.txt") };
  for (const field of fields)
    if (source.attributes[field] !== undefined)
      attributes[field] = source.attributes[field];
  if (current) await patch("appStoreReviewDetails", current.id, attributes);
  else
    await create("appStoreReviewDetails", attributes, {
      appStoreVersion: one("appStoreVersions", version.id),
    });
}

async function submit(version) {
  const open = await get(
    `reviewSubmissions?filter[app]=${appId}&filter[platform]=IOS&filter[state]=READY_FOR_REVIEW`,
  );
  const submission =
    open[0] ??
    (await create(
      "reviewSubmissions",
      { platform: "IOS" },
      { app: one("apps", appId) },
    ));
  const items = await get(`reviewSubmissions/${submission.id}/items`);
  if (!items.length)
    await create("reviewSubmissionItems", undefined, {
      reviewSubmission: one("reviewSubmissions", submission.id),
      appStoreVersion: one("appStoreVersions", version.id),
    });
  await patch("reviewSubmissions", submission.id, { submitted: true });
  return submission.id;
}

const app = await get(`apps/${appId}`);
if (app.attributes.bundleId !== BUNDLE_ID)
  throw new Error("Wrong App Store Connect application");
const [command, versionString, buildNumber] = process.argv.slice(2);
if (command === "status") {
  for (const v of await versions())
    console.log(
      `${v.attributes.versionString} ${v.attributes.appVersionState} ${v.attributes.releaseType}`,
    );
} else if (command === "release") {
  if (
    !/^\d+\.\d+\.\d+$/.test(versionString ?? "") ||
    !/^[1-9]\d*$/.test(buildNumber ?? "")
  )
    throw new Error("Usage: release <X.Y.Z> <build> [--submit]");
  const released = (await versions()).some(
    (v) => v.attributes.appVersionState === "READY_FOR_DISTRIBUTION",
  );
  const build = await processedBuild(versionString, buildNumber);
  const version = await editableVersion(versionString);
  await api(
    "PATCH",
    `appStoreVersions/${version.id}/relationships/build`,
    one("builds", build.id),
  );
  await patch("appStoreVersions", version.id, {
    releaseType: "AFTER_APPROVAL",
  });
  await whatsNew(version, !released);
  await reviewDetails(version);
  const receipt = {
    appId,
    version: versionString,
    buildNumber,
    buildId: build.id,
    appStoreVersionId: version.id,
    releaseType: "AFTER_APPROVAL",
  };
  if (process.argv.includes("--submit"))
    receipt.reviewSubmissionId = await submit(version);
  console.log(JSON.stringify(receipt, null, 2));
  if (env.IOS_APP_STORE_RECEIPT)
    await writeFile(
      env.IOS_APP_STORE_RECEIPT,
      `${JSON.stringify(receipt, null, 2)}\n`,
    );
} else throw new Error("Expected status or release");
