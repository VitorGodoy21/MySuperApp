const { before, after, beforeEach, test } = require("node:test");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, getDoc, updateDoc } = require("firebase/firestore");

let env;
before(async () => {
    env = await initializeTestEnvironment({ projectId: "demo-mysuperapp-recipes" });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

const database = (uid) => uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();

function videoQr(overrides = {}) {
    return {
        userId: "alice", identifier: "Clipe", type: "VIDEO", staticUrl: "https://baila.space/qr/?id=q1",
        redirectUrl: "", text: "Olha esse vídeo", imageUrl: "", imagePath: "",
        videoUrl: "https://youtu.be/dQw4w9WgXcQ", ...overrides,
    };
}

test("owner creates and edits a VIDEO qrcode; anyone can read it", async () => {
    const target = doc(database("alice"), "qrcodes/q1");
    await assertSucceeds(setDoc(target, videoQr()));
    await assertSucceeds(updateDoc(target, { videoUrl: "https://www.youtube.com/shorts/dQw4w9WgXcQ", text: "" }));
    await assertSucceeds(getDoc(doc(database(null), "qrcodes/q1")));
});

test("videoUrl must be a string of at most 500 characters on create and update", async () => {
    const db = database("alice");
    for (const videoUrl of [5, null, {}, "x".repeat(501)]) {
        await assertFails(setDoc(doc(db, "qrcodes/q1"), videoQr({ videoUrl })));
    }
    await assertSucceeds(setDoc(doc(db, "qrcodes/q1"), videoQr({ videoUrl: "x".repeat(500) })));
    await assertFails(updateDoc(doc(db, "qrcodes/q1"), { videoUrl: "x".repeat(501) }));
    await assertFails(updateDoc(doc(db, "qrcodes/q1"), { videoUrl: 7 }));
});

test("qrcodes written by older app versions, without videoUrl, keep working", async () => {
    const db = database("alice");
    const { videoUrl, ...legacy } = videoQr({ type: "TEXT" });
    await assertSucceeds(setDoc(doc(db, "qrcodes/q1"), legacy));
    await assertSucceeds(updateDoc(doc(db, "qrcodes/q1"), { text: "novo" }));
});

test("another account cannot change the video of someone else's qrcode", async () => {
    await setDoc(doc(database("alice"), "qrcodes/q1"), videoQr());
    await assertFails(updateDoc(doc(database("bob"), "qrcodes/q1"), { videoUrl: "https://youtu.be/aaaaaaaaaaa" }));
});
