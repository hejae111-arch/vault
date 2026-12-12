const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_123";
const BOB_UID = "bob_user_456";
const ADMIN_UID = "admin_mike_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowTs(ctx) {
  return new Date();
}

function validUserPayload(uid, role = "user") {
  const now = new Date();
  return {
    userId: uid,
    displayName: "Test User",
    email: `${uid}@example.com`,
    photoUrl: "",
    role,
    isBanned: false,
    aiRecommendationsEnabled: true,
    notifyNewApps: true,
    notifyAppUpdates: true,
    notifyWishlistUpdates: true,
    consentAccepted: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validAppPayload(devId, status = "pending") {
  const now = new Date();
  return {
    developerId: devId,
    developerName: "Alice Studio",
    name: "JARVIS HUD Game",
    tagline: "Futuristic puzzle challenge",
    packageName: "com.aistudio.jarvishud",
    appType: "web_game_url",
    isGame: true,
    category: "Puzzle",
    description: "Built in Google AI Studio.",
    whatsNew: "v1.0 initial release",
    versionName: "1.0.0",
    versionCode: 1,
    sizeBytes: 1024000,
    apkUrl: "",
    webUrl: "https://example.run.app",
    sha256Hash: "",
    iconUrl: "",
    screenshotUrls: [],
    permissions: [],
    githubRepo: "alice/jarvis-game",
    preferredOrientation: "auto",
    playerMode: "single",
    controls: ["touch"],
    ageRating: "Everyone",
    usesAi: true,
    needsInternet: true,
    aiPlayLimitPerUser: 10,
    status,
    aiSafetyRiskLabel: "Low Risk",
    aiSafetySummary: "No excessive permissions.",
    averageRating: 0,
    ratingCount: 0,
    downloadCount: 0,
    recentDownloadCount: 0,
    isFeatured: false,
    createdAt: now,
    updatedAt: now,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ enabled: true });
    });
  }
});

test("Unauthenticated user cannot read apps or users", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("apps").where("status", "==", "approved").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
});

test("User cannot self-assign admin role on create", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "admin")));
});

test("User can create own profile as developer and cannot read another user profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "developer")));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("Developer cannot self-approve an app on create; pending app is hidden from other users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertFails(aliceDb.collection("apps").doc("app_1").set(validAppPayload(ALICE_UID, "approved")));
  await assertSucceeds(aliceDb.collection("apps").doc("app_1").set(validAppPayload(ALICE_UID, "pending")));

  // Bob cannot get or list Alice's pending app
  await assertFails(bobDb.collection("apps").doc("app_1").get());
  await assertSucceeds(bobDb.collection("apps").where("status", "==", "approved").get());
  // Unfiltered apps list fails for normal user because pending docs exist or rule requires filter/ownership
  await assertFails(bobDb.collection("apps").get());
  // Alice can list her own apps
  await assertSucceeds(aliceDb.collection("apps").where("developerId", "==", ALICE_UID).get());

  // Sequential creation of parent app then initial version succeeds
  const app2Ref = aliceDb.collection("apps").doc("app_2");
  const ver1Ref = app2Ref.collection("versions").doc("ver_1");
  const now = new Date();
  await assertSucceeds(app2Ref.set(validAppPayload(ALICE_UID, "pending")));
  await assertSucceeds(ver1Ref.set({
    appId: "app_2",
    developerId: ALICE_UID,
    versionName: "1.0.0",
    versionCode: 1,
    sha256Hash: "",
    apkUrl: "",
    webUrl: "https://example.run.app",
    sizeBytes: 0,
    whatsNew: "v1",
    permissions: [],
    status: "pending",
    createdAt: now,
    updatedAt: now,
  }));
});

test("Admin can approve app and then normal users can read it", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(aliceDb.collection("apps").doc("app_1").set(validAppPayload(ALICE_UID, "pending")));
  // Bob cannot approve
  await assertFails(bobDb.collection("apps").doc("app_1").update({ status: "approved", updatedAt: new Date() }));
  // Admin approves
  await assertSucceeds(adminDb.collection("apps").doc("app_1").update({ status: "approved", updatedAt: new Date() }));
  // Now Bob can read it
  await assertSucceeds(bobDb.collection("apps").doc("app_1").get());
  const snap = await assertSucceeds(bobDb.collection("apps").where("status", "==", "approved").get());
  if (snap.size !== 1) throw new Error("Expected 1 approved app");
});

test("Normal user cannot read other users' reports or approve reports; admin can", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const now = new Date();

  await assertSucceeds(
    bobDb.collection("reports").doc("rep_1").set({
      appId: "app_1",
      appName: "JARVIS HUD Game",
      reporterId: BOB_UID,
      reason: "scam",
      details: "Test report",
      status: "open",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(aliceDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").get());
  await assertSucceeds(adminDb.collection("reports").get());
});

test("Developer tokens are strictly isolated per user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("developer_tokens").doc("tok_1").set({
      label: "AI Studio Token",
      tokenHash: "a".repeat(64),
      tokenPrefix: "mv_live_abc",
      revoked: false,
      githubRepo: "alice/repo",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("developer_tokens").doc("tok_1").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("developer_tokens").get());
});

test("User can add three connected accounts, rename one, remove one, and keep published games", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const now = new Date();

  for (let i = 1; i <= 3; i++) {
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc(`acc_${i}`).set({
        userId: ALICE_UID,
        label: `Account ${i}`,
        googleEmail: `mike${i}@gmail.com`,
        githubRepo: i === 2 ? "mike/game-repo" : "",
        githubUsername: i === 2 ? "mike" : "",
        webhookSecretHash: "b".repeat(64),
        webhookSecretPrefix: "mv_whsec_1234",
        status: i === 2 ? "GitHub Linked" : "Connected",
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Cross-user read is blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc("acc_1").get());

  // Rename acc_2
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc("acc_2").update({
      label: "Games Account 2",
      updatedAt: new Date(),
    })
  );

  // Publish an app tagged with acc_3, approve it, then remove acc_3
  const taggedApp = {
    ...validAppPayload(ALICE_UID, "pending"),
    sourceAccountId: "acc_3",
    sourceAccountLabel: "Account 3",
    sourceAccountEmail: "mike3@gmail.com",
    sourceLink: "https://game3.run.app",
    embeddable: true,
  };
  await assertSucceeds(aliceDb.collection("apps").doc("tagged_game").set(taggedApp));
  await assertFails(bobDb.collection("apps").doc("tagged_game").get());
  await assertSucceeds(adminDb.collection("apps").doc("tagged_game").update({ status: "approved", updatedAt: new Date() }));

  // Remove acc_3 and verify tagged_game remains readable
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("connected_accounts").doc("acc_3").delete());
  const gameSnap = await assertSucceeds(bobDb.collection("apps").doc("tagged_game").get());
  if (!gameSnap.exists) throw new Error("Published game should not be deleted when account is removed");
});

test("Developer can submit AI-generated icon and screenshot data URLs within bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const payload = {
    ...validAppPayload(ALICE_UID, "pending"),
    iconUrl: "data:image/webp;base64," + "A".repeat(4096),
    screenshotUrls: [
      "data:image/webp;base64," + "B".repeat(12000),
      "https://example.com/screen2.png",
    ],
  };
  await assertSucceeds(aliceDb.collection("apps").doc("ai_art_game").set(payload));
});


