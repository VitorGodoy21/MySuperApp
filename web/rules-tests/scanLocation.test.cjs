const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, getDoc, getDocs, deleteDoc, collection, serverTimestamp } = require("firebase/firestore");

let env;
before(async () => {
    env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => {
    await env.clearFirestore();
    await env.withSecurityRulesDisabled(async (context) => {
        await setDoc(doc(context.firestore(), "qrcodes/qr1"), { userId: "alice", type: "TEXT", text: "oi" });
    });
});

const database = (uid) => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();
const rule = (overrides = {}) => ({
    scope: "APPROX", latitude: -23.56168, longitude: -46.65598, address: "Av. Paulista, 1000", city: "São Paulo",
    region: "São Paulo", country: "Brasil", approxLatitude: -23.5475, approxLongitude: -46.6361, approxCity: "São Paulo",
    updatedAt: serverTimestamp(), ...overrides,
});
const path = (key) => `qrcodes/qr1/location_overrides/${key}`;

test("only the QR owner reads, writes and deletes manual scan locations", async () => {
    const mine = doc(database("alice"), path("p_-2355_-4664"));
    await assertSucceeds(setDoc(mine, rule()));
    await assertSucceeds(getDoc(mine));
    await assertSucceeds(getDocs(collection(database("alice"), "qrcodes/qr1/location_overrides")));
    for (const uid of ["bob", null]) {
        const other = doc(database(uid), path("p_-2355_-4664"));
        await assertFails(getDoc(other));
        await assertFails(setDoc(other, rule()));
        await assertFails(deleteDoc(other));
        await assertFails(getDocs(collection(database(uid), "qrcodes/qr1/location_overrides")));
    }
    await assertSucceeds(setDoc(mine, rule({ address: "Outro endereço" })));
    await assertSucceeds(deleteDoc(mine));
});

test("fixed place, unknown-position and point rules use their own keys", async () => {
    const db = database("alice");
    await assertSucceeds(setDoc(doc(db, path("all")), rule({ scope: "ALL" })));
    await assertSucceeds(setDoc(doc(db, path("none")), rule({ approxLatitude: null, approxLongitude: null, approxCity: "" })));
    await assertSucceeds(setDoc(doc(db, path("p_0_0")), rule()));
    await assertSucceeds(setDoc(doc(db, path("log_scan_1766000000000_ab12cd34")), rule({ scope: "LOG" })));
    await assertFails(setDoc(doc(db, path("log_scan_1")), rule({ scope: "APPROX" })));
    await assertFails(setDoc(doc(db, path("p_0_0")), rule({ scope: "LOG" })));
    await assertFails(setDoc(doc(db, path("all")), rule({ scope: "LOG" })));
    await assertFails(setDoc(doc(db, path("log_" + "x".repeat(81))), rule({ scope: "LOG" })));
    await assertFails(setDoc(doc(db, path("all")), rule({ scope: "APPROX" })));
    await assertFails(setDoc(doc(db, path("p_-2355_-4664")), rule({ scope: "ALL" })));
    await assertFails(setDoc(doc(db, path("qualquer")), rule()));
    await assertFails(setDoc(doc(db, path("p_1234567_1")), rule()));
});

test("manual scan locations must be a real position with bounded text", async () => {
    const db = database("alice");
    const target = doc(db, path("p_-2355_-4664"));
    await assertFails(setDoc(target, rule({ latitude: 91 })));
    await assertFails(setDoc(target, rule({ longitude: -181 })));
    await assertFails(setDoc(target, rule({ latitude: "-23.5" })));
    await assertFails(setDoc(target, rule({ address: "x".repeat(201) })));
    await assertFails(setDoc(target, rule({ city: "x".repeat(101) })));
    await assertFails(setDoc(target, rule({ approxLatitude: "x" })));
    await assertFails(setDoc(target, rule({ scope: "OUTRO" })));
    await assertFails(setDoc(target, rule({ extra: true })));
    await assertFails(setDoc(target, rule({ updatedAt: new Date(0) })));
    const { address, ...missing } = rule();
    await assertFails(setDoc(target, missing));
    await assertSucceeds(setDoc(target, rule({ address: "", city: "", region: "", country: "" })));
});
