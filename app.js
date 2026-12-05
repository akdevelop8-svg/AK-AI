(() => {
  "use strict";

  const STORAGE_KEY = "ak-ai-chat-v1";
  const messagesEl = document.getElementById("messages");
  const form = document.getElementById("chat-form");
  const input = document.getElementById("message-input");
  const micButton = document.getElementById("mic-button");
  const installButton = document.getElementById("install-button");
  const clearButton = document.getElementById("clear-button");
  const toastEl = document.getElementById("toast");
  const composerNote = document.getElementById("composer-note");

  let history = [];
  let installPrompt = null;
  let toastTimer = null;
  let recognition = null;

  function showToast(message) {
    toastEl.textContent = message;
    toastEl.classList.add("show");
    window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => toastEl.classList.remove("show"), 2600);
  }

  function saveHistory() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(history.slice(-80)));
    } catch (error) {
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

  function localReply(message) {
    const text = message.toLowerCase().trim();
    const now = new Date();

    if (/^(hi|hello|hey|selam|ሰላም|ሄይ)\b?/.test(text)) {
      return "Hello! I'm AK AI, your personal assistant prototype. How can I help you today?";
    }
    if (/(time|ሰዓት)/.test(text)) {
      return "The time on this device is " + new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" }).format(now) + ".";
    }
    if (/(date|today|ቀን|ዛሬ)/.test(text)) {
      return "Today is " + new Intl.DateTimeFormat(undefined, { weekday: "long", year: "numeric", month: "long", day: "numeric" }).format(now) + ".";
    }
    if (/(who (made|created)|creator|developer|አንተን ማን)/.test(text)) {
      return "I was designed as AK AI by AK DEVELOP.";
    }
    if (/(what can you do|help|features|እርዳታ|ምን ትችላለህ)/.test(text)) {
      return "This first version can save chat on this device, answer a few local demo commands, use supported browser speech-to-text and text-to-speech, and install as a PWA. A real AI model and cloud sync are not connected yet.";
    }
    if (/(your name|who are you|ማን ነህ)/.test(text)) {
      return "I'm AK AI — your personal assistant experience by AK DEVELOP.";
    }
    return "I'm running in LOCAL DEMO mode, so I don't have a connected AI brain yet. The chat interface, local history and supported voice features are ready. The next build step is a secure AI backend.";
  }

  function sendMessage(rawText) {
    const text = String(rawText || "").trim();
    if (!text) return;
    const welcome = document.getElementById("welcome-card");
    if (welcome) welcome.remove();

    addMessage("user", text);
    input.value = "";
    resizeInput();
    window.setTimeout(() => addMessage("assistant", localReply(text)), 260);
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
    detail.textContent = "This first version runs in local demo mode. Try a quick command below.";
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
    recognition.lang = "en-US";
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
      try {
        recognition.start();
      } catch {
        showToast("Voice input is already active.");
      }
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
    // Voice output is intentionally opt-in: tap an assistant reply to hear it.
    messagesEl.addEventListener("click", event => {
      const message = event.target.closest(".message.assistant");
      if (!message) return;
      const text = message.querySelector("div");
      if (!text || !text.textContent) return;
      window.speechSynthesis.cancel();
      const utterance = new SpeechSynthesisUtterance(text.textContent);
      utterance.lang = "en-US";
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