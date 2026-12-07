const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_miner_01";
const BOB_UID = "bob_miner_02";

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

test("Unauthenticated users cannot read or write wallets or preferences", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("wallets").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("w1")
      .set({
        userId: ALICE_UID,
        label: "Test BTC",
        coin: "BTC",
        poolProvider: "NERDMINER",
        walletAddress: "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh",
        rigPowerWatts: 15,
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("preferences")
      .doc("settings")
      .get()
  );
});

test("Owner can create, list, partially update, and delete TrackedWallet matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const walletRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("wallets")
    .doc("wallet_btc_1");

  // Exact Kotlin create payload (no @DocumentId `id` field, optional custom fields omitted)
  await assertSucceeds(
    walletRef.set({
      userId: ALICE_UID,
      label: "Pixel Lab Miner",
      coin: "BTC",
      poolProvider: "NERDMINER",
      walletAddress: "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh",
      rigPowerWatts: 10,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List subcollection matches Kotlin repository observeWallets()
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallets").get()
  );

  // Partial update preserving createdAt
  await assertSucceeds(
    walletRef.update({
      label: "Pixel Lab BTC Updated",
      rigPowerWatts: 18,
      customStratumHost: "public-pool.io",
      customStratumPort: 3333,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    walletRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/ghost field injection
  await assertFails(
    walletRef.update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId `id` included in create payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("wallet_bad_id")
      .set({
        id: "wallet_bad_id",
        userId: ALICE_UID,
        label: "Bad Payload",
        coin: "BTC",
        poolProvider: "KRYPTEX",
        walletAddress: "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh",
        rigPowerWatts: 100,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject future timestamp spoofing
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("wallet_future")
      .set({
        userId: ALICE_UID,
        label: "Future Wallet",
        coin: "XMR",
        poolProvider: "SUPPORTXMR",
        walletAddress: "44AFFq5kSiGBoZ4NMDwYtN18obc8AemS33DBLWs3H7otXft3XjrpDtQGv7SqSsaBYBb98uNbr2VBBEt7f2wfn3RVGQBEP3A",
        rigPowerWatts: 150,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Reject invalid coin or out-of-bounds watts
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("wallet_invalid")
      .set({
        userId: ALICE_UID,
        label: "Invalid Coin",
        coin: "DOGE",
        poolProvider: "KRYPTEX",
        walletAddress: "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh",
        rigPowerWatts: 100,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Delete succeeds for owner
  await assertSucceeds(walletRef.delete());
});

test("Cross-user isolation blocks Bob from reading or writing Alice's wallets & preferences", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("alice_xmr")
      .set({
        userId: ALICE_UID,
        label: "Alice Ryzen Rig",
        coin: "XMR",
        poolProvider: "KRYPTEX",
        walletAddress: "44AFFq5kSiGBoZ4NMDwYtN18obc8AemS33DBLWs3H7otXft3XjrpDtQGv7SqSsaBYBb98uNbr2VBBEt7f2wfn3RVGQBEP3A",
        rigPowerWatts: 170,
        createdAt: created,
        updatedAt: created,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("wallets").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("alice_xmr")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("alice_xmr")
      .update({ label: "Hijacked", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("wallets")
      .doc("alice_xmr")
      .delete()
  );
});

test("Owner can create and update MinerPreferences with strict thermal/rate bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const prefRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("preferences")
    .doc("settings");

  await assertSucceeds(
    prefRef.set({
      userId: ALICE_UID,
      electricityCostPerKwh: 0.12,
      maxTempCelsius: 42,
      minBatteryPercent: 20,
      threadCount: 2,
      defaultCoin: "BTC",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    prefRef.update({
      electricityCostPerKwh: 0.18,
      maxTempCelsius: 45,
      minBatteryPercent: 25,
      threadCount: 4,
      defaultCoin: "XMR",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject unsafe thermal ceiling > 55C
  await assertFails(
    prefRef.update({
      maxTempCelsius: 90,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
