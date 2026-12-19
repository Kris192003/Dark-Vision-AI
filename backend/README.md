# Trend discovery backend

This service periodically reads RSS metadata from feeds you explicitly configure, deduplicates entries, assigns categories and produces original wallpaper prompts. It does not download or republish source images.

## Run
- Use Python 3.11+
- Install `requirements.txt`
- Copy `.env.example` to `.env` and configure `TREND_RSS_FEEDS` with RSS URLs whose terms permit automated retrieval.
- Set a strong `ADMIN_TOKEN`.
- Start with `uvicorn app:app --host 0.0.0.0 --port 8000`.

The default scan interval is every 10 minutes (configurable with `SCAN_INTERVAL_MINUTES`, minimum 1 minute). The service stores trend metadata in SQLite and exposes `/trends`, `/health`, and a protected manual scan endpoint.

## Important limitations
- This is an initial RSS-based trend collector, not a universal web scraper.
- Add source adapters only for websites/APIs that permit automated access. Respect robots.txt, terms, rate limits, attribution and copyright.
- It analyses trend metadata and generates original prompts. It does not copy wallpaper images from websites.
- Actual AI image rendering still requires a provider-specific backend adapter and a provider account/API key. Keep secrets on the server, never in the Android APK.
- For continuous scans while the Android app is closed, deploy this backend on an always-on server or scheduled worker. A phone-only background task cannot reliably run 24/7.
