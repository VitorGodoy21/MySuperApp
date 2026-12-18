const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, updateDoc, getDoc, deleteDoc, serverTimestamp, Bytes, runTransaction } = require("firebase/firestore");

let env;
before(async () => {
    env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

const database = (uid) => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();
const backup = (revision, overrides = {}) => ({
    schema: 1, revision, ciphertext: Bytes.fromUint8Array(new Uint8Array([1, 2, 3])), updatedAt: serverTimestamp(), ...overrides,
});
const path = "users/alice/vault_sync/passwords";

test("only the owner can read, write and delete the vault backup", async () => {
    const target = doc(database("alice"), path);
    await assertSucceeds(getDoc(target));
    await assertSucceeds(setDoc(target, backup(1)));
    await assertSucceeds(getDoc(target));
    for (const uid of ["bob", null]) {
        const other = doc(database(uid), path);
        await assertFails(getDoc(other));
        await assertFails(setDoc(other, backup(2)));
        await assertFails(deleteDoc(other));
    }
    await assertSucceeds(deleteDoc(target));
});

test("vault backup revisions start at one and only move forward by one", async () => {
    const db = database("alice");
    const target = doc(db, path);
    await assertFails(setDoc(target, backup(2)));
    await assertSucceeds(setDoc(target, backup(1)));
    await assertFails(setDoc(target, backup(1)));
    await assertFails(setDoc(target, backup(3)));
    await assertSucceeds(setDoc(target, backup(2)));
    await assertSucceeds(runTransaction(db, async (transaction) => {
        const current = await transaction.get(target);
        transaction.set(target, backup(current.data().revision + 1));
    }));
});

test("vault backup accepts only the encrypted document shape", async () => {
    const db = database("alice");
    const target = doc(db, path);
    for (const invalid of [
        backup(1, { ciphertext: "texto em claro" }),
        backup(1, { ciphertext: Bytes.fromUint8Array(new Uint8Array(0)) }),
        backup(1, { ciphertext: Bytes.fromUint8Array(new Uint8Array(950001)) }),
        backup(1, { schema: 2 }),
        backup(1, { revision: "1" }),
        backup(1, { updatedAt: new Date(0) }),
        backup(1, { title: "Banco" }),
    ]) await assertFails(setDoc(target, invalid));
    await assertFails(setDoc(doc(db, "users/alice/vault_sync/outro"), backup(1)));
    await assertFails(getDoc(doc(db, "users/alice/vault_sync/outro")));
    await assertSucceeds(setDoc(target, backup(1)));
    await assertFails(updateDoc(target, { title: "Banco" }));
});
