<!-- Date: 2026-12-31 | Status: Live | Why: new animated look and an up-to-date feature list -->
<div align="center">

<img src="assets/banner.svg" alt="Soundsphere. Your music, in sync everywhere." width="100%" />

<br/><br/>

[![Latest release](https://img.shields.io/github/v/release/Hud-sonn/soundsphere?style=for-the-badge&labelColor=04101f&color=1f6fe0)](https://github.com/Hud-sonn/soundsphere/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Hud-sonn/soundsphere/total?style=for-the-badge&labelColor=04101f&color=2fb7d8)](https://github.com/Hud-sonn/soundsphere/releases)
[![License](https://img.shields.io/github/license/Hud-sonn/soundsphere?style=for-the-badge&labelColor=04101f&color=2fd3c9)](LICENSE)

### A free, open-source music app for Android

[**Download**](#download) · [**Features**](#features) · [**Screenshots**](#screenshots) · [**Account**](#account) · [**Build**](#build-from-source) · [**FAQ**](#faq)

</div>

> [!NOTE]
> **Soundsphere is in beta.** Found a problem? In the app, open **Settings → About → WhatsApp feedback group** and tell us what happened and your phone model.

> [!WARNING]
> If YouTube Music isn't available in your country, you need a **VPN or proxy** set to a supported country.

<img src="assets/divider.svg" alt="" width="100%" />

## Features

<table>
  <tr>
    <td width="50%" valign="top">

### 🎧 Playback
- Stream songs and videos, also in the background
- Download music and listen offline
- Equalizer, tempo and pitch
- Even volume between songs, skip silence
- Sleep timer

</td>
    <td width="50%" valign="top">

### 🤝 Together
- **Blend**: playlists you build with friends
- **Listen Together**: hear the same song at the same time, and vote to skip
- Share links that open straight in the app

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

### ✨ Discover
- Quick picks made for you
- New releases on Home that play in the app
- **AI Curator**: describe a mood, get a playlist
- Recognize a song playing near you

</td>
    <td width="50%" valign="top">

### 📚 Library
- Playlists, likes and followed artists saved to your account
- Changes made offline are sent when you're back online
- Import playlists and reorder songs
- Optional YouTube Music sign-in

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

### 🎤 Lyrics
- Lyrics that follow the song
- AI translation

</td>
    <td width="50%" valign="top">

### 🎨 Your look
- Light, dark, pure black and dynamic colors
- 19 ready-made color palettes
- Your own photo as wallpaper
- Home screen widget

</td>
  </tr>
</table>

<img src="assets/divider.svg" alt="" width="100%" />

## Screenshots

<div align="center">

<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_1.png" alt="Home screen" width="30%" />
<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_5.png" alt="Player" width="30%" />
<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_6.png" alt="Lyrics" width="30%" />
<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_2.png" alt="Artist page" width="30%" />
<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_4.png" alt="Listen Together" width="30%" />
<img src="fastlane/metadata/android/en-US/images/screenshots/screenshot_3.png" alt="Recognize music" width="30%" />

</div>

<img src="assets/divider.svg" alt="" width="100%" />

## Download

Get the newest version from the [**releases page**](https://github.com/Hud-sonn/soundsphere/releases/latest). Android 8 or newer.

| File | Choose it if |
| --- | --- |
| `Soundsphere.apk` | You want the standard app, with no closed-source Google parts |
| `Soundsphere-with-Google-Cast.apk` | You want to play on a TV or speaker with Google Cast |

Not sure? Take `Soundsphere.apk`. The app tells you when a new version is out.

## Account

You need a free Soundsphere account. Sign up with an email address and confirm it with a one-time code. It is separate from your YouTube Music account, which is optional.

<details>
<summary><h2>Build from source</h2></summary>

You need JDK 21 and the Android SDK.

```bash
git clone --recurse-submodules https://github.com/Hud-sonn/soundsphere.git
cd soundsphere
./gradlew :app:assembleFossDebug
```

The app is written to `app/build/outputs/apk/universalFoss/debug/`.

For a release build, put your keystore at `app/keystore/release.keystore`, set `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`, and run `./gradlew :app:assembleFossRelease`.

</details>

## FAQ

<details>
<summary><b>Is this made by YouTube or Google?</b></summary>
<br/>
No. Soundsphere is an independent project. It is not affiliated with, funded, authorized or endorsed by YouTube, Google LLC or any of their affiliates and subsidiaries.
</details>

<details>
<summary><b>Do I need a Soundsphere account?</b></summary>
<br/>
Yes. You can sign up with any email address.
</details>

<details>
<summary><b>Can I use my YouTube Music account?</b></summary>
<br/>
Yes. You can sign in to it as well, but you don't have to.
</details>

<img src="assets/divider.svg" alt="" width="100%" />

## Credits

Soundsphere is a fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist). Thank you to the Metrolist team and to everyone behind these projects:

- [Better Lyrics](https://better-lyrics.boidu.dev): lyrics timed word by word
- [soundsphere-listen](https://github.com/Hud-sonn/soundsphere-listen): the Listen Together server, based on [metroserver](https://github.com/MetrolistGroup/metroserver)
- [MusicRecognizer](https://github.com/aleksey-saenko/MusicRecognizer): song recognition
- [zemer-cipher](https://github.com/ZemerTeam/zemer-cipher): playback support

Licensed under [GPL-3.0](LICENSE).
