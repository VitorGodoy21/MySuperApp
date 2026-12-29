const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, updateDoc, getDoc } = require("firebase/firestore");

let env;
before(async () => { env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" }); });
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

test("owner can save individual sets in workout items, other users cannot read or change them", async () => {
    const alice = env.authenticatedContext("alice").firestore();
    const bob = env.authenticatedContext("bob").firestore();
    const target = doc(alice, "workouts/w1");
    const item = { exerciseId: "e1", order: 0, sets: 3, reps: "10-12", loadKg: 20,
        individualSets: [{ reps: 10, loadKg: 10 }, { reps: 8, loadKg: 15 }, { reps: 6, loadKg: 0 }] };
    await assertSucceeds(setDoc(target, {
        userId: "alice", name: "Treino", items: [item], exerciseIds: ["e1"], notes: "",
    }));
    await assertSucceeds(updateDoc(target, { items: [{ ...item, individualSets: [] }] }));
    await assertFails(getDoc(doc(bob, "workouts/w1")));
    await assertFails(updateDoc(doc(bob, "workouts/w1"), { items: [] }));
});
