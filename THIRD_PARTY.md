# Third-party source and references

Aura is distributed under GPL-3.0. The vendored source retains its original notices and licences. Aura's UI and integration code were independently written. [Licence](LICENSE)

## Current components

Aura 0.17.0 uses the following components.

| Role | Bundled source or runtime |
| --- | --- |
| Catalogue, search and collections | ArchiveTune Core at `bfd998cf3d6f1ab9f0c69b75eb68f983e63f8bcd`. Aura builds it as a standalone Gradle submodule and preserves local pagination and error propagation. [ArchiveTune Core](https://github.com/rukamori/core/tree/bfd998cf3d6f1ab9f0c69b75eb68f983e63f8bcd) |
| YouTube audio and video resolution | Mori was initially imported at `f5fd8ee448b139cfa7bfe64f045ba2ac17369a08`. In 0.16.1, Aura updated the native core to `6aa25ae22ed40db52fa235000db358fb85234d51` while retaining the local JavaScript patches and lockfile. Both YouTube audio engine orders use this bundled core. [Original Mori import](https://github.com/rukamori/morideobfuscator/tree/f5fd8ee448b139cfa7bfe64f045ba2ac17369a08) · [Bundled native revision](https://github.com/rukamori/morideobfuscator/commit/6aa25ae22ed40db52fa235000db358fb85234d51) |
| Verification and session support | Four ArchiveTune Kotlin files and `po_token.html` derive from `0c15cc3b468841b72f6b8ddfaa940844830aa957`. Aura maintains its own account UI and encrypted session integration. [ArchiveTune source](https://github.com/rukamori/ArchiveTune/tree/0c15cc3b468841b72f6b8ddfaa940844830aa957) |
| JavaScript runtime | YouTube.js 18.0.0, whatwg-url 14.2.0 and esbuild 0.28.2 are in the JavaScript lockfile. QuickJS-KT 1.0.15 executes the packaged runtime. NewPipe Extractor v0.27.1 remains a Core dependency. |
| Android build | SDK 36 compile, SDK 35 target and API 26 minimum. The root Gradle build pins R8 9.5.32 for Kotlin 2.4 metadata and resolves OkHttp to 5.1.0 across modules. [Gradle root](build.gradle.kts) · [App build](app/build.gradle.kts) |
| Video rendering | Native Media3 1.7.1 uses the same exact-video availability check introduced in 0.16.3. Aura's player can combine resolved picture and soundtrack, unmute on first frame and transfer time across Music and Video. The IFrame-based rendering applied to the earlier 0.16.2 and 0.16.3 builds. [Playback provenance below](#historical-integration-notes) |

Manrope remains bundled with its SIL Open Font License and original copyright notice. [Manrope licence](licenses/Manrope-OFL.txt)

## Historical integration notes

Core and the cited application sources were inspected in November 2026. SimpMusic was used as a reference, including its Media3 video source handling in later releases. [Original SimpMusic reference](https://github.com/maxrave-dev/SimpMusic/tree/f78a4fd6da9680e5771f4763194d2895d26914fd)

Engineering references:
- https://www.simpmusic.org/docs/dev/downloads-and-cache (separate bounded streaming cache and non-evicting persistent download cache)
- https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow
- https://developer.spotify.com/documentation/web-api/reference/get-playlists-tracks
- https://developer.spotify.com/documentation/web-api/references/changes/february-2026

Primary implementation dependencies: AndroidX Compose, Activity, Lifecycle, Media3, Room, DataStore (Apache-2.0); Coil (Apache-2.0); Kotlin / Coroutines (Apache-2.0); OkHttp (Apache-2.0); ArchiveTune Core and NewPipe Extractor (GPL-3.0). Transitive dependency notices remain in packaged dependencies.

Account integration: four GPL-3.0 Kotlin files in `app/src/main/java/moe/rukamori/archivetune/utils/potoken/` are copied from the pinned ArchiveTune app revision above. The `app/src/main/assets/po_token.html` verification engine is also copied from that revision. Their original notices are retained. Google sign-in UI and encrypted session management in `dev/aura/music/auth/` are independently implemented. Timber is Apache-2.0; Kotlinx Serialization is Apache-2.0.

Playback compatibility update (17 November 2026): NewPipe Extractor is pinned to tag `v0.27.1` (https://github.com/TeamNewPipe/NewPipeExtractor/releases/tag/v0.27.1), including the 0.27.0 YouTube n-signature parsing corrections.

Aura 0.14.2 adapts the anonymous delivery-route selection from [Mori `cd0ce1c9f5a899e31b1d4082777cb36fb2e37fd8`](https://github.com/rukamori/morideobfuscator/commit/cd0ce1c9f5a899e31b1d4082777cb36fb2e37fd8). The remainder of the vendored resolver and its YouTube.js 18.0.0 lockfile keep their existing pins. Aura requires the requested video ID and positive playability on the initial response before switching routes, and the alternate still has to return that video and deliver valid audio. The upstream automatic recording-replacement path remains disabled.

Aura 0.15.1 applies the Android WebView identity correction described in [Metrolist `e008abafbd5f8601ee1e08edce6c6ab611edf2df`](https://github.com/MetrolistGroup/Metrolist/commit/e008abafbd5f8601ee1e08edce6c6ab611edf2df) to Aura's vendored ArchiveTune verification bridge. It also uses Audius's documented public resolve and streaming endpoints for explicitly added tracks. [Audius API](https://docs.audius.co/reference/api/)

Aura 0.15.2 adapts ArchiveTune 16.1.0’s later-byte stream check and purpose-specific URL cache. The verification page request follows Metrolist’s use of the desktop page format with a real Android WebView user agent.

Aura 0.16.1 updates Mori's native core through revision `6aa25ae22ed40db52fa235000db358fb85234d51`, matching the native core tested in Nightly. This integrates upstream account-index support with the existing default account selection. Aura's local JavaScript delivery patches and locked dependency versions are retained. [Mori revision](https://github.com/rukamori/morideobfuscator/commit/6aa25ae22ed40db52fa235000db358fb85234d51)

Aura 0.16.2 and 0.16.3 used YouTube's IFrame Player API for the music-video view. Aura 0.16.3 checked the catalogue's official-video designation and exact oEmbed identity and used the app package as the WebView base origin. The music and video timelines were separate for different video edits. [IFrame API](https://developers.google.com/youtube/iframe_api_reference) · [Embedded player requirements](https://developers.google.com/youtube/terms/required-minimum-functionality)

Aura 0.16.3.1 adapts SimpMusic's native Media3 picture and soundtrack approach. Its Core separates the requested formats and combines them with `MergingMediaSource`. Aura uses its own Media3 player and keeps its existing official-video and oEmbed checks. ArchiveTune 16.1.0's official-audio substitution and moving cover artwork are separate audio and artwork features. No SimpMusic or ArchiveTune UI source was copied for this change. [SimpMusic Android player and pinned Core](https://github.com/maxrave-dev/SimpMusic/tree/95461b157c09675a780c51ca369b068d72073e3e) · [SimpMusic Core source merging](https://github.com/maxrave-dev/core/blob/a7f9e81d3358d09a43b17aab303509139afba057/media/media3/src/main/java/com/maxrave/media3/service/mediasourcefactory/MergingMediaSourceFactory.kt) · [ArchiveTune audio substitution](https://github.com/rukamori/ArchiveTune/blob/210a0f430f50981cde5dda262804e7cb3a2939f1/app/src/main/kotlin/moe/rukamori/archivetune/playback/OfficialAudioResolver.kt)

Aura 0.16.3.2 keeps the same Mori and JavaScript dependency pins. Its local video resolver reads the soundtrack from the already verified video response when available. The Media3 video player stays attached across size and orientation changes using Android's documented Compose configuration handling. [Android configuration changes](https://developer.android.com/guide/topics/resources/runtime-changes)

Version 0.2.3 playback resolver: `morideobfuscator/` is vendored from https://github.com/rukamori/morideobfuscator/tree/f5fd8ee448b139cfa7bfe64f045ba2ac17369a08 (GPL-3.0). Its copyright notices and LICENSE are retained. Local changes adapt Gradle to this standalone SDK 36 project and disable automatic catalogue-recording replacement and add a restricted player-script-ID diagnostic hook; the JavaScript bundle is rebuilt from the included package lock. YouTube.js 18.0.0 and its dependency notices are retained in the asset and locked dependency metadata. QuickJS-KT 1.0.15 provides the Android JavaScript runtime. NewPipe remains a transitive ArchiveTune Core dependency but is not used by Aura's production stream resolver.

Version 0.2.4 integrates the documented LRCLIB API (https://lrclib.net/docs) with visible source attribution and client identification, request throttling and Retry-After support. Lyrics are fetched on the device; no real provider lyrics are bundled as demo content. The launcher artwork is original native vector artwork authored for Aura. Local Mori changes additionally accept an excluded-format list for bounded same-recording recovery, reject invalid n-signature sentinels and allow clearing the player-code cache.

The 23 November 2026 import preserved the upstream versions and historical notes above. Aura compiles against Android SDK 36 and targets SDK 35. Gradle pins OkHttp 5.1.0 across submodules. Preserve the local album pagination fixes for completion and cycle detection when updating upstream code.

Version 0.4.0 adds provider-backed artist profiles using the pinned Core's ArtistPage/ArtistItem monthly field and strict artist-section continuations; the local parser joins monthly-text runs. Catalogue downloads reuse the existing pinned Mori resolver and Media3 scheduling with Aura-authored durable file/recovery code; no upstream streaming core or JavaScript dependency was upgraded for this release. The glass icon, three layouts and morphing shapes are original Aura resources/code. No Apple/Spotify logos or assets are bundled.

Aura 0.4.1 retains the same pinned upstream revisions and runtime. Infinite recommendations call the retained Core next/radio endpoint through Aura's provider adapter; background contrast, grouped presets, Apple-inspired arrangement and playlist picker are original Aura integration/UI work. No service logo/trademark or remote updater is bundled.

Aura 0.5.0 keeps the same upstream/runtime pins. The rounded dark A mark is original vector artwork authored for Aura. The Home mix backdrop uses actual supplied recording artwork; no generated nature photographs are bundled. Catalogue artwork and identities retain normal source attribution.


Aura0.6.0 retains the same Core/Mori/token/runtime pins and licences. Profile/player/dock arrangements, native launcher padding, shape springs and line-fitting code are original Aura implementation. No Apple hardware UI, Dolby/AirPlay service claims, reference album photographs or new service logos are bundled. Fictional profile/music/statistics in native layout fixtures remain test-only; the app uses actual source artwork/data.

Version0.7.0 Unique typography: bundled `app/src/main/res/font/manrope.ttf` is Manrope (Google Fonts distribution), SIL Open Font License1.1. Original copyright/license retained in `licenses/Manrope-OFL.txt` and bundled in the APK as `assets/licenses/Manrope-OFL.txt`. Downloaded24Nov2026 from https://github.com/google/fonts/tree/main/ofl/manrope ; file SHA256 `3ae11c49db0455a3cc33e37d380f20fdb8c7f8b41dc07625c177e3d87a9d6ae6`. In 0.7.0 the app retained the earlier typography for other interfaces. Unique followed the user-approved Aura concepts, while its sample catalogue remained in fixtures. Pulse later combined Expressive and Unique.
