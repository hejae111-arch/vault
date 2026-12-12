const crypto = require("node:crypto");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const express = require("express");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const ApkReader = require("node-apk").ApkReader;

initializeApp();

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-mikevaul-74014997-ec1a-454e-8005-b03478f6582c";
const db = getFirestore(DATABASE_ID);

const app = express();
app.use(
  express.json({
    limit: "5mb",
    verify: (req, _res, buf) => {
      req.rawBody = buf;
    },
  })
);

function sha256Hex(input) {
  return crypto.createHash("sha256").update(input).digest("hex");
}

function timingSafeEqualHex(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  return crypto.timingSafeEqual(Buffer.from(a, "utf8"), Buffer.from(b, "utf8"));
}

async function authenticateBearerToken(req) {
  const header = req.headers.authorization || "";
  if (!header.startsWith("Bearer ")) return null;
  const raw = header.slice(7).trim();
  if (!raw) return null;
  const tokenHash = sha256Hex(raw);
  const snap = await db
    .collectionGroup("developer_tokens")
    .where("tokenHash", "==", tokenHash)
    .where("revoked", "==", false)
    .limit(1)
    .get();
  if (snap.empty) return null;
  const doc = snap.docs[0];
  const userId = doc.ref.parent.parent.id;
  return { userId, tokenDoc: doc.data() };
}

async function downloadAndInspectApk(apkUrl) {
  if (!apkUrl || !apkUrl.startsWith("https://")) {
    throw new Error("APK download URL must use HTTPS.");
  }
  const resp = await fetch(apkUrl, { redirect: "follow" });
  if (!resp.ok) {
    throw new Error(`Failed to download APK asset (HTTP ${resp.status})`);
  }
  const buf = Buffer.from(await resp.arrayBuffer());
  const sha256Hash = sha256Hex(buf);
  const tempPath = path.join(os.tmpdir(), `mv_${Date.now()}_${crypto.randomUUID()}.apk`);
  await fs.promises.writeFile(tempPath, buf);
  try {
    const reader = await ApkReader.open(tempPath);
    const manifest = await reader.readManifest();
    const permissions = (manifest.usesPermissions || []).map((p) => p.name).filter(Boolean);
    return {
      packageName: manifest.package || "",
      versionName: manifest.versionName || "1.0.0",
      versionCode: Number(manifest.versionCode || 1),
      sizeBytes: buf.length,
      sha256Hash,
      permissions: permissions.slice(0, 60),
    };
  } finally {
    await fs.promises.unlink(tempPath).catch(() => {});
  }
}

async function upsertPendingVersion({
  userId,
  accountData,
  accountId,
  name,
  packageName,
  versionName,
  versionCode,
  description,
  whatsNew,
  category,
  appType,
  isGame,
  apkUrl,
  webUrl,
  sha256Hash,
  sizeBytes,
  permissions,
  iconUrl,
  githubRepo,
  sourceLink,
}) {
  const existingSnap = await db
    .collection("apps")
    .where("developerId", "==", userId)
    .where("packageName", "==", packageName)
    .limit(1)
    .get();

  let appRef;
  let existingData = null;
  if (!existingSnap.empty) {
    appRef = existingSnap.docs[0].ref;
    existingData = existingSnap.docs[0].data();
    if (Number(versionCode) <= Number(existingData.versionCode || 0)) {
      throw new Error(
        `Rejected versionCode ${versionCode}: must be greater than current version ${existingData.versionCode}.`
      );
    }
  } else {
    appRef = db.collection("apps").doc();
  }

  const now = FieldValue.serverTimestamp();
  const payload = {
    developerId: userId,
    developerName: existingData?.developerName || accountData?.label || "AI Studio Dev",
    name: name || existingData?.name || packageName,
    tagline: existingData?.tagline || (description || "").slice(0, 120),
    packageName,
    appType,
    isGame: Boolean(isGame),
    category: category || existingData?.category || "Arcade",
    description: description || existingData?.description || "",
    whatsNew: whatsNew || "New release",
    versionName: String(versionName || "1.0.0"),
    versionCode: Number(versionCode || 1),
    sizeBytes: Number(sizeBytes || 0),
    apkUrl: apkUrl || "",
    webUrl: webUrl || "",
    sha256Hash: sha256Hash || "",
    iconUrl: iconUrl || existingData?.iconUrl || "",
    screenshotUrls: existingData?.screenshotUrls || [],
    permissions: permissions || [],
    githubRepo: githubRepo || existingData?.githubRepo || "",
    preferredOrientation: existingData?.preferredOrientation || "auto",
    playerMode: existingData?.playerMode || "single",
    controls: existingData?.controls || ["touch"],
    ageRating: existingData?.ageRating || "Everyone",
    usesAi: existingData?.usesAi ?? true,
    needsInternet: existingData?.needsInternet ?? true,
    aiPlayLimitPerUser: existingData?.aiPlayLimitPerUser ?? 0,
    status: "pending",
    aiSafetyRiskLabel: "Review Recommended",
    aiSafetySummary: "Submitted via backend API / signed GitHub webhook. Pending admin approval.",
    averageRating: existingData?.averageRating ?? 0,
    ratingCount: existingData?.ratingCount ?? 0,
    downloadCount: existingData?.downloadCount ?? 0,
    recentDownloadCount: existingData?.recentDownloadCount ?? 0,
    isFeatured: false,
    sourceAccountId: accountId || existingData?.sourceAccountId || "",
    sourceAccountLabel: accountData?.label || existingData?.sourceAccountLabel || "",
    sourceAccountEmail: accountData?.googleEmail || existingData?.sourceAccountEmail || "",
    sourceLink: sourceLink || webUrl || (githubRepo ? `https://github.com/${githubRepo}` : ""),
    embeddable: true,
    updatedAt: now,
  };
  if (!existingData) {
    payload.createdAt = now;
  }

  await appRef.set(payload, { merge: Boolean(existingData) });
  await appRef.collection("versions").doc().set({
    appId: appRef.id,
    developerId: userId,
    versionName: payload.versionName,
    versionCode: payload.versionCode,
    sha256Hash: payload.sha256Hash,
    apkUrl: payload.apkUrl,
    webUrl: payload.webUrl,
    sizeBytes: payload.sizeBytes,
    whatsNew: payload.whatsNew,
    permissions: payload.permissions,
    status: "pending",
    createdAt: now,
    updatedAt: now,
  });

  return { appId: appRef.id, status: "pending", versionCode: payload.versionCode, sha256Hash: payload.sha256Hash };
}

