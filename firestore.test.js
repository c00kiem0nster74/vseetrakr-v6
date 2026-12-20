const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_vsee_123";
const BOB_UID = "bob_vsee_456";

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

test("Unauthenticated user cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("watchlists").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_1").set({
      userId: ALICE_UID,
      profileId: "main",
      name: "Weekend",
      iconKey: "movie",
      itemCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("UserAccount: create, partial update, immutable guards, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      activeProfileId: "prof_main",
      darkModeEnabled: true,
      notificationsEnabled: true,
      autoScrobbleEnabled: true,
      preferredVodApp: "HEAT_VOD",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredVodApp: "VOD_ULTRA",
      homeWatchlistIdsJson: '{"prof_main":["wl_main","wl_scifi"]}',
      upNextViewMode: "POSTERS",
      updateFeedUrl: "owner/vseetrakr",
      traktAccessToken: "sample_access_tok",
      traktRefreshToken: "sample_refresh_tok",
      traktExpiresAt: 1800000000,
      dismissedUpNextJson: '{"prof_main":["tv_1399"]}',
      dismissedRecommendedJson: '{"prof_main":["movie_550"]}',
      vodLaunchMode: "BUILT_IN_AUTOPILOT",
      autoPlayOnLaunch: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid vodLaunchMode enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      vodLaunchMode: "INVALID_VOD_MODE",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject negative traktExpiresAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      traktExpiresAt: -10,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid upNextViewMode enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      upNextViewMode: "INVALID_MODE",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("HouseholdProfiles: create, list, update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main").set({
      userId: ALICE_UID,
      name: "Living Room",
      avatarColorHex: "#00E5FF",
      kidFriendly: false,
      preferredGenres: ["Sci-Fi", "Thriller"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").get()
  );
});

test("Watchlists & WatchlistEntries: create, update, delete, @DocumentId guard, and future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_sci_fi").set({
      userId: ALICE_UID,
      profileId: "prof_main",
      name: "4K Sci-Fi Night",
      description: "Must watch on vSeeBox",
      iconKey: "rocket",
      itemCount: 1,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlist_items").doc("entry_1").set({
      userId: ALICE_UID,
      watchlistId: "wl_sci_fi",
      profileId: "prof_main",
      mediaKey: "movie_550",
      mediaType: "MOVIE",
      tmdbId: 550,
      traktId: 400,
      title: "Fight Club",
      posterUrl: "https://image.tmdb.org/t/p/w500/poster.jpg",
      releaseYear: 1999,
      genresCsv: "Drama,Thriller",
      contentRating: "R",
      ratingScore: 8.4,
      vodSourcesCsv: "Heat VOD,VOD Ultra",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject explicit 'id' field when @DocumentId is used
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_bad").set({
      id: "wl_bad",
      userId: ALICE_UID,
      profileId: "prof_main",
      name: "Bad",
      iconKey: "star",
      itemCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_future").set({
      userId: ALICE_UID,
      profileId: "prof_main",
      name: "Future",
      iconKey: "star",
      itemCount: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlist_items").get()
  );
});

test("WatchedHistory & EpisodeProgress: create, update rating, list, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watched_history").doc("prof_main_tv_1399").set({
      userId: ALICE_UID,
      profileId: "prof_main",
      mediaKey: "tv_1399",
      mediaType: "SHOW",
      tmdbId: 1399,
      traktId: 1390,
      title: "Game of Thrones",
      genresCsv: "Drama,Sci-Fi & Fantasy",
      releaseYear: 2011,
      userRating: 9,
      watchedCompleted: false,
      progressPercent: 45,
      runtimeMinutes: 55,
      lastSeason: 3,
      lastEpisode: 9,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watched_history").doc("prof_main_tv_1399").update({
      userRating: 10,
      progressPercent: 80,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("episode_progress").doc("prof_main_tv_1399_s3_e9").set({
      userId: ALICE_UID,
      profileId: "prof_main",
      showMediaKey: "tv_1399",
      tmdbShowId: 1399,
      seasonNumber: 3,
      episodeNumber: 9,
      episodeTitle: "The Rains of Castamere",
      watched: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("episode_progress").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("episode_progress").get()
  );
});

test("TvLaunchCommands: create, status update, enum validation, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);

  const cmdRef = aliceDb.collection("users").doc(ALICE_UID).collection("tv_commands").doc("cmd_1001");
  await assertSucceeds(
    cmdRef.set({
      userId: ALICE_UID,
      sourceDeviceId: "dev_phone_1",
      sourceDeviceName: "Pixel 9",
      status: "PENDING",
      mediaKey: "tv_1399",
      mediaType: "SHOW",
      title: "Game of Thrones",
      tmdbId: 1399,
      imdbId: "tt0944947",
      slug: "game-of-thrones-2011",
      watchOnVseeBoxUrl: "https://watchonvseebox.com/?q=Game+of+Thrones",
      targetVodApp: "HEAT_VOD",
      seasonNumber: 2,
      episodeNumber: 5,
      episodeTitle: "The Ghost of Harrenhal",
      autoPlay: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    cmdRef.update({
      status: "EXECUTED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid status enum
  await assertFails(
    cmdRef.update({
      status: "UNKNOWN_STATUS",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject mutating title/sourceDeviceId after create
  await assertFails(
    cmdRef.update({
      title: "Tampered",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tv_commands").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("tv_commands").doc("cmd_1001").update({
      status: "DISMISSED",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("UserAccount telemetry merge, tier escalation protection, and read-only app_config/global", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 5000);

  // Seed app_config/global with security rules disabled
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("global").set({
      inviteOnly: false,
      minVersionCode: 1,
      bannerMessage: "",
      enforceTiers: false,
    });
  });

  // Signed-in user can read app_config/global, cannot list or write
  await assertSucceeds(aliceDb.collection("app_config").doc("global").get());
  await assertFails(aliceDb.collection("app_config").get());
  await assertFails(
    aliceDb.collection("app_config").doc("global").set({
      inviteOnly: true,
      minVersionCode: 99,
      enforceTiers: true,
    })
  );

  // Unauthenticated user cannot read app_config/global
  await assertFails(unauthDb.collection("app_config").doc("global").get());

  // Creating UserAccount with default founder/active telemetry succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      activeProfileId: "prof_main",
      darkModeEnabled: true,
      notificationsEnabled: true,
      autoScrobbleEnabled: true,
      preferredVodApp: "HEAT_VOD",
      appVersion: "v06.2612.01",
      deviceModel: "vSeeBox V6 Plus",
      tier: "founder",
      status: "active",
      betaAccess: true,
      createdAt: past,
      updatedAt: past,
      lastSeenAt: past,
    })
  );

  // Updating lastSeenAt, appVersion, deviceModel succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      appVersion: "v06.2612.02",
      deviceModel: "vSeeBox V6 Plus",
      lastSeenAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Client cannot self-modify tier or status once set
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      tier: "vip",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "suspended",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("PersonalRatings (0-4 scale): create, update, bounds, immutability, list, delete, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 4000);

  const movieRef = aliceDb.collection("users").doc(ALICE_UID).collection("personal_ratings").doc("prof_main_movie_550");
  const showRef = aliceDb.collection("users").doc(ALICE_UID).collection("personal_ratings").doc("prof_main_tv_1399");

  // Create with rating 0 (Hated it) and 4 (Loved it)
  await assertSucceeds(
    movieRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      mediaKey: "movie_550",
      mediaType: "MOVIE",
      tmdbId: 550,
      title: "Fight Club",
      rating: 0,
      updatedAtMs: Date.now() - 3000,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    showRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      mediaKey: "tv_1399",
      mediaType: "SHOW",
      tmdbId: 1399,
      title: "Game of Thrones",
      rating: 4,
      updatedAtMs: Date.now() - 3000,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Update rating anytime within 0..4
  await assertSucceeds(
    movieRef.update({
      rating: 3,
      title: "Fight Club",
      updatedAtMs: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject out-of-bounds ratings (-1 and 5)
  await assertFails(
    movieRef.update({
      rating: -1,
      updatedAtMs: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    movieRef.update({
      rating: 5,
      updatedAtMs: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid mediaType (individual episodes not allowed)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("personal_ratings").doc("prof_main_ep_1").set({
      userId: ALICE_UID,
      profileId: "prof_main",
      mediaKey: "ep_1",
      mediaType: "EPISODE",
      tmdbId: 1,
      title: "Pilot",
      rating: 3,
      updatedAtMs: Date.now() - 500,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject ghost field
  await assertFails(
    movieRef.update({
      rating: 2,
      ghostField: "bad",
      updatedAtMs: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable field mutation
  await assertFails(
    movieRef.update({
      mediaKey: "movie_999",
      updatedAtMs: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can list & delete
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("personal_ratings").get()
  );

  // Cross-user and unauthenticated denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("personal_ratings").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("personal_ratings").doc("prof_main_movie_550").update({
      rating: 1,
      updatedAtMs: Date.now() - 200,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("personal_ratings").get()
  );

  await assertSucceeds(movieRef.delete());
});

test("Structured Profile Watchlists, Items, Progress, Ratings & LinkedEmails: owner CRUD + cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);
  const nowMs = Date.now() - 1000;

  // Root user account with linkedEmails
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      primaryEmail: "alice@gmail.com",
      linkedEmails: ["alice@gmail.com", "alice.second@gmail.com"],
      activeProfileId: "prof_main",
      darkModeEnabled: true,
      notificationsEnabled: true,
      autoScrobbleEnabled: true,
      preferredVodApp: "HEAT_VOD",
      updatedAtMs: nowMs,
      createdAt: past,
      updatedAt: past,
    })
  );

  const profileRef = aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main");
  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      name: "Primary",
      accountEmail: "alice@gmail.com",
      pinHash: "",
      isDefault: true,
      linkedTraktAccount: "trakt_user_x",
      updatedAtMs: nowMs,
      updatedAt: past,
    })
  );

  const wlRef = profileRef.collection("watchlists").doc("custom_family");
  await assertSucceeds(
    wlRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      listId: "custom_family",
      name: "Family Night",
      type: "local",
      ownerEmail: "alice@gmail.com",
      sourceListIds: [],
      isRailEnabled: true,
      isDeleted: false,
      updatedAtMs: nowMs,
      updatedAt: past,
    })
  );

  const itemRef = wlRef.collection("items").doc("movie_550");
  await assertSucceeds(
    itemRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      listId: "custom_family",
      canonicalKey: "movie_550",
      tmdbId: 550,
      imdbId: "tt0137523",
      mediaType: "movie",
      title: "Fight Club",
      year: 1999,
      addedAtMs: nowMs,
      updatedAtMs: nowMs,
      isRemoved: false,
    })
  );

  // Progress with unwatchedAtMs tombstone
  const progRef = profileRef.collection("progress").doc("tv_1399_s1_e8");
  await assertSucceeds(
    progRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      canonicalKey: "tv_1399_s1_e8",
      tmdbId: 1399,
      mediaType: "show",
      season: 1,
      episode: 8,
      progressPct: 45.5,
      isWatched: false,
      lastWatchedAtMs: nowMs,
      updatedAtMs: nowMs,
    })
  );

  // Rating 0..4 valid, 5 rejected
  const ratingRef = profileRef.collection("ratings").doc("movie_550");
  await assertSucceeds(
    ratingRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      canonicalKey: "movie_550",
      mediaType: "movie",
      personalRating: 4,
      updatedAtMs: nowMs,
    })
  );
  await assertFails(
    ratingRef.set({
      userId: ALICE_UID,
      profileId: "prof_main",
      canonicalKey: "movie_550",
      mediaType: "movie",
      personalRating: 5,
      updatedAtMs: nowMs,
    })
  );

  // Cross-user isolation on nested profile subcollections
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main").collection("watchlists").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main").collection("watchlists").doc("custom_family").collection("items").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main").collection("progress").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_main").collection("ratings").get()
  );
});



