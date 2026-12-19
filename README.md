# AI Wallpaper Studio

Android-first hybrid AI wallpaper generator.

## Product direction

A polished Android app with a hybrid generation experience:
- Free/demo mode with bundled sample wallpapers and prompt builder.
- Premium provider mode connected through a secure backend; API keys must never be shipped in the APK.
- Trend discovery based on permitted public APIs, RSS feeds, licensed datasets, and sources that explicitly allow automated access.
- Analyze trend signals (keywords, palette, subject, style) and generate original prompts. Do not redistribute scraped copyrighted wallpapers or bypass access controls.

## Planned features

- Prompt-to-wallpaper generation
- Categories: anime, nature, galaxy, cars, 3D, fantasy, horror, abstract, minimalist
- Portrait phone presets and HD/2K/4K output choices (actual resolution depends on provider)
- Discover/trending, search, filters, daily inspiration
- Preview, download, favorites, history
- Android wallpaper-setting integration where supported
- Settings, onboarding, error/loading/empty states
- Secure backend integration with environment-managed secrets
- Demo mode when provider credentials are absent

## Android delivery

The application must include an Android build path and instructions for producing a signed APK/AAB. A distributable APK is not available until a successful Android build has been run and verified.

## Suggested architecture

- Android client: Kotlin + Jetpack Compose
- Backend: HTTPS API for image generation and trend ingestion
- Provider adapters: configurable image-generation provider(s)
- Trend adapters: public feeds/APIs with per-source terms and rate limits
- Local storage: favorites and generation history
