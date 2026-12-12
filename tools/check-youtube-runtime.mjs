// Tests the actual bundled runtime against a synthetic HTTP bridge; never contacts YouTube.
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {createHash,randomBytes,randomUUID} from 'node:crypto';
import vm from 'node:vm';
import assert from 'node:assert/strict';
let requests = 0;
let anonymousFixture;
const playerRequests = [];
const bridge = async request => {
  requests++;
  const input = JSON.parse(request);
  const path = new URL(input.url).pathname;
  if (anonymousFixture && path === '/iframe_api') {
    return JSON.stringify({ok:true,status:200,statusText:'OK',url:input.url,
      headers:{'content-type':'text/javascript'},bodyBase64:Buffer.from(String.raw`player\/fixture1\/`).toString('base64')});
  }
  if (anonymousFixture && path.endsWith('/player')) {
    const payload = JSON.parse(Buffer.from(input.bodyBase64, 'base64').toString('utf8'));
    const client = payload.context.client.clientName;
    playerRequests.push({client, id: payload.videoId});
    const alternate = client === 'VISIONOS';
    const sound = {itag: 140, url: 'https://r1.googlevideo.com/fixture-audio', mimeType: 'audio/mp4',
      audioQuality: 'AUDIO_QUALITY_MEDIUM', contentLength: '10000', bitrate: 128000};
    const picture = {itag: 136, url: 'https://r1.googlevideo.com/fixture-picture', mimeType: 'video/mp4; codecs="avc1.4d401f"',
      width: 1280, height: 720, qualityLabel: '720p', contentLength: '20000', bitrate: 800000};
    const muxed = { ...picture, ...sound, itag: 18, url: 'https://r1.googlevideo.com/fixture-muxed',
      mimeType: 'video/mp4; codecs="avc1.42001e, mp4a.40.2"', width: 640, height: 360, qualityLabel: '360p' };
    const metadata = {
      playabilityStatus: {status: !alternate && anonymousFixture.primaryUnavailable ? 'UNPLAYABLE' : 'OK'},
      videoDetails: {
        videoId: alternate && anonymousFixture.wrongRecording ? 'otherId1234' : payload.videoId,
        title: 'Fixture recording', lengthSeconds: '120', thumbnail: {thumbnails: []},
      },
      streamingData: anonymousFixture.video ? {
        expiresInSeconds: '3600',
        adaptiveFormats: anonymousFixture.noSoundtrack ? [picture] : [sound, picture],
        formats: anonymousFixture.muxed ? [muxed] : [],
      } : alternate ? {
        expiresInSeconds: '3600',
        adaptiveFormats: [{itag: 140, url: 'https://r1.googlevideo.com/fixture', mimeType: 'audio/mp4',
          audioQuality: 'AUDIO_QUALITY_MEDIUM', contentLength: '10000', bitrate: 128000}],
      } : {serverAbrStreamingUrl: 'https://r1.googlevideo.com/fixture-sabr'},
    };
    return JSON.stringify({ok:true,status:200,statusText:'OK',url:input.url,
      headers:{'content-type':'application/json'},bodyBase64:Buffer.from(JSON.stringify(metadata)).toString('base64')});
  }
  return JSON.stringify({ok:true,status:403,statusText:'Forbidden',url:input.url,headers:{},bodyBase64:''});
};
const context = vm.createContext({
  __archiveTuneHttp:bridge,
  __archiveTunePlayerSource:async()=>{
    if (anonymousFixture) return 'var config = {signatureTimestamp: 81234};';
    return JSON.stringify({ok:false,error:{kind:'HTTP',message:'Fixture HTTP failure',httpStatus:403}});
  },
  __archiveTuneSha1:async text=>createHash('sha1').update(text).digest('hex'),
  __archiveTuneUuid:randomUUID,
  __archiveTuneRandom:count=>randomBytes(count).toString('base64'),
  __archiveTuneCacheRead:async()=>null,
  __archiveTuneCacheWrite:async()=>{},
  __archiveTuneCacheRemove:async()=>{},
  __archiveTuneVideoPoToken:async()=>null,
});
for (const name of ['runtime-polyfills.js','youtubei.bundle.js']) {
  const source = readFileSync(fileURLToPath(new URL('../morideobfuscator/src/main/assets/youtubei/'+name,import.meta.url)),'utf8');
  vm.runInContext(source,context,{filename:name,timeout:10000});
}
const api = context.ArchiveTuneYoutubei;
assert.equal(api.version,'18.0.0');
const invalid = JSON.parse(await api.prepare(JSON.stringify({mediaId:'https://invalid.example'})));
assert.equal(invalid.ok,false);assert.equal(invalid.error.kind,'INVALID_RESPONSE');assert.equal(requests,0);
const request = JSON.stringify({mediaId:'dQw4w9WgXcQ',quality:'HIGH',networkMetered:false,authFingerprint:'fixture',cookie:'SAPISID=synthetic-cookie',visitorData:'fixture-visitor',dataSyncId:'fixture-sync',sessionPoToken:'synthetic-session-token',videoPoToken:'synthetic-video-token'});
const preparation = JSON.parse(await api.prepare(request));
assert.equal(preparation.ok,true,JSON.stringify(preparation));
assert.equal(requests,0,'Local session preparation should not contact any service');
const failed = JSON.parse(await api.resolvePrepared(request));
assert.equal(failed.ok,false);assert.equal(failed.error.kind,'HTTP');assert.equal(failed.error.httpStatus,403);
assert.equal(requests,1,'HTTP rejection should stop the request instead of trying other recordings');
api.reset();
const reset = JSON.parse(await api.resolvePrepared(request));
assert.equal(reset.error.kind,'INTERNAL');

