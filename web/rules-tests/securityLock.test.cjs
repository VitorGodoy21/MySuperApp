const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, updateDoc, getDoc, deleteDoc } = require("firebase/firestore");

let env;
before(async () => {
    env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => {
    await env.clearFirestore();
    await env.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();
        await setDoc(doc(db, "users/alice/security/lock"), { hasPassword: true, locked: true });
        await setDoc(doc(db, "security_locks/alice"), { hash: "h", salt: "s", failedAttempts: 0 });
    });
});

const database = (uid) => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();
const statusPath = "users/alice/security/lock";

test("only the owner reads the lock state", async () => {
    await assertSucceeds(getDoc(doc(database("alice"), statusPath)));
    await assertFails(getDoc(doc(database("bob"), statusPath)));
    await assertFails(getDoc(doc(database(null), statusPath)));
});

test("nobody can unlock, change or delete the lock state from a client", async () => {
    for (const uid of ["alice", "bob", null]) {
        const target = doc(database(uid), statusPath);
        await assertFails(updateDoc(target, { locked: false }));
        await assertFails(setDoc(target, { hasPassword: false, locked: false }));
        await assertFails(setDoc(target, { locked: false }, { merge: true }));
        await assertFails(deleteDoc(target));
    }
    await assertFails(setDoc(doc(database("bob"), "users/bob/security/lock"), { locked: false }));
    await assertFails(setDoc(doc(database("alice"), "users/alice/security/other"), { locked: false }));
});

test("the password hash and attempt counter are unreachable from clients", async () => {
    for (const uid of ["alice", "bob", null]) {
        const target = doc(database(uid), "security_locks/alice");
        await assertFails(getDoc(target));
        await assertFails(updateDoc(target, { failedAttempts: 0 }));
        await assertFails(setDoc(target, { hash: "x" }));
        await assertFails(deleteDoc(target));
    }
});

test("writing the user document cannot reach the lock state", async () => {
    const db = database("alice");
    await assertSucceeds(setDoc(doc(db, "users/alice"), { name: "Alice", security: { lock: { locked: false } } }));
    const state = await getDoc(doc(db, statusPath));
    if (state.data().locked !== true) throw new Error("O estado do bloqueio foi alterado pelo cliente");
});
