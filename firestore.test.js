const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Hari Listener",
    photoUrl: "https://example.com/avatar.png",
    themeMode: "DARK_GLASS",
    audioQuality: "320kbps",
    preferredLanguage: "Tamil",
    autoplayEnabled: true,
    crossfadeSeconds: 4,
    playbackSpeed: 1.0,
    totalListeningSeconds: 1200,
    streakDays: 3,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validLikedSong(uid, songId, ts) {
  return {
    userId: uid,
    songId,
    title: "Aasa Kooda",
    artist: "Sai Abhyankkar",
    album: "Aasa Kooda",
    artworkUrl: "https://c.saavncdn.com/artwork.jpg",
    durationSec: 215,
    language: "tamil",
    year: "2024",
    createdAt: ts,
  };
}

function validPlaylist(uid, ts) {
  return {
    userId: uid,
    name: "Tamil Late Night Vibes",
    description: "Anirudh & A.R. Rahman chill favorites",
    artworkUrl: "",
    visibility: "PRIVATE",
    folder: "Moods",
    trackCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user: denied across all Hari Tunes collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, past)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("likedSongs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("history").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("followedArtists").get());
});

test("UserProfile: owner create, partial update, immutability & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update allowed fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT_GLASS",
      audioQuality: "160kbps",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "SYSTEM",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user isolation & no user listing
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: new Date(Date.now() - 500) }));
});

test("LikedSongs: owner CRUD, list query & strict schema validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("song_abc123").set(
      validLikedSong(ALICE_UID, "song_abc123", past)
    )
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").orderBy("createdAt", "desc").get()
  );

  // Reject extra @DocumentId 'id' field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("song_bad").set({
      ...validLikedSong(ALICE_UID, "song_bad", past),
      id: "song_bad",
    })
  );

  // Cross-user denial
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("likedSongs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("song_abc123").delete());

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("song_abc123").delete());
});

test("Playlists & Tracks: owner CRUD, parent existence check & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Track under non-existent playlist fails parent exists() check
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("missing_pl").collection("tracks").doc("tr_1").set({
      userId: ALICE_UID,
      songId: "s1",
      title: "Why This Kolaveri Di",
      artist: "Anirudh Ravichander",
      album: "3",
      artworkUrl: "",
      durationSec: 260,
      language: "tamil",
      position: 0,
      createdAt: past,
    })
  );

  // Create playlist then add track
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_01").set(validPlaylist(ALICE_UID, past))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_01").collection("tracks").doc("tr_1").set({
      userId: ALICE_UID,
      songId: "s1",
      title: "Why This Kolaveri Di",
      artist: "Anirudh Ravichander",
      album: "3",
      artworkUrl: "",
      durationSec: 260,
      language: "tamil",
      position: 0,
      createdAt: past,
    })
  );

  // Update playlist metadata
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_01").update({
      name: "Anirudh Essentials",
      visibility: "PUBLIC",
      trackCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reorder track position
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_01").collection("tracks").doc("tr_1").update({
      position: 2,
    })
  );

  // Bob cannot list Alice's playlists or tracks
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_01").collection("tracks").get());
});

test("History & FollowedArtists: owner create/list/delete & immutable update denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").doc("hist_1").set({
      userId: ALICE_UID,
      songId: "song_1",
      title: "Munbe Vaa",
      artist: "A.R. Rahman",
      album: "Sillunu Oru Kaadhal",
      artworkUrl: "",
      durationSec: 360,
      listenedSec: 240,
      language: "tamil",
      genre: "Romantic",
      playedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").orderBy("playedAt", "desc").limit(50).get()
  );
  // History entries cannot be mutated
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").doc("hist_1").update({ listenedSec: 999 })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("followedArtists").doc("ar_rahman").set({
      userId: ALICE_UID,
      name: "A.R. Rahman",
      artworkUrl: "",
      createdAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("followedArtists").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("followedArtists").get()
  );
});
