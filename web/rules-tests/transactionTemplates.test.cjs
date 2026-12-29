const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, getDoc, getDocs, updateDoc, deleteDoc, collection, query, where } = require("firebase/firestore");

let env;
before(async () => {
    env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

const database = (uid) => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();

function template(overrides = {}) {
    return {
        userId: "alice", title: "Mercado", transactionType: "EXPENSE", category: ["c1"],
        cardId: "card1", paymentMethod: "CREDIT", ...overrides,
    };
}

test("owner creates, lists and deletes their common expenses", async () => {
    const db = database("alice");
    await assertSucceeds(setDoc(doc(db, "transaction_templates/t1"), template()));
    await assertSucceeds(setDoc(doc(db, "transaction_templates/t2"), template({
        title: "Freela", transactionType: "INCOME", category: [], cardId: "", paymentMethod: "",
    })));
    await assertSucceeds(getDocs(query(collection(db, "transaction_templates"), where("userId", "==", "alice"))));
    await assertSucceeds(deleteDoc(doc(db, "transaction_templates/t1")));
});

test("another account or a signed-out visitor cannot read, list, create for or delete someone else's", async () => {
    await setDoc(doc(database("alice"), "transaction_templates/t1"), template());
    for (const uid of ["bob", null]) {
        const db = database(uid);
        await assertFails(getDoc(doc(db, "transaction_templates/t1")));
        await assertFails(getDocs(query(collection(db, "transaction_templates"), where("userId", "==", "alice"))));
        await assertFails(setDoc(doc(db, "transaction_templates/t9"), template()));
        await assertFails(deleteDoc(doc(db, "transaction_templates/t1")));
    }
});

test("fields are type- and size-validated", async () => {
    const db = database("alice");
    for (const invalid of [
        { title: "" }, { title: "x".repeat(121) }, { title: 5 }, { transactionType: "OTHER" },
        { category: "c1" }, { category: Array(21).fill("c") }, { cardId: 1 }, { cardId: "x".repeat(201) },
        { paymentMethod: null }, { paymentMethod: "x".repeat(31) },
    ]) await assertFails(setDoc(doc(db, "transaction_templates/t1"), template(invalid)));
});

test("a common expense is replaced, never edited in place", async () => {
    const db = database("alice");
    await setDoc(doc(db, "transaction_templates/t1"), template());
    await assertFails(updateDoc(doc(db, "transaction_templates/t1"), { title: "Outro" }));
    await assertFails(updateDoc(doc(db, "transaction_templates/t1"), { userId: "bob" }));
});
