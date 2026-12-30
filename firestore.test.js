const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CHARLIE_UID = "charlie_uid_003";
const ALICE_PHONE_KEY = "998901112233";
const BOB_PHONE_KEY = "998904445566";
const CHAT_ID = `${ALICE_UID}_${BOB_UID}`;
const SELF_CHAT_ID = `self_${ALICE_UID}`;

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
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

test("Unauthenticated users cannot read or write any Diydor collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastTime();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("phoneDirectory").doc(ALICE_PHONE_KEY).get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      phoneNumber: "+998901112233",
      avatarColorHex: "#0B6E75",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("User profile: owner can create, read, and update; list & cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Aziza Karimova",
      phoneNumber: "+998901112233",
      bio: "Salom Diydor!",
      avatarColorHex: "#0B6E75",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Partial update preserves immutable fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Aziza K.",
      bio: "Toshkent",
      updatedAt: pastTime(1000),
    })
  );

  // Reject immutable createdAt mutation and ghost fields
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );
  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bobur",
      phoneNumber: "+998904445566",
      avatarColorHex: "#D96B43",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );
});

test("Phone directory: exact get allowed for signed-in users, list denied, owner-only write", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(8000);

  await assertSucceeds(
    aliceDb.collection("phoneDirectory").doc(ALICE_PHONE_KEY).set({
      userId: ALICE_UID,
      displayName: "Aziza",
      phoneNumber: "+998901112233",
      avatarColorHex: "#0B6E75",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can look up Alice by exact phone key, but cannot list or overwrite
  await assertSucceeds(bobDb.collection("phoneDirectory").doc(ALICE_PHONE_KEY).get());
  await assertFails(bobDb.collection("phoneDirectory").get());
  await assertFails(
    bobDb.collection("phoneDirectory").doc(ALICE_PHONE_KEY).update({
      displayName: "Hijacked",
      updatedAt: pastTime(1000),
    })
  );
  await assertFails(bobDb.collection("phoneDirectory").doc(ALICE_PHONE_KEY).delete());
});

test("Chats and messages: members read/write with denormalized memberUids, outsiders blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastTime(10000);

  // Participants can check a non-existent deterministic chat ID before creating it; outsiders cannot
  await assertSucceeds(aliceDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).get());

  // Alice creates direct chat with Bob
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Aziza", [BOB_UID]: "Bobur" },
      memberPhones: { [ALICE_UID]: "+998901112233", [BOB_UID]: "+998904445566" },
      memberColors: { [ALICE_UID]: "#0B6E75", [BOB_UID]: "#D96B43" },
      chatType: "DIRECT",
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageAt: ts,
      createdBy: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Aligned list query succeeds for member; unfiltered fails
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(aliceDb.collection("chats").get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).get());

  // Alice sends message matching parent chat memberUids
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      senderName: "Aziza",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Assalomu alaykum, Bobur!",
      edited: false,
      createdAt: pastTime(4000),
      updatedAt: pastTime(4000),
    })
  );

  // Reject spoofed memberUids or outsider message write
  await assertFails(
    charlieDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_hack").set({
      chatId: CHAT_ID,
      senderId: CHARLIE_UID,
      senderName: "Charlie",
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      text: "Intrusion",
      edited: false,
      createdAt: pastTime(3000),
      updatedAt: pastTime(3000),
    })
  );

  // Reject @DocumentId `id` inside payload
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_bad_id").set({
      id: "msg_bad_id",
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      senderName: "Aziza",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Bad id key",
      edited: false,
      createdAt: pastTime(3000),
      updatedAt: pastTime(3000),
    })
  );

  // Update chat preview
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      lastMessageText: "Assalomu alaykum, Bobur!",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: pastTime(3500),
      updatedAt: pastTime(3500),
    })
  );

  // Bob reads messages with aligned query
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(CHAT_ID)
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob cannot edit or delete Alice's message
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      text: "Tampered",
      edited: true,
      updatedAt: pastTime(1000),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").delete()
  );

  // Alice can edit and delete her own message
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      text: "Assalomu alaykum, Bobur aka!",
      edited: true,
      updatedAt: pastTime(1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").delete()
  );
  // Direct chat cannot be deleted
  await assertFails(aliceDb.collection("chats").doc(CHAT_ID).delete());
});

test("Self chat (Saved Messages) can be created and deleted by owner only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(SELF_CHAT_ID).set({
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Aziza" },
      memberPhones: { [ALICE_UID]: "+998901112233" },
      memberColors: { [ALICE_UID]: "#0B6E75" },
      chatType: "SELF",
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageAt: ts,
      createdBy: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(bobDb.collection("chats").doc(SELF_CHAT_ID).get());
  await assertSucceeds(aliceDb.collection("chats").doc(SELF_CHAT_ID).delete());
});
