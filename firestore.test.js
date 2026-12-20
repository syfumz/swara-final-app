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

function validProfile(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    displayName: "Swara Listener",
    photoUrl: "https://lh3.googleusercontent.com/a/example",
    preferredEngineMode: "AUTO",
    localDataMigrated: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validTrack(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    videoUrl: "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
    title: "Never Gonna Give You Up",
    artist: "Rick Astley",
    durationSeconds: 213,
    thumbnailUrl: "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
    album: "Whenever You Need Somebody",
    viewCount: 1500000,
    liked: true,
    playCount: 3,
    lastPlayedAt: Date.now() - 5000,
    createdAt: ts,
    updatedAt: ts,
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
  }
});

test("Unauthenticated user cannot read or write profile or tracks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tracks").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tracks").doc("dQw4w9WgXcQ").set(validTrack(ALICE_UID))
  );
});

test("Owner can create, read, and partially update profile; invalid engine/ghost/future ts rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfile(ALICE_UID)));
  await assertSucceeds(profileRef.get());

  // Partial update synced engine preference
  await assertSucceeds(
    profileRef.update({
      preferredEngineMode: "WEB_EMBED",
      localDataMigrated: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject list on users collection
  await assertFails(aliceDb.collection("users").get());

  // Reject invalid engine enum
  await assertFails(
    profileRef.update({
      preferredEngineMode: "UNKNOWN_ENGINE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    profileRef.update({
      preferredEngineMode: "AUTO",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt change
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, update, and delete tracks under own subcollection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tracksCol = aliceDb.collection("users").doc(ALICE_UID).collection("tracks");
  const trackRef = tracksCol.doc("dQw4w9WgXcQ");

  // Empty list query succeeds without undefined property error
  await assertSucceeds(tracksCol.get());

  await assertSucceeds(trackRef.set(validTrack(ALICE_UID)));
  await assertSucceeds(trackRef.get());
  await assertSucceeds(tracksCol.get());

  // Partial update (toggle like & increment playCount)
  await assertSucceeds(
    trackRef.update({
      liked: false,
      playCount: 4,
      lastPlayedAt: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId "id" key injection
  await assertFails(
    tracksCol.doc("abcDEF12345").set({
      ...validTrack(ALICE_UID),
      id: "abcDEF12345",
    })
  );

  // Reject immutable videoUrl change
  await assertFails(
    trackRef.update({
      videoUrl: "https://www.youtube.com/watch?v=other",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject negative playCount
  await assertFails(
    trackRef.update({
      playCount: -1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(trackRef.delete());
});

test("Cross-user read, list, write, and delete are strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfile(BOB_UID));
    await db.collection("users").doc(BOB_UID).collection("tracks").doc("bobTrack1").set(validTrack(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tracks").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tracks").doc("bobTrack1").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("tracks").doc("bobTrack1").update({
      liked: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("tracks").doc("bobTrack1").delete());
});

test("Atomic counter assigns SWARA-001 then SWARA-002 and rejects tampering or re-assignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // First user creates counter=1 and profile SWARA-001 in one atomic transaction
  await assertSucceeds(
    aliceDb.runTransaction(async (tx) => {
      const counterRef = aliceDb.collection("counters").doc("users");
      const userRef = aliceDb.collection("users").doc(ALICE_UID);
      tx.set(counterRef, { lastNumber: 1, updatedAt: now });
      tx.set(userRef, {
        ...validProfile(ALICE_UID, now),
        memberNumber: 1,
        swaraId: "SWARA-001",
      });
    })
  );

  // Second user increments counter=2 and gets SWARA-002
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const counterRef = bobDb.collection("counters").doc("users");
      const userRef = bobDb.collection("users").doc(BOB_UID);
      const snap = await tx.get(counterRef);
      const next = snap.data().lastNumber + 1;
      tx.update(counterRef, { lastNumber: next, updatedAt: now });
      tx.set(userRef, {
        ...validProfile(BOB_UID, now),
        memberNumber: next,
        swaraId: "SWARA-002",
      });
    })
  );

  // Reject skipping counter numbers
  const charlieDb = testEnv.authenticatedContext("charlie_789").firestore();
  await assertFails(
    charlieDb.runTransaction(async (tx) => {
      const counterRef = charlieDb.collection("counters").doc("users");
      const userRef = charlieDb.collection("users").doc("charlie_789");
      tx.update(counterRef, { lastNumber: 99, updatedAt: now });
      tx.set(userRef, {
        ...validProfile("charlie_789", now),
        memberNumber: 99,
        swaraId: "SWARA-099",
      });
    })
  );

  // Reject mismatched swaraId format
  await assertFails(
    charlieDb.runTransaction(async (tx) => {
      const counterRef = charlieDb.collection("counters").doc("users");
      const userRef = charlieDb.collection("users").doc("charlie_789");
      tx.update(counterRef, { lastNumber: 3, updatedAt: now });
      tx.set(userRef, {
        ...validProfile("charlie_789", now),
        memberNumber: 3,
        swaraId: "SWARA-001",
      });
    })
  );

  // Reject mutating assigned swaraId / memberNumber
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      memberNumber: 2,
      swaraId: "SWARA-002",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject Alice incrementing counter a second time
  await assertFails(
    aliceDb.runTransaction(async (tx) => {
      const counterRef = aliceDb.collection("counters").doc("users");
      const userRef = aliceDb.collection("users").doc(ALICE_UID);
      tx.update(counterRef, { lastNumber: 3, updatedAt: now });
      tx.update(userRef, {
        memberNumber: 3,
        swaraId: "SWARA-003",
        updatedAt: now,
      });
    })
  );

  // Reject direct counter deletion or list
  await assertFails(aliceDb.collection("counters").get());
  await assertFails(aliceDb.collection("counters").doc("users").delete());
});