const anonymous = JSON.stringify({mediaId:'dQw4w9WgXcQ', quality:'HIGH', authFingerprint:'anonymous-fixture',
  visitorData:'fixture-visitor', sessionPoToken:'synthetic-session-token', videoPoToken:'synthetic-video-token'});
for (const fixture of [{}, {wrongRecording:true}, {primaryUnavailable:true}]) {
  api.reset();
  playerRequests.length = 0;
  anonymousFixture = fixture;
  assert.equal(JSON.parse(await api.prepare(anonymous)).ok, true);
  const result = JSON.parse(await api.resolvePrepared(anonymous));
  if (fixture.primaryUnavailable) {
    assert.equal(result.error.kind, 'UNAVAILABLE', JSON.stringify(result));
  } else if (fixture.wrongRecording) {
    assert.equal(result.error.kind, 'INVALID_RESPONSE', JSON.stringify(result));
  } else {
    assert.equal(result.ok, true, JSON.stringify(result));
    assert.equal(result.value.alternateAudioRoute, true);
    assert.equal(result.value.formatId, 140);
  }
  const expectedClients = fixture.primaryUnavailable ? ['MWEB'] : ['MWEB', 'VISIONOS'];
  assert.deepEqual(playerRequests, expectedClients.map(client => ({client, id:'dQw4w9WgXcQ'})));
}
for (const muxed of [false, true]) {
  api.reset();
  playerRequests.length = 0;
  anonymousFixture = {video: true, muxed};
  assert.equal(JSON.parse(await api.prepare(anonymous)).ok, true);
  const video = JSON.stringify({...JSON.parse(anonymous), videoMaxHeight: 720});
  const result = JSON.parse(await api.resolvePrepared(video));
  assert.equal(result.ok, true, JSON.stringify(result));
  assert.equal(result.value.mimeType, 'video/mp4');
  assert.equal(result.value.formatId, muxed ? 18 : 136);
  assert.equal(result.value.hasAudio, muxed);
  assert.equal(result.value.soundtrack?.formatId, muxed ? undefined : 140);
  assert.equal(result.value.soundtrack?.mimeType, muxed ? undefined : 'audio/mp4');
  assert.deepEqual(playerRequests, [{client:'MWEB', id:'dQw4w9WgXcQ'}]);
  const saver = JSON.stringify({...JSON.parse(video), videoMaxHeight: 360});
  const limited = JSON.parse(await api.resolvePrepared(saver));
  assert.equal(limited.ok, muxed);
  const audio = JSON.parse(await api.resolvePrepared(anonymous));
  assert.equal(audio.value.mimeType, 'audio/mp4');
  assert.equal(audio.value.hasAudio, true);
}
api.reset();
anonymousFixture = {video: true, noSoundtrack: true};
const pictureOnly = JSON.stringify({...JSON.parse(anonymous), videoMaxHeight: 720});
assert.equal(JSON.parse(await api.prepare(pictureOnly)).ok, true);
const missingSoundtrack = JSON.parse(await api.resolvePrepared(pictureOnly));
assert.equal(missingSoundtrack.ok, true, JSON.stringify(missingSoundtrack));
assert.equal(missingSoundtrack.value.hasAudio, false);
assert.equal(missingSoundtrack.value.soundtrack, undefined);
process.stdout.write('Bundled runtime: session and HTTP checks, same-recording fallback, single-request picture and soundtrack, and missing recordings passed (synthetic bridge).\n');
