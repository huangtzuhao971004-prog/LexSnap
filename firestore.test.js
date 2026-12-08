const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validVocabPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    word: "retention",
    normalizedWord: "retention",
    phonetic: "/rɪˈten.ʃən/",
    partOfSpeech: "n.",
    meaningZh: "記憶保留率；保持",
    sourceSentence: "Spaced repetition strengthens long-term retention.",
    sentenceTranslationZh: "間隔重複能強化長期記憶保留率。",
    contextNote: "常與 long-term 或 memory 搭配使用",
    repetitions: 0,
    intervalDays: 0,
    easeFactor: 2.5,
    nextReviewAtMillis: Date.now(),
    masteryLevel: "NEW",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validPrefsPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    reminderEnabled: true,
    reminderHour: 20,
    reminderMinute: 30,
    dailyGoal: 10,
    streakDays: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Unauthenticated user cannot read or write vocab or settings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("vocab").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vocab")
      .doc("retention")
      .set(validVocabPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .get()
  );
});

test("Owner can list empty vocab, create card, update SRS grade, edit note, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const vocabCol = aliceDb.collection("users").doc(ALICE_UID).collection("vocab");

  // Empty subcollection list query (mirrors observeVocabCards)
  await assertSucceeds(vocabCol.get());

  // Create without optional fields (mirrors filterValues { it != null })
  const minimalCard = validVocabPayload(ALICE_UID);
  delete minimalCard.phonetic;
  delete minimalCard.partOfSpeech;
  delete minimalCard.sourceSentence;
  delete minimalCard.sentenceTranslationZh;
  delete minimalCard.contextNote;
  await assertSucceeds(vocabCol.doc("context").set({
    ...minimalCard,
    word: "context",
    normalizedWord: "context",
    meaningZh: "語境；上下文",
  }));

  // Create full card (NO @DocumentId `id` field)
  await assertSucceeds(vocabCol.doc("retention").set(validVocabPayload(ALICE_UID)));

  // Action 1: SM-2 review grade update (mirrors recordReviewGrade)
  await assertSucceeds(
    vocabCol.doc("retention").update({
      repetitions: 1,
      intervalDays: 1,
      easeFactor: 2.5,
      nextReviewAtMillis: Date.now() + 86400000,
      masteryLevel: "LEARNING",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 2: Edit meaning & context note (mirrors updateWordDetails)
  await assertSucceeds(
    vocabCol.doc("retention").update({
      meaningZh: "記憶保留率；留存",
      contextNote: "複習重點單字",
      sourceSentence: "Active recall improves retention.",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Delete card
  await assertSucceeds(vocabCol.doc("retention").delete());
});

test("Vocab security bounds reject ghost fields, immutable mutation, future timestamp, and cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceVocab = aliceDb.collection("users").doc(ALICE_UID).collection("vocab");

  await assertSucceeds(aliceVocab.doc("retention").set(validVocabPayload(ALICE_UID)));

  // Reject @DocumentId `id` field or ghost field on create
  await assertFails(
    aliceVocab.doc("ghost_word").set(validVocabPayload(ALICE_UID, { id: "ghost_word" }))
  );
  await assertFails(
    aliceVocab.doc("ghost_word2").set(validVocabPayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject future timestamp
  await assertFails(
    aliceVocab
      .doc("future_word")
      .set(validVocabPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject invalid masteryLevel enum
  await assertFails(
    aliceVocab
      .doc("bad_enum")
      .set(validVocabPayload(ALICE_UID, { masteryLevel: "EXPERT" }))
  );

  // Reject immutable createdAt mutation on update
  await assertFails(
    aliceVocab.doc("retention").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read, list, update, delete
  const bobViewOfAlice = bobDb.collection("users").doc(ALICE_UID).collection("vocab");
  await assertFails(bobViewOfAlice.get());
  await assertFails(bobViewOfAlice.doc("retention").get());
  await assertFails(
    bobViewOfAlice.doc("retention").update({
      meaningZh: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobViewOfAlice.doc("retention").delete());
});

test("UserPreferences CRUD, streak updates, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const prefsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("settings")
    .doc("preferences");

  // Create preferences
  await assertSucceeds(prefsRef.set(validPrefsPayload(ALICE_UID)));

  // Action 1: Reminder update
  await assertSucceeds(
    prefsRef.update({
      reminderEnabled: true,
      reminderHour: 21,
      reminderMinute: 15,
      dailyGoal: 20,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 2: Streak update
  await assertSucceeds(
    prefsRef.update({
      streakDays: 3,
      lastReviewedDate: "2026-12-08",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Reject out-of-range hour
  await assertFails(
    prefsRef.update({
      reminderHour: 25,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject cross-user read/write
  const bobPrefsRef = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("settings")
    .doc("preferences");
  await assertFails(bobPrefsRef.get());
  await assertFails(
    bobPrefsRef.update({
      streakDays: 999,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});
