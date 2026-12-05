const crypto = require("node:crypto");

const MODEL = "gemini-3.5-flash-lite";
const MAX_MESSAGES = 12;
const MAX_MESSAGE_CHARS = 3000;
const MAX_TOTAL_CHARS = 14000;

function safeEqual(left, right) {
  const a = Buffer.from(String(left || ""));
  const b = Buffer.from(String(right || ""));
  return a.length === b.length && a.length > 0 && crypto.timingSafeEqual(a, b);
}

function getBody(req) {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string") {
    try { return JSON.parse(req.body); } catch { return null; }
  }
  return null;
}

function rateLimited(req) {
  const forwarded = req.headers["x-forwarded-for"];
  const ip = String(Array.isArray(forwarded) ? forwarded[0] : forwarded || "unknown").split(",")[0].trim();
  const now = Date.now();
  const store = globalThis.__akAiRateLimit || (globalThis.__akAiRateLimit = new Map());
  const recent = (store.get(ip) || []).filter(time => now - time < 60_000);
  if (recent.length >= 12) return true;
  recent.push(now);
  store.set(ip, recent);
  if (store.size > 500) {
    for (const [key, values] of store) {
      if (!values.length || now - values[values.length - 1] > 10 * 60_000) store.delete(key);
    }
  }
  return false;
}

module.exports = async function handler(req, res) {
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("X-Content-Type-Options", "nosniff");

  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return res.status(405).json({ error: "Method not allowed." });
  }

  const body = getBody(req);
  if (!body) return res.status(400).json({ error: "Invalid request body." });

  const expectedCode = process.env.AK_AI_ACCESS_CODE;
  if (!expectedCode || !process.env.GEMINI_API_KEY) {
    return res.status(503).json({
      code: "SETUP_REQUIRED",
      error: "AK AI server setup is not complete. Add the two required secrets in Vercel."
    });
  }

  if (rateLimited(req)) {
    return res.status(429).json({ code: "LOCAL_RATE_LIMIT", error: "Too many attempts. Please wait one minute and try again." });
  }

  const suppliedCode = req.headers["x-ak-access-code"];
  if (!safeEqual(suppliedCode, expectedCode)) {
    return res.status(401).json({ code: "UNAUTHORIZED", error: "That access code is not correct." });
  }

  if (body.action === "check") return res.status(200).json({ ok: true });

  if (!Array.isArray(body.messages) || body.messages.length === 0 || body.messages.length > MAX_MESSAGES) {
    return res.status(400).json({ error: "Send between 1 and 12 recent messages." });
  }

  let totalChars = 0;
  const contents = [];
  for (const message of body.messages) {
    if (!message || !["user", "assistant"].includes(message.role) || typeof message.text !== "string") {
      return res.status(400).json({ error: "Invalid chat message." });
    }
    const text = message.text.trim();
    if (!text || text.length > MAX_MESSAGE_CHARS) {
      return res.status(400).json({ error: "Each message must be between 1 and 3000 characters." });
    }
    totalChars += text.length;
    contents.push({
      role: message.role === "assistant" ? "model" : "user",
      parts: [{ text }]
    });
  }
  if (totalChars > MAX_TOTAL_CHARS) {
    return res.status(413).json({ error: "This conversation is too long. Start a new chat or clear old messages." });
  }
  if (contents[contents.length - 1].role !== "user") {
    return res.status(400).json({ error: "The latest message must be from you." });
  }

  const systemInstruction = [
    "You are AK AI, the private development and business assistant created by AK DEVELOP.",
    "Help the owner with software development, AK AI product planning, research, writing, learning, and practical business workflows.",
    "Reply in the same language as the latest user message. Use clear, friendly language and concise answers unless detail is requested.",
    "Be honest about uncertainty. Do not claim to control the user's phone, access accounts, browse live information, or perform actions unless a connected tool actually did so.",
    "Do not ask for passwords, API keys, recovery codes, or other secrets. Remind the user not to share confidential or sensitive personal information with this free-tier test.",
    "You do not have live web browsing or device-control tools in this version. Never invent current facts, external search results, or completed actions."
  ].join(" ");

  try {
    const response = await fetch(
      "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": process.env.GEMINI_API_KEY
        },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: systemInstruction }] },
          contents,
          generationConfig: {
            temperature: 0.65,
            maxOutputTokens: 700,
            responseMimeType: "text/plain"
          }
        }),
        signal: AbortSignal.timeout(30_000)
      }
    );

    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      if (response.status === 429) {
        return res.status(429).json({
          code: "FREE_QUOTA_LIMIT",
          error: "Gemini's free request limit has been reached or is temporarily busy. No paid fallback is configured; please try later."
        });
      }
      if (response.status === 400 || response.status === 403) {
        return res.status(502).json({
          code: "GEMINI_CONFIG",
          error: "Gemini rejected this request. Check that the API key is valid and the selected model is available to its free tier."
        });
      }
      return res.status(502).json({
        code: "GEMINI_UNAVAILABLE",
        error: "Gemini is temporarily unavailable. Please try again later."
      });
    }

    const answer = (data.candidates?.[0]?.content?.parts || [])
      .filter(part => typeof part.text === "string")
      .map(part => part.text)
      .join("")
      .trim();

    if (!answer) {
      return res.status(502).json({ error: "AK AI did not receive a text answer. Please try again." });
    }
    return res.status(200).json({ reply: answer, model: MODEL });
  } catch (error) {
    const timedOut = error && (error.name === "TimeoutError" || error.name === "AbortError");
    return res.status(timedOut ? 504 : 502).json({
      error: timedOut ? "Gemini took too long to reply. Please try again." : "Could not reach Gemini. Check your connection and try again."
    });
  }
};
