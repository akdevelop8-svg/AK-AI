# AK AI — by AK DEVELOP

A mobile-first installable Progressive Web App prototype for AK AI.

## Run

Serve this folder with any static web server, or deploy it to Vercel. The app is currently a local demo: chat history is stored on the device, and browser speech features depend on browser support. A hosted AI backend is not connected yet.

## Files

- `index.html` — app shell
- `styles.css` — responsive dark interface
- `app.js` — chat UI, local demo replies, speech input/output, install prompt
- `manifest.webmanifest` — PWA manifest
- `sw.js` — offline app-shell cache
- `icon.svg` — app icon

## Security

Do not put API keys or service-role credentials in frontend files. Connect an AI provider through a server-side Vercel Function or Supabase Edge Function and store credentials as server-side secrets.

## Roadmap

1. Add a secure AI backend.
2. Add authentication and optional sync.
3. Package for Android after the PWA is stable.
