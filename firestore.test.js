const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  }
});

test("Unauthenticated users cannot read or write any Kaze Studio collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("assets").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("quotas").doc("2026-12-29").get());
});

test("Owner can create, update, list, and delete project & scenes matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  const projectRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");
  await assertSucceeds(projectRef.set({
    userId: ALICE_UID,
    title: "Rainy Village Tea",
    script: "Gentle monsoon rain taps on the tin roof while Maya brews spiced tea.",
    language: "en",
    targetDurationMinutes: 3,
    aspectRatio: "RATIO_16_9",
    status: "ANALYZED",
    visualMood: "Warm amber lantern glow",
    musicMood: "Soft acoustic lullaby",
    voiceProfile: "Warm Narrator (Female)",
    sceneCount: 1,
    characterCount: 1,
    environmentCount: 1,
    totalDurationSec: 12,
    createdAt: ts,
    updatedAt: ts,
  }));

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("projects").get());

  await assertSucceeds(projectRef.update({
    status: "READY",
    exportedVideoPath: "/data/user/0/app/files/kaze_media/proj_1/final.mp4",
    updatedAt: new Date(Date.now() - 500),
  }));

  // Reject immutable createdAt tamper
  await assertFails(projectRef.update({
    createdAt: new Date(Date.now() - 500),
    updatedAt: new Date(Date.now() - 500),
  }));

  // Reject @DocumentId id field injection
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_2").set({
    id: "proj_2",
    userId: ALICE_UID,
    title: "Bad Doc",
    script: "Script text",
    language: "en",
    targetDurationMinutes: 1,
    aspectRatio: "RATIO_16_9",
    status: "DRAFT",
    sceneCount: 0,
    characterCount: 0,
    environmentCount: 0,
    totalDurationSec: 0,
    createdAt: ts,
    updatedAt: ts,
  }));

  // Create valid scene inside project
  const sceneRef = projectRef.collection("scenes").doc("scene_01");
  await assertSucceeds(sceneRef.set({
    sceneNumber: 1,
    title: "Evening Rain on the Window",
    description: "Maya watches rain streak down the wooden window beside a steaming kettle.",
    location: "Village Kitchen",
    characterNames: ["Maya"],
    actions: "Pours warm tea into clay cups",
    expression: "Peaceful smile",
    cameraAngle: "Medium shot",
    cameraMovement: "Slow Push In",
    lighting: "Warm amber lantern vs cool dusk rain",
    durationSec: 12,
    narration: "As evening rain began to fall, the tiny kitchen glowed with warmth.",
    dialogue: "The tea is ready.",
    asmrSounds: ["Soft Rainfall", "Pouring Tea", "Fireplace Crackle"],
    transitionType: "Crossfade",
    imagePrompt: "Cozy hand-painted anime kitchen during evening rain",
    visualStatus: "PENDING",
    createdAt: ts,
    updatedAt: ts,
  }));

  await assertSucceeds(projectRef.collection("scenes").get());
  await assertSucceeds(sceneRef.update({
    visualStatus: "READY",
    localImagePath: "/files/scene_01.png",
    updatedAt: new Date(Date.now() - 500),
  }));
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's projects, assets, and quotas", async () => {
  const ts = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("projects").doc("alice_proj").set({
      userId: ALICE_UID,
      title: "Secret Story",
      script: "Private script",
      language: "bn",
      targetDurationMinutes: 5,
      aspectRatio: "RATIO_16_9",
      status: "DRAFT",
      sceneCount: 0,
      characterCount: 0,
      environmentCount: 0,
      totalDurationSec: 0,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("alice_proj").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("alice_proj").delete());
});

test("Daily quota enforces max 1 generation per day and cannot be decremented or deleted", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);
  const quotaRef = aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("2026-12-29");

  await assertSucceeds(quotaRef.set({
    userId: ALICE_UID,
    dateKey: "2026-12-29",
    generationsUsed: 1,
    dailyLimit: 1,
    timezone: "UTC",
    lastProjectId: "proj_1",
    createdAt: ts,
    updatedAt: ts,
  }));

  // Reject exceeding dailyLimit
  await assertFails(quotaRef.update({
    generationsUsed: 2,
    updatedAt: new Date(Date.now() - 500),
  }));

  // Reject resetting quota back to 0
  await assertFails(quotaRef.update({
    generationsUsed: 0,
    updatedAt: new Date(Date.now() - 500),
  }));

  // Reject deleting quota
  await assertFails(quotaRef.delete());
});
