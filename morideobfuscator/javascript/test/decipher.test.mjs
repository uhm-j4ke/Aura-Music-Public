// Synthetic current-style player: exercises AST extraction plus real Player.decipher.
// No network requests or real signatures/tokens are used.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import { JsAnalyzer, JsExtractor, JsMatchers, Platform, Player } from 'youtubei.js/web.bundle';
const source = readFileSync(new URL('../../../app/src/test/resources/modern-player-shape.js', import.meta.url), 'utf8');
const analyzer = new JsAnalyzer(source, { extractions: [{friendlyName: 'nsigFunction', match: JsMatchers.nsigMatcher}] });
const data = new JsExtractor(analyzer).buildScript({disallowSideEffectInitializers: true});
assert.ok(data.exported.includes('nsigFunction'));
Platform.load({ eval(data, environment) {
  return new Function(...Object.keys(environment || {}), data.output)(...Object.values(environment || {}));
}});
const player = new Player('fixture', 99999, data);
const cipher = new URLSearchParams({url:'https://r1.googlevideo.com/videoplayback?n=sample-n',s:'sample-signature',sp:'sig'}).toString();
const resolved = new URL(await player.decipher(undefined, cipher));
assert.equal(resolved.searchParams.get('sig'), 'erutangis-elpmas');
assert.equal(resolved.searchParams.get('n'), 'n-elpmas');
assert.equal(resolved.hostname, 'r1.googlevideo.com');
process.stdout.write('AST player extraction + signature and n transformation: passed\n');
