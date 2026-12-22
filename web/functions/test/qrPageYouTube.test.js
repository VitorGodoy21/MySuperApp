const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const page = fs.readFileSync(path.join(__dirname, "..", "..", "public", "qr", "index.html"), "utf8");
const firebaseJson = JSON.parse(fs.readFileSync(path.join(__dirname, "..", "..", "firebase.json"), "utf8"));

// Carrega da própria página as funções entre os marcadores, sem cópia no teste.
function loadYouTubeHelpers() {
    const match = page.match(/\/\/ <youtube-link>([\s\S]*?)\/\/ <\/youtube-link>/);
    assert.ok(match, "marcadores <youtube-link> não encontrados em qr/index.html");
    const sandbox = { URL };
    vm.runInNewContext(`${match[1]}\nthis.parseYouTubeLink = parseYouTubeLink; this.youTubeEmbedUrl = youTubeEmbedUrl;`, sandbox);
    return sandbox;
}

const { parseYouTubeLink, youTubeEmbedUrl } = loadYouTubeHelpers();

test("page and app agree on every link of the shared fixture", () => {
    const cases = fs.readFileSync(path.join(__dirname, "fixtures", "youtubeLinks.txt"), "utf8")
        .split(/\r?\n/).filter((line) => line.trim() && !line.startsWith("#"));
    assert.ok(cases.length > 30);

    for (const line of cases) {
        const cut = line.lastIndexOf(" => ");
        const link = line.slice(0, cut);
        const [id, kind] = line.slice(cut + 4).split(" ");
        const video = parseYouTubeLink(link);
        if (id === "-") assert.equal(video, null, link);
        else assert.deepEqual({ ...video }, { id, isShort: kind === "short" }, link);
    }
});

test("non-string, blank and oversized values are rejected", () => {
    for (const value of [undefined, null, 5, {}, "", "   ", "https://youtu.be/dQw4w9WgXcQ?x=" + "a".repeat(500)]) {
        assert.equal(parseYouTubeLink(value), null);
    }
    assert.equal(parseYouTubeLink("  https://youtu.be/dQw4w9WgXcQ \n").id, "dQw4w9WgXcQ");
});

test("embed url uses the nocookie player, muted autoplay and only the extracted id", () => {
    const video = parseYouTubeLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ&autoplay=0&list=PL123");
    const embed = new URL(youTubeEmbedUrl(video));

    assert.equal(embed.origin, "https://www.youtube-nocookie.com");
    assert.equal(embed.pathname, "/embed/dQw4w9WgXcQ");
    assert.equal(embed.searchParams.get("autoplay"), "1");
    assert.equal(embed.searchParams.get("mute"), "1");
    assert.equal(embed.searchParams.get("playsinline"), "1");
    assert.equal(embed.searchParams.get("list"), null);
});

test("hosting CSP allows the player frame and nothing else in frame-src", () => {
    const csp = firebaseJson.hosting.headers.flatMap((entry) => entry.headers)
        .find((header) => header.key === "Content-Security-Policy").value;
    const frameSrc = csp.split(";").map((part) => part.trim()).find((part) => part.startsWith("frame-src "));

    assert.equal(frameSrc, "frame-src https://www.youtube-nocookie.com");
});

test("inline scripts of the QR page still parse", () => {
    const scripts = [...page.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
    assert.ok(scripts.length > 0);
    for (const source of scripts) new vm.Script(source);
});
