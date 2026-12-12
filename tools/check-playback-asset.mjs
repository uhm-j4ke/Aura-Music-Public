// Packaging/bootstrap regression check. Uses synthetic VM callbacks, never a real token.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';
import vm from 'node:vm';
const sourcePath = fileURLToPath(new URL('../app/src/main/assets/po_token.html', import.meta.url));
const source = readFileSync(sourcePath);
const apk = process.argv[2];
if (apk) {
  const packaged = execFileSync('python', ['-c',
    'import sys,zipfile;sys.stdout.buffer.write(zipfile.ZipFile(sys.argv[1]).read("assets/po_token.html"))', apk]);
  assert.deepEqual(packaged, source, 'APK must contain the exact verification engine asset');
  for (const name of ['youtubei/runtime-polyfills.js', 'youtubei/youtubei.bundle.js']) {
    const runtime = readFileSync(fileURLToPath(new URL('../morideobfuscator/src/main/assets/' + name, import.meta.url)));
    const bytes = execFileSync('python', ['-c', 'import sys,zipfile;sys.stdout.buffer.write(zipfile.ZipFile(sys.argv[1]).read("assets/"+sys.argv[2]))', apk, name], {maxBuffer: 4 * 1024 * 1024});
    assert.deepEqual(bytes, runtime, 'APK must contain the exact bundled playback runtime');
  }
  const nativeFiles = JSON.parse(execFileSync('python', ['-c', 'import sys,json,zipfile;print(json.dumps(zipfile.ZipFile(sys.argv[1]).namelist()))', apk]));
  assert.ok(nativeFiles.some(name => name.startsWith('lib/arm64-v8a/') && name.includes('quickjs') && name.endsWith('.so')), 'ARM64 QuickJS library must be packaged');

}
const html = source.toString('utf8');
assert.ok(html.includes('</script>'), 'Bootstrap injection point is required');
let bootstrapped = 0;
const context = vm.createContext({
  setInterval, clearInterval,
  console: { log() {}, warn() {} },
  BotGuardBridge: { onPageLoaded() { bootstrapped++; } },
});
vm.runInContext('window = globalThis;', context);
const patched = html.replace('</script>', '\nBotGuardBridge.onPageLoaded()</script>');
vm.runInContext(patched.match(/<script>([\s\S]*?)<\/script>/)[1], context, { timeout: 1000 });
assert.equal(bootstrapped, 1, 'The native bridge must be signalled exactly once');
await vm.runInContext(`(async function () {
  var rejected = false;
  try { await obtainPoToken(new Uint8Array([1])); } catch (e) { rejected = /NotInit/.test(e.message); }
  if (!rejected) throw new Error('Minting before initialization must fail');
  var interpreter = 'window.fixtureVm = { a: function(program, ready) {' +
    'if (program !== "fixture-program") throw new Error("wrong program");' +
    'ready(function(done, args) {' +
    'args[2].push(function(integrity) {' +
    'if (integrity[0] !== 42) throw new Error("wrong integrity bytes");' +
    'return Promise.resolve(function(identifier) { return Promise.resolve(new Uint8Array([identifier[0], 99])); });' +
    '}); done("fixture-response");' +
    '}); } };';
  var result = await runBotGuard({ globalName: 'fixtureVm', program: 'fixture-program',
    interpreterJavascript: { privateDoNotAccessOrElseSafeScriptWrappedValue: interpreter } });
  if (result.botguardResponse !== 'fixture-response') throw new Error('Snapshot result lost');
  await createPoTokenMinter(result.webPoSignalOutput, new Uint8Array([42]));
  for (var id of [7, 8]) {
    var bytes = await obtainPoToken(new Uint8Array([id]));
    if (bytes[0] !== id || bytes[1] !== 99) throw new Error('Identifier binding lost');
  }
  await createPoTokenMinter([function() { return function() { return new Uint8Array([11]); }; }], new Uint8Array());
  if ((await obtainPoToken(new Uint8Array()))[0] !== 11) throw new Error('Sync callback failed');
  await createPoTokenMinter([function() { return function() { return 'invalid'; }; }], new Uint8Array());
  rejected = false;
  try { await obtainPoToken(new Uint8Array()); } catch (e) { rejected = /Invalid/.test(e.message); }
  if (!rejected) throw new Error('Invalid mint results must fail');
})()`, context, { timeout: 1000 });
console.log('Playback asset checks passed: bootstrap bridge, initialization, snapshot/minter callbacks, identifier binding, invalid result rejection' + (apk ? ', exact APK assets and ARM64 runtime.' : '.'));