// POST /api/publish — authenticated via hashed developer token
app.post("/api/publish", async (req, res) => {
  try {
    const authInfo = await authenticateBearerToken(req);
    if (!authInfo) {
      return res.status(401).json({ error: "Missing or invalid developer API token." });
    }
    const {
      name,
      packageName,
      versionName,
      versionCode,
      description,
      whatsNew,
      category,
      iconUrl,
      apkUrl,
      webUrl,
      isGame = true,
      appType,
      githubRepo = "",
    } = req.body || {};

    let meta = {
      packageName: packageName || "",
      versionName: versionName || "1.0.0",
      versionCode: Number(versionCode || 1),
      sizeBytes: 0,
      sha256Hash: "",
      permissions: [],
    };
    if (apkUrl) {
      meta = await downloadAndInspectApk(apkUrl);
    } else if (!webUrl || !webUrl.startsWith("https://")) {
      return res.status(400).json({ error: "Provide either an HTTPS apkUrl or HTTPS webUrl." });
    }

    const resolvedType =
      appType ||
      (apkUrl ? (isGame ? "android_game_apk" : "android_apk") : isGame ? "web_game_url" : "web_url");

    const result = await upsertPendingVersion({
      userId: authInfo.userId,
      accountData: { label: authInfo.tokenDoc.label, googleEmail: "" },
      accountId: "",
      name: name || meta.packageName,
      packageName: meta.packageName,
      versionName: meta.versionName,
      versionCode: meta.versionCode,
      description,
      whatsNew,
      category,
      appType: resolvedType,
      isGame,
      apkUrl: apkUrl || "",
      webUrl: webUrl || "",
      sha256Hash: meta.sha256Hash,
      sizeBytes: meta.sizeBytes,
      permissions: meta.permissions,
      iconUrl,
      githubRepo,
      sourceLink: webUrl || (githubRepo ? `https://github.com/${githubRepo}` : ""),
    });
    return res.status(201).json(result);
  } catch (err) {
    return res.status(400).json({ error: err.message || "Publish failed." });
  }
});

// POST /api/webhooks/github/:userId/:accountId — signed GitHub Release APK receiver
app.post("/api/webhooks/github/:userId/:accountId", async (req, res) => {
  try {
    const { userId, accountId } = req.params;
    const signatureHeader = req.headers["x-hub-signature-256"] || "";
    const globalSecret = process.env.GITHUB_WEBHOOK_SECRET || "";
    if (!globalSecret) {
      return res.status(500).json({ error: "Server GITHUB_WEBHOOK_SECRET is not configured." });
    }
    const expectedSig =
      "sha256=" + crypto.createHmac("sha256", globalSecret).update(req.rawBody || Buffer.alloc(0)).digest("hex");
    if (!timingSafeEqualHex(signatureHeader, expectedSig)) {
      return res.status(401).json({ error: "Invalid GitHub webhook signature." });
    }

    const event = req.headers["x-github-event"];
    if (event !== "release" || req.body?.action !== "published") {
      return res.status(200).json({ ignored: true, reason: "Not a published release event." });
    }

    const accountSnap = await db
      .collection("users")
      .doc(userId)
      .collection("connected_accounts")
      .doc(accountId)
      .get();
    if (!accountSnap.exists) {
      return res.status(404).json({ error: "Connected account not found." });
    }
    const accountData = accountSnap.data();

    const release = req.body.release || {};
    const repoSlug = req.body.repository?.full_name || accountData.githubRepo || "";
    const apkAsset = (release.assets || []).find((a) => (a.name || "").toLowerCase().endsWith(".apk"));
    if (!apkAsset || !apkAsset.browser_download_url) {
      return res.status(200).json({ ignored: true, reason: "Release contains no APK asset." });
    }

    const meta = await downloadAndInspectApk(apkAsset.browser_download_url);
    const result = await upsertPendingVersion({
      userId,
      accountId,
      accountData,
      name: req.body.repository?.name || meta.packageName,
      packageName: meta.packageName,
      versionName: meta.versionName,
      versionCode: meta.versionCode,
      description: req.body.repository?.description || "",
      whatsNew: release.body || `GitHub Release ${release.tag_name || meta.versionName}`,
      category: "Arcade",
      appType: "android_game_apk",
      isGame: true,
      apkUrl: apkAsset.browser_download_url,
      webUrl: "",
      sha256Hash: meta.sha256Hash,
      sizeBytes: meta.sizeBytes,
      permissions: meta.permissions,
      iconUrl: req.body.repository?.owner?.avatar_url || "",
      githubRepo: repoSlug,
      sourceLink: repoSlug ? `https://github.com/${repoSlug}` : "",
    });
    return res.status(201).json(result);
  } catch (err) {
    return res.status(400).json({ error: err.message || "Webhook processing failed." });
  }
});

const port = process.env.PORT || 8080;
app.listen(port, () => {
  console.log(`Mike Vault webhook service listening on port ${port}`);
});
