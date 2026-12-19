# AI Wallpaper Studio

Android-first hybrid AI wallpaper generator.

## Starter app included
- Native Kotlin + Jetpack Compose Android project
- Dark UI with Create, Discover and Saved tabs
- Wallpaper category selector, prompt entry and HD/2K/4K preference chips
- Honest demo mode: it prepares a prompt but does not pretend to render an image without a connected provider

## Hybrid AI architecture
1. Android app calls your HTTPS backend.
2. Backend authenticates requests, applies rate limits and calls the selected image-generation provider.
3. Provider credentials live only in backend environment secrets, never in the APK.
4. Trend ingestion uses permitted public APIs, RSS feeds, licensed datasets and sources that explicitly allow automated access.
5. Extract trend keywords, palettes and style signals; turn them into original prompts. Do not copy or redistribute scraped copyrighted images.

## Planned next milestones
- Backend endpoints for generation, trend summaries, history and user quotas
- Provider adapter for a selected image-generation service
- Real wallpaper download and Android set-wallpaper flow
- Favorites and generation history persistence
- Trend-source connectors with attribution, rate limits and terms compliance

## Build an APK
1. Open this repository in Android Studio with JDK 17 and Android SDK 35 installed.
2. Allow Gradle sync to complete.
3. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. For distribution, configure signing and create a signed APK or AAB.

**Status:** Source starter files have been committed. No APK has yet been built or device-tested. The image-generation backend and live trend connectors are not yet implemented.
