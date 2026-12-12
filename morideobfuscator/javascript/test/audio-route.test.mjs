import assert from "node:assert/strict";
import { resolveAudioRoute } from "../src/audio-route.js";

const noDirectAudio = Object.assign(new Error("Only SABR delivery"), { noDirectAudio: true, kind: "NO_FORMAT" });
const calls = [];
const alternate = await resolveAudioRoute(false, async (client) => {
  calls.push(client);
  if (client === "MWEB") throw noDirectAudio;
  return "verified candidate";
});
assert.equal(alternate, "verified candidate");
assert.deepEqual(calls, ["MWEB", "VISIONOS"]);

for (const [authenticated, primary, error] of [
  [true, "WEB_CREATOR", noDirectAudio],
  [false, "MWEB", Object.assign(new Error(), { kind: "HTTP", httpStatus: 403 })],
  [false, "MWEB", Object.assign(new Error(), { kind: "LOGIN_REQUIRED" })],
  [false, "MWEB", Object.assign(new Error(), { kind: "UNAVAILABLE" })],
  [false, "MWEB", Object.assign(new Error(), { kind: "NO_FORMAT" })],
]) {
  calls.length = 0;
  await assert.rejects(resolveAudioRoute(authenticated, async (client) => {
    calls.push(client);
    throw error;
  }), (actual) => actual === error);
  assert.deepEqual(calls, [primary]);
}

const unavailable = Object.assign(new Error(), { kind: "UNAVAILABLE" });
await assert.rejects(resolveAudioRoute(false, async (client) => {
  throw client === "MWEB" ? noDirectAudio : unavailable;
}), (actual) => actual === unavailable);
process.stdout.write("Same-recording delivery-route selection: passed\n");
