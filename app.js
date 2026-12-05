(() => {
  "use strict";

  const STORAGE_KEY = "ak-ai-chat-v1";
  const SESSION_KEY = "ak-ai-session-code";
  const messagesEl = document.getElementById("messages");
  const form = document.getElementById("chat-form");
  const input = document.getElementById("message-input");
  const sendButton = document.getElementById("send-button");
  const micButton = document.getElementById("mic-button");
  const installButton = document.getElementById("install-button");
  const clearButton = document.getElementById("clear-button");
  const toastEl = document.getElementById("toast");
  const composerNote = document.getElementById("composer-note");
  const accessGate = document.getElementById("access-gate");
  const appShell = document.getElementById("app-shell");
  const accessForm = document.getElementById("access-form");
  const accessInput = document.getElementById("access-input");
  const accessNote = document.getElementById("access-note");
  const accessSubmit = document.getElementById("access-submit");

  let history = [];
  let installPrompt = null;
  let toastTimer = null;
  let recognition = null;
  let accessCode = "";
  let sending = false;

  function showToast(message) {
    toastEl.textContent = message;
    toastEl.classList.add("show");
    window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => toastEl.classList.remove("show"), 3000);
  }

  function saveHistory() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(history.slice(-80)));
    } catch {
      showToast("Chat history could not be saved on this device.");
    }
  }

  function renderMessage(item) {
    const wrapper = document.createElement("article");
    wrapper.className = "message " + (item.role === "user" ? "user" : "assistant");
    const body = document.createElement("div");
    body.textContent = item.text;
    const meta = document.createElement("span");
    meta.className = "message-meta";
    meta.textContent = (item.role === "user" ? "YOU" : "AK AI") + " · " + item.time;
    wrapper.append(body, meta);
    messagesEl.appendChild(wrapper);
  }

  function scrollToLatest() {
    messagesEl.scrollTop = messagesEl.scrollHeight;
  }

  function addMessage(role, text) {
    const item = {
      role,
      text: String(text),
      time: new Intl.DateTimeFormat(undefined, { hour: "2-digit", minute: "2-digit" }).format(new Date())
    };
    history.push(item);
    renderMessage(item);
    saveHistory();
    scrollToLatest();
    return item;
  }

  function loadHistory() {
    try {
      const stored = JSON.parse(localStorage.getItem(STORAGE_KEY) || "[]");
      if (Array.isArray(stored)) {
        history = stored.filter(item =>
          item && (item.role === "user" || item.role === "assistant") &&
          typeof item.text === "string" && typeof item.time === "string"
        ).slice(-80);
      }
    } catch {
      history = [];
    }
    if (history.length) {
      const welcome = document.getElementById("welcome-card");
      if (welcome) welcome.remove();
      history.forEach(renderMessage);
      scrollToLatest();
    }
  }

  async function verifyAccessCode(code) {
    const response = await fetch("/api/chat", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-ak-access-code": code
      },
      body: JSON.stringify({ action: "check" })
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      const error = new Error(data.error || "Could not unlock AK AI.");
      error.code = data.code || "";
      throw error;
    }
    return true;
  }

  function unlockApp(code) {
    accessCode = code;
    accessGate.classList.add("hidden");
    appShell.removeAttribute("aria-hidden");
    accessNote.textContent = "Private access verified.";
    input.focus();
  }

  accessForm.addEventListener("submit", async event => {
    event.preventDefault();
    const code = accessInput.value.trim();
    if (!code) return;
    accessSubmit.disabled = true;
    accessSubmit.textContent = "Checking...";
    accessNote.textContent = "Verifying your private access…";
    try {
      await verifyAccessCode(code);
      sessionStorage.setItem(SESSION_KEY, code);
      unlockApp(code);
    } catch (error) {
      accessNote.textContent = error.message;
      if (error.code === "SETUP_REQUIRED") {
        accessNote.textContent += " The owner must finish the Vercel setup first.";
      }
      accessInput.select();
    } finally {
      accessSubmit.disabled = false;
      accessSubmit.textContent = "Unlock AK AI";
    }
  });

  try {
    const savedCode = sessionStorage.getItem(SESSION_KEY);
    if (savedCode) {
      verifyAccessCode(savedCode)
        .then(() => unlockApp(savedCode))
        .catch(() => {
          sessionStorage.removeItem(SESSION_KEY);
          accessGate.classList.remove("hidden");
        });
    }
  } catch {
    // The user can still unlock manually if session storage is unavailable.
  }

  async function askAkAi() {
    const recent = history.slice(-8).map(item => ({
      role: item.role,
      text: item.text
    }));
    while (recent.length > 1 && recent.reduce((sum, item) => sum + item.text.length, 0) > 12000) {
      recent.shift();
    }
    const response = await fetch("/api/chat", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-ak-access-code": accessCode
      },
      body: JSON.stringify({ messages: recent })
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      const error = new Error(data.error || "AK AI could not answer.");
      error.code = data.code || "";
      throw error;
    }
    return data.reply;
  }

  async function sendMessage(rawText) {
    const text = String(rawText || "").trim();
    if (!text || sending) return;
    if (!accessCode) {
      showToast("Unlock AK AI first.");
      return;
    }

    const welcome = document.getElementById("welcome-card");
    if (welcome) welcome.remove();

    addMessage("user", text);
    input.value = "";
    resizeInput();
    sending = true;
    sendButton.disabled = true;
    sendButton.querySelector("span").textContent = "Thinking";

    try {
      const answer = await askAkAi();
      addMessage("assistant", answer);
    } catch (error) {
      addMessage("assistant", error.message);
      if (error.code === "UNAUTHORIZED") {
        accessCode = "";
        sessionStorage.removeItem(SESSION_KEY);
        appShell.setAttribute("aria-hidden", "true");
        accessGate.classList.remove("hidden");
        accessNote.textContent = "Your access code was rejected. Please sign in again.";
      }
    } finally {
      sending = false;
      sendButton.disabled = false;
      sendButton.querySelector("span").textContent = "Send";
      input.focus();
    }
  }

  function resizeInput() {
    input.style.height = "auto";
    input.style.height = Math.min(input.scrollHeight, 120) + "px";
  }

  form.addEventListener("submit", event => {
    event.preventDefault();
    sendMessage(input.value);
  });

  input.addEventListener("input", resizeInput);
  input.addEventListener("keydown", event => {
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      form.requestSubmit();
    }
  });

  document.querySelectorAll("[data-prompt]").forEach(button => {
    button.addEventListener("click", () => sendMessage(button.getAttribute("data-prompt")));
  });

  clearButton.addEventListener("click", () => {
    if (!history.length) {
      showToast("There is no chat history to clear.");
      return;
    }
    if (!window.confirm("Clear the chat history stored on this device?")) return;
    history = [];
    localStorage.removeItem(STORAGE_KEY);
    messagesEl.replaceChildren();
    const welcome = document.createElement("div");
    welcome.className = "welcome-card";
    welcome.id = "welcome-card";
    const icon = document.createElement("span");
    icon.className = "welcome-icon";
    icon.textContent = "✦";
    const copy = document.createElement("div");
    const title = document.createElement("strong");
    title.textContent = "AK AI is ready.";
    const detail = document.createElement("p");
    detail.textContent = "Ask about software development, product ideas, learning, planning or business workflows.";
    copy.append(title, detail);
    welcome.append(icon, copy);
    messagesEl.appendChild(welcome);
    showToast("Chat history cleared.");
  });

  function setupVoiceInput() {
    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      micButton.disabled = true;
      micButton.title = "Voice input is not supported in this browser";
      composerNote.textContent = "Voice input is not supported by this browser · Enter to send";
      return;
    }
    recognition = new SpeechRecognition();
    recognition.lang = "am-ET";
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.addEventListener("start", () => {
      micButton.classList.add("listening");
      micButton.setAttribute("aria-label", "Listening");
      showToast("Listening… speak now.");
    });
    recognition.addEventListener("end", () => {
      micButton.classList.remove("listening");
      micButton.setAttribute("aria-label", "Speak a message");
    });
    recognition.addEventListener("result", event => {
      const spoken = event.results && event.results[0] && event.results[0][0]
        ? event.results[0][0].transcript
        : "";
      if (spoken) {
        input.value = spoken;
        resizeInput();
        input.focus();
      }
    });
    recognition.addEventListener("error", event => {
      showToast(event.error === "not-allowed"
        ? "Microphone permission was denied."
        : "Voice input stopped. Please try again.");
    });
    micButton.addEventListener("click", () => {
      try { recognition.start(); }
      catch { showToast("Voice input is already active."); }
    });
  }

  function setupInstall() {
    window.addEventListener("beforeinstallprompt", event => {
      event.preventDefault();
      installPrompt = event;
      installButton.classList.add("visible");
    });
    window.addEventListener("appinstalled", () => {
      installPrompt = null;
      installButton.classList.remove("visible");
      showToast("AK AI was installed successfully.");
    });
    installButton.addEventListener("click", async () => {
      if (!installPrompt) {
        showToast("Open your browser menu and choose “Install app” or “Add to Home screen”.");
        return;
      }
      installPrompt.prompt();
      await installPrompt.userChoice;
      installPrompt = null;
      installButton.classList.remove("visible");
    });
  }

  function setupSpeechOutput() {
    if (!("speechSynthesis" in window)) return;
    messagesEl.addEventListener("click", event => {
      const message = event.target.closest(".message.assistant");
      if (!message) return;
      const text = message.querySelector("div");
      if (!text || !text.textContent) return;
      window.speechSynthesis.cancel();
      const utterance = new SpeechSynthesisUtterance(text.textContent);
      utterance.lang = /[\u1200-\u137F]/.test(text.textContent) ? "am-ET" : "en-US";
      window.speechSynthesis.speak(utterance);
      showToast("Playing assistant reply.");
    });
  }

  if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost")) {
    window.addEventListener("load", () => {
      navigator.serviceWorker.register("/sw.js").catch(() => {
        showToast("Offline support could not be enabled in this browser.");
      });
    });
  }

  loadHistory();
  setupVoiceInput();
  setupInstall();
  setupSpeechOutput();
})();
