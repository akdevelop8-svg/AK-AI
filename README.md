# AK AI — by AK DEVELOP

A mobile-first installable Progressive Web App and private development-assistant prototype.

## Current features

- Private access gate backed by a server-side access code.
- Gemini chat through a Vercel serverless function.
- The backend is pinned to `gemini-3.5-flash-lite`; no paid model fallback, Google Search grounding, or other paid tool is called.
- Chat history remains in the browser's local storage; it is not synced to Supabase.
- Optional browser speech input/output and PWA install support.

## Required Vercel environment variables

Set these in **Vercel → Project → Settings → Environment Variables** for Production (and Preview/Development only when needed):

- `GEMINI_API_KEY` — your Gemini API key.
- `AK_AI_ACCESS_CODE` — a long, private access phrase that only you know.

Do not put either secret in GitHub, frontend files, or a chat message. After adding/changing variables, redeploy the project.

## Free-tier and privacy safeguards

- Use a Gemini API key from a Google Cloud project that has **no active Cloud Billing account**. Do not enable billing for the project. With billing disabled, requests should stop at Google's free quota rather than switching to paid usage.
- Only the free-tier model `gemini-3.5-flash-lite` is used. The app has no paid fallback.
- Free Gemini usage can be used by Google to improve its products and may be reviewed by human reviewers. Do not submit sensitive, confidential, password, financial, health, or other personal information.
- This is a private development prototype for AK DEVELOP work, not a public consumer service. Restrict access to adults and comply with Google's current Gemini API terms.
- The access code is held in session storage for the current browser session. Chat history is saved on the device.
- A lightweight server-instance rate limit is included, but serverless instance rate limits are not a substitute for a managed global rate limiter.

## Local development

Run with a Node/Vercel-compatible server. The API function lives at `api/chat.js`. Configure the two environment variables locally in an untracked `.env.local` file or in Vercel. Never commit real keys.

## Deployment

Push to `main`; Vercel's Git integration should build and deploy automatically.
