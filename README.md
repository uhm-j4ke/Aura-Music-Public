# Aura Music Player

Aura is a native music player for Android 8.0 and newer. Stream music, play local files and download tracks for offline listening.

[**Download Aura**](https://github.com/uhm-j4ke/Aura-Music-Public/releases/latest) · [Release history](https://github.com/uhm-j4ke/Aura-Music-Public/releases)

<p align="center">
  <a href="docs/posters/classic.webp"><img src="docs/posters/classic.webp" width="24%" alt="Classic with a light library and serif player"></a>
  <a href="docs/posters/pulse.webp"><img src="docs/posters/pulse.webp" width="24%" alt="Pulse with colourful mix cards and a wavy seek bar"></a>
  <a href="docs/posters/spotify.webp"><img src="docs/posters/spotify.webp" width="24%" alt="Spotify-style with a compact dark library and green playback controls"></a>
  <a href="docs/posters/ember.webp"><img src="docs/posters/ember.webp" width="24%" alt="Ember with a warm dark theme and waveform player"></a>
</p>

Choose **Classic**, **Pulse**, **Spotify** or **Ember** separately for browsing and playback. Mix styles, customise the dock or fill the player with cover art.

## Features

- **Playback** — Queue songs, play next, shuffle, repeat, crossfade or set a sleep timer. Control playback over Bluetooth or from the lock screen.
- **Aura Flow** — Open a saved or smart playlist and tap Aura Flow. Review the queue, preview the blends, then tap Play Flow. Turn off Arrange by sound to keep the original order. Your saved playlist stays intact.
- **Beat matching** — Flow estimates tempo, key and energy on your device. Compatible tracks line up on the beat and gently return to normal speed. Use Match beats between two songs in Mix to fine-tune and save a transition.
- **Playlist Mix** — Turn on Mix in a saved playlist. Tap Mix between tracks, or beside the outgoing song in landscape, to preview and save a transition. Tap the duration to adjust seconds, bars or beat offset. Open Volume, Bass EQ or Effects for more control. The playlist sampler is in the playlist menu. Same-album songs play through naturally unless you edit the pair.
- **Appearance** — Pick separate colours for the app background, dock and dock buttons. Turn on Simple interface for fewer controls, or enable Stagger on scroll in Appearance → Motion.
- **Dock style** — In Appearance → Dock, preview Rounded (Pulse and Spotify) or Standard (Classic and Ember) with any theme. Choose Theme to follow the app appearance. Playback controls and custom colours stay the same.
- **Dock layout** — Choose Unified or Split to keep the player and tabs together or separate. Auto restores your saved layouts. Turn on Pill mini-player for matching rounded playback and navigation bars. Turn it off to restore your previous layout.
- **Landscape** — Browse up to five Library covers per row on phones and see two columns of search results when there’s room. Scroll a playlist under floating controls and tap the magnifier to search it. Mix puts the waveform beside the controls. After 10 seconds, the mini-player shrinks to a circular cover and the dock stays centred. Tap it to bring the controls back.
- **Settings** — On tablets and landscape phones, choose a section on the left and edit its settings on the right. Expand Appearance to find Dock and Motion.
- **Tablet mode** — Home and Library fit more covers in each row. Search shows two columns when there’s room. Aura adapts automatically as you rotate or resize the window.
- **Liquid Glass** — On Android 13 and newer, turn on Liquid Glass in Appearance to see the background through the dock, floating playlist controls, playback button and menus, including the queue and Customise Home. Your colour choices still apply.
- **Downloads** — Open a song’s menu and choose Remove download to free space while keeping likes and playlists.
- **Music videos and lyrics** — Switch to the official music video when available. Follow synced lyrics and adjust timing for each song.
- **Library** — Import playlists, back up playlists and likes, and search local or downloaded music offline.
- **Discovery** — Open Artist mixes on Home for favourites and related tracks. Save a mix as a playlist, follow artists and see your listening trends in weekly recaps.
- **Power controls** — Fine-tune streaming, effects, downloads and discovery in Low energy usage. Ultra low power switches to a downloads-only library.

### How Flow works

Flow checks local audio and downloads when you open it. For online songs, choose **Analyse streams** on an unmetered connection with Data Saver off. Flow reads short samples and caches the measurements on your device for up to seven days. It can use up to 1.5 MiB of sampled audio per stream, plus requests to locate the audio. You can use the results so far or cancel at any time.

Flow keeps manually edited pairs together. It estimates the beat at the end of one track and the start of the next. Where the beats are clear, it adjusts the incoming tempo by up to 8% while preserving pitch. Changing tempos, silence or slow loading can affect timing. Unmatched pairs use fades or natural transitions. **Skip crossfade** in Low energy usage pauses mixing.

## Install or update Aura

Download the APK from the [latest release](https://github.com/uhm-j4ke/Aura-Music-Public/releases/latest) and open it on your Android device. Install it over your existing copy of Aura to keep your library and settings.

## Build from source

Use Android Studio with JDK 21 and Android SDK 36. The Gradle wrapper builds a debug APK with `./gradlew :app:assembleDebug`.

Aura is licensed under GPL-3.0. [Licence](LICENSE) · [Third-party notices](THIRD_PARTY.md)
