# DMXplay+ Streaming Platform

DMXplay+ is a modern, high-performance Android media streaming and downloader platform built with Kotlin, Jetpack Compose, ExoPlayer, and Cloud Firestore. It delivers an immersive, commercial-grade entertainment experience with real-time cloud synchronization, local media playback, sensor-based auto-rotate video players, and Spotify-like subscription tiers.

---

## Architecture & Core Features

- **Jetpack Compose UI & Material 3**: Crafted with One UI inspired fluid layouts, custom glassmorphism components, dark theme optimization, and responsive design for handhelds, foldables, and tablets.
- **Sensor Auto-Rotate Video Players**: Fullscreen and inline players feature default sensor-based auto-rotation, adapting instantly to device angle changes.
- **Universal Media Engine**: Powered by ExoPlayer supporting adaptive streaming, multi-audio tracks, subtitle caching, and system-wide local device video/audio playback.
- **Per-User Private Data & Cloud Sync**: Secure Firestore synchronization backed by Google Sign-In via Jetpack Credential Manager, ensuring zero-trust data isolation per user account.
- **Spotify-Like Subscription Tiers**: Built-in support for Standard Free and DMXplay+ Premium subscriber tiers with exclusive streaming privileges and priority performance.

---

## Technology Stack

- **Language**: Kotlin 100%
- **UI Framework**: Jetpack Compose & Material Design 3
- **Media Playback**: Media3 ExoPlayer & MediaSession
- **Local Persistence**: Room Database & DataStore Preferences
- **Cloud Backend**: Firebase Firestore & Firebase Authentication
- **Network & Parsing**: Retrofit, OkHttp, Moshi, and Kotlinx Serialization

---

## Getting Started

1. Open the project in Android Studio (Jellyfish or newer).
2. Configure your Firebase project and Google Sign-In credentials.
3. Build and run the app on an Android device or emulator (minSdk 24, targetSdk 34).

© DMXplay+ Entertainment. All rights reserved.
