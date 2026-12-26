const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_1";
const BOB_UID = "bob_user_2";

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

test("Unauthenticated user cannot read or write any user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/qa_items`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/sessions`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/qa_items`).doc("qa_1").set({
      userId: ALICE_UID,
      question: "Tell me about Pakistan.",
      answer: "Pakistan is a diverse country in South Asia.",
      topic: "Pakistan",
      sourceLanguage: "EN",
      mastery: "NEW",
      practiceCount: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, list, and delete Q&A items matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const qaRef = aliceDb.collection(`users/${ALICE_UID}/qa_items`).doc("qa_1");

  await assertSucceeds(
    qaRef.set({
      userId: ALICE_UID,
      question: "Why is Pakistan geographically important?",
      answer: "Pakistan connects South Asia, Central Asia, and the Middle East via the Arabian Sea.",
      topic: "Pakistan",
      sourceLanguage: "MIXED",
      mastery: "NEW",
      originalDraft: "Pakistan ki geography kyun ahem hai?",
      keyPoints: ["Strategic crossroads", "Arabian Sea coastline", "CPEC corridor"],
      practiceCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/qa_items`).get());

  await assertSucceeds(
    qaRef.update({
      mastery: "PRACTICING",
      practiceCount: 1,
      lastScore: 8,
      lastPracticedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    qaRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId `id` field inside create payload
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/qa_items`).doc("qa_bad").set({
      id: "qa_bad",
      userId: ALICE_UID,
      question: "Sample question?",
      answer: "Sample answer.",
      topic: "General",
      sourceLanguage: "EN",
      mastery: "NEW",
      practiceCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/qa_items`).doc("qa_future").set({
      userId: ALICE_UID,
      question: "Future question?",
      answer: "Answer.",
      topic: "General",
      sourceLanguage: "EN",
      mastery: "NEW",
      practiceCount: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(qaRef.delete());
});

test("Cross-user isolation blocks reading or mutating another user's Q&A items and sessions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const past = new Date(Date.now() - 10000);
    await ctx.firestore().collection(`users/${BOB_UID}/qa_items`).doc("bob_qa").set({
      userId: BOB_UID,
      question: "Bob's private question?",
      answer: "Bob's private answer.",
      topic: "Career",
      sourceLanguage: "EN",
      mastery: "NEW",
      practiceCount: 0,
      createdAt: past,
      updatedAt: past,
    });
    await ctx.firestore().collection(`users/${BOB_UID}/sessions`).doc("bob_sess").set({
      userId: BOB_UID,
      title: "Bob Interview",
      topic: "Career",
      mode: "INTERVIEW",
      deepThinking: false,
      messageCount: 1,
      mistakesCaught: 0,
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/qa_items`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/qa_items`).doc("bob_qa").get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/sessions`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/sessions`).doc("bob_sess").delete());
});

test("Owner can manage sessions and message turns including structured coaching fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const sessRef = aliceDb.collection(`users/${ALICE_UID}/sessions`).doc("sess_1");

  await assertSucceeds(
    sessRef.set({
      userId: ALICE_UID,
      title: "Pakistan Geography Practice",
      topic: "Pakistan",
      mode: "INTERVIEW",
      deepThinking: true,
      messageCount: 1,
      mistakesCaught: 2,
      avgScore: 7.5,
      lastPreview: "Nice answer! Just polish one tense.",
      createdAt: created,
      updatedAt: created,
    })
  );

  const msgRef = sessRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      role: "MODEL",
      text: "Great effort! Here is how to make your answer sharper.",
      relatedQuestion: "Tell me about Pakistan's mountains.",
      correctedVersion: "Pakistan is home to five of the world's fourteen highest peaks, including K2.",
      mistakes: ["Subject-verb agreement: 'Pakistan have' -> 'Pakistan has'"],
      improvements: ["Mention K2 and the Karakoram range for stronger impact."],
      score: 8,
      englishFromUrdu: "Pakistan is blessed with towering mountain ranges.",
      sourceLabel: "Pakistan geography briefing",
      savedToBank: false,
      createdAt: created,
    })
  );

  // Only savedToBank is mutable on messages
  await assertSucceeds(msgRef.update({ savedToBank: true }));
  await assertFails(msgRef.update({ text: "Tampered text" }));
  await assertSucceeds(sessRef.collection("messages").orderBy("createdAt").get());
  await assertSucceeds(msgRef.delete());
  await assertSucceeds(sessRef.delete());
});
