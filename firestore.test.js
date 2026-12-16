const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated user cannot read or write any user profile or music memory", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("favorite_artists").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("art_1").set({
      userId: ALICE_UID,
      name: "Los Cadetes de Linares",
      genreHint: "Norteño clásico",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Authenticated owner can create, read, update, and delete user profile and favorites", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      defaultPlayerPackage: "com.google.android.apps.youtube.music",
      djEnergyLevel: "Equilibrado",
      djActiveSessionMood: "Norteño Clásico",
      memoryEnabled: true,
      djExplainRecommendations: true,
      djAvoidRepeats: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      djEnergyLevel: "Alto",
      updatedAt: updated,
    })
  );

  // Immutable createdAt cannot be mutated
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Favorite artist create + partial update + delete
  const artistRef = aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("artist_1");
  await assertSucceeds(
    artistRef.set({
      userId: ALICE_UID,
      name: "Vicente Fernández",
      genreHint: "Ranchera",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(artistRef.update({ genreHint: "Ranchera clásica", updatedAt: updated }));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").get());
  await assertSucceeds(artistRef.delete());

  // Favorite genre, track, playlist, and request history
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_genres").doc("genre_1").set({
      userId: ALICE_UID,
      name: "Norteño clásico",
      eraHint: "80s",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_tracks").doc("track_1").set({
      userId: ALICE_UID,
      title: "Amor Eterno",
      artist: "Juan Gabriel",
      albumOrEra: "1984",
      searchQuery: "Amor Eterno Juan Gabriel",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("preferred_playlists").doc("pl_1").set({
      userId: ALICE_UID,
      name: "Noche Romántica",
      moodOrGenre: "Baladas",
      searchQuery: "Los Bukis baladas",
      preferredPlatform: "YouTube Music",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("request_history").doc("hist_1").set({
      userId: ALICE_UID,
      userPrompt: "Pon música norteña clásica",
      djReply: "Abriendo búsqueda de Los Cadetes de Linares",
      resolvedQuery: "Los Cadetes de Linares éxitos",
      targetAppName: "YouTube Music",
      actionStatusLabel: "Abierta como búsqueda",
      genreTag: "Norteño clásico",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Shadow update ghost fields, @DocumentId id key, future timestamps, and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Reject ghost field & @DocumentId 'id' inside payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("bad_1").set({
      id: "bad_1",
      userId: ALICE_UID,
      name: "Los Bukis",
      genreHint: "Grupero",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("bad_2").set({
      userId: ALICE_UID,
      name: "Los Bukis",
      genreHint: "Grupero",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("bad_3").set({
      userId: ALICE_UID,
      name: "Los Bukis",
      genreHint: "Grupero",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Create valid doc as Alice, verify Bob cannot read or modify it
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("art_alice").set({
      userId: ALICE_UID,
      name: "Ramón Ayala",
      genreHint: "Norteño",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("art_alice").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorite_artists").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("art_alice").update({
      name: "Hacked",
      updatedAt: created,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("favorite_artists").doc("art_alice").delete()
  );
});

test("Listing /users collection is denied and cross-user profile/subcollection access is blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      defaultPlayerPackage: "com.google.android.apps.youtube.music",
      djEnergyLevel: "Equilibrado",
      djActiveSessionMood: "Sesión libre",
      memoryEnabled: true,
      djExplainRecommendations: true,
      djAvoidRepeats: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Listing /users is prohibited even for signed-in users
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").get());

  // Bob cannot get, update, or delete Alice's profile or request history
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ djEnergyLevel: "Alto", updatedAt: created }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("request_history").get());
});

test("Batched DJ turn writes, immutable request_history, and paginated/filtered queries match rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // Seed user profile first
  const userRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(
    userRef.set({
      userId: ALICE_UID,
      defaultPlayerPackage: "com.google.android.apps.youtube.music",
      djEnergyLevel: "Equilibrado",
      djActiveSessionMood: "Sesión libre",
      memoryEnabled: true,
      djExplainRecommendations: true,
      djAvoidRepeats: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Atomic batch write: update profile mood + create artist + create genre + create history
  const batch = aliceDb.batch();
  batch.update(userRef, { djActiveSessionMood: "Norteño Clásico", updatedAt: updated });
  batch.set(userRef.collection("favorite_artists").doc("art_batch_1"), {
    userId: ALICE_UID,
    name: "Los Tigres del Norte",
    genreHint: "Norteño",
    createdAt: updated,
    updatedAt: updated,
  });
  batch.set(userRef.collection("favorite_genres").doc("gen_batch_1"), {
    userId: ALICE_UID,
    name: "Norteño Clásico",
    eraHint: "90s",
    createdAt: updated,
    updatedAt: updated,
  });
  batch.set(userRef.collection("request_history").doc("hist_batch_1"), {
    userId: ALICE_UID,
    userPrompt: "Pon norteño clásico de los 90",
    djReply: "Poniendo a Los Tigres del Norte en YouTube Music",
    resolvedQuery: "Los Tigres del Norte éxitos 90s",
    targetAppName: "YouTube Music",
    actionStatusLabel: "Abierta como búsqueda",
    genreTag: "Norteño Clásico",
    createdAt: updated,
    updatedAt: updated,
  });
  await assertSucceeds(batch.commit());

  // request_history is append-only (updates must fail)
  await assertFails(
    userRef.collection("request_history").doc("hist_batch_1").update({
      djReply: "Tampered",
      updatedAt: updated,
    })
  );

  // Filtered + ordered paginated queries mirror repository queries
  await assertSucceeds(
    userRef.collection("request_history")
      .where("targetAppName", "==", "YouTube Music")
      .orderBy("createdAt", "desc")
      .limit(15)
      .get()
  );
  await assertSucceeds(
    userRef.collection("request_history")
      .orderBy("createdAt", "desc")
      .limit(15)
      .get()
  );
});

