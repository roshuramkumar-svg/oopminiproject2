function formValues(form) {
  return new URLSearchParams(new FormData(form));
}

var themeSelect = document.getElementById("theme-select");
var themeToggle = document.getElementById("theme-toggle");
var savedTheme = localStorage.getItem("lumen-theme") || "sage";
var savedMode = localStorage.getItem("lumen-mode") || "light";
if (["sage", "lavender", "sand", "ocean"].indexOf(savedTheme) === -1) savedTheme = "sage";
if (savedMode !== "dark") savedMode = "light";
document.body.setAttribute("data-theme", savedTheme + "-" + savedMode);
if (themeSelect) themeSelect.value = savedTheme;
if (themeToggle) themeToggle.checked = savedMode === "dark";
if (themeSelect) themeSelect.addEventListener("change", function () {
  savedTheme = themeSelect.value;
  document.body.setAttribute("data-theme", savedTheme + "-" + savedMode);
  localStorage.setItem("lumen-theme", savedTheme);
});
if (themeToggle) themeToggle.addEventListener("change", function () {
  var mode = "light";
  if (themeToggle.checked) mode = "dark";
  savedMode = mode;
  document.body.setAttribute("data-theme", savedTheme + "-" + savedMode);
  localStorage.setItem("lumen-mode", mode);
});

document.querySelectorAll(".tab").forEach(function (tab) {
  tab.addEventListener("click", function () {
    document.querySelectorAll(".tab").forEach(function (item) { item.classList.remove("active"); });
    document.querySelectorAll(".auth-form").forEach(function (form) { form.classList.add("hidden"); });
    tab.classList.add("active");
    document.getElementById(tab.dataset.tab).classList.remove("hidden");
  });
});

document.querySelectorAll(".auth-form").forEach(function (form) {
  form.addEventListener("submit", async function (event) {
    event.preventDefault();
    var status = document.getElementById("auth-status");
    status.textContent = "Please wait…";
    try {
      var endpoint = form.id === "signup" ? "/api/signup" : "/api/login";
      var response = await fetch(endpoint, { method: "POST", body: formValues(form) });
      var result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not sign in.");
      location.href = "app.html";
    } catch (error) {
      status.textContent = error.message;
    }
  });
});

document.querySelectorAll(".nav-link").forEach(function (link) {
  link.addEventListener("click", function () {
    document.querySelectorAll(".nav-link,.view").forEach(function (el) { el.classList.remove("active"); });
    link.classList.add("active");
    document.getElementById(link.dataset.view).classList.add("active");
  });
});

document.querySelectorAll(".workspace form:not(#quick-capture-form):not(#password-form)").forEach(function (form) {
  form.addEventListener("submit", function (event) { event.preventDefault(); });
});

var search = document.getElementById("note-search");
if (search) search.addEventListener("input", function () {
  document.querySelectorAll("#notes .check").forEach(function (note) {
    note.hidden = !note.textContent.toLowerCase().includes(search.value.toLowerCase());
  });
});

function localDate() {
  var today = new Date();
  var month = String(today.getMonth() + 1).padStart(2, "0");
  var day = String(today.getDate()).padStart(2, "0");
  return today.getFullYear() + "-" + month + "-" + day;
}

function saveInsightForm(form, path, statusId) {
  form.addEventListener("submit", async function (event) {
    event.preventDefault();
    var status = document.getElementById(statusId);
    status.textContent = "Saving…";
    try {
      var response = await fetch(path, { method: "POST", body: formValues(form) });
      var result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not save this entry.");
      status.textContent = "Saved.";
      await loadInsights();
    } catch (error) {
      status.textContent = error.message;
    }
  });
}

var insightsView = document.getElementById("insights");
async function loadInsights() {
  if (!insightsView) return;
  try {
    var response = await fetch("/api/insights");
    var result = await response.json();
    if (!response.ok) throw new Error(result.error || "Could not load insights.");
    document.getElementById("pace-result").textContent = result.pace;
    document.getElementById("eco-result").textContent = result.eco;
    document.getElementById("correlation-result").textContent = result.correlation;
    drawBalanceChart(result.balance);
  } catch (error) {
    document.getElementById("pace-result").textContent = error.message;
  }
}

function drawBalanceChart(scores) {
  var canvas = document.getElementById("balance-chart");
  if (!canvas) return;
  var context = canvas.getContext("2d");
  if (!context) return;
  var labels = ["Health", "Career", "Finance", "Relationships", "Growth", "Fun", "Environment", "Rest"];
  var centerX = canvas.width / 2;
  var centerY = canvas.height / 2;
  var radius = 105;
  context.clearRect(0, 0, canvas.width, canvas.height);
  context.font = "12px Arial";
  context.textAlign = "center";
  context.textBaseline = "middle";
  context.strokeStyle = "#b9c9bd";
  context.fillStyle = getComputedStyle(document.body).color;
  for (var level = 1; level <= 5; level++) {
    context.beginPath();
    for (var point = 0; point < labels.length; point++) {
      var ringAngle = (Math.PI * 2 * point / labels.length) - Math.PI / 2;
      var ringRadius = radius * level / 5;
      var ringX = centerX + Math.cos(ringAngle) * ringRadius;
      var ringY = centerY + Math.sin(ringAngle) * ringRadius;
      if (point === 0) context.moveTo(ringX, ringY);
      else context.lineTo(ringX, ringY);
    }
    context.closePath();
    context.stroke();
  }
  for (var index = 0; index < labels.length; index++) {
    var angle = (Math.PI * 2 * index / labels.length) - Math.PI / 2;
    var labelX = centerX + Math.cos(angle) * (radius + 28);
    var labelY = centerY + Math.sin(angle) * (radius + 22);
    context.fillText(labels[index], labelX, labelY);
    context.beginPath();
    context.moveTo(centerX, centerY);
    context.lineTo(centerX + Math.cos(angle) * radius, centerY + Math.sin(angle) * radius);
    context.stroke();
  }
  context.beginPath();
  for (var scoreIndex = 0; scoreIndex < labels.length; scoreIndex++) {
    var scoreAngle = (Math.PI * 2 * scoreIndex / labels.length) - Math.PI / 2;
    var score = Math.max(0, Math.min(10, scores[labels[scoreIndex]] || 0));
    var x = centerX + Math.cos(scoreAngle) * radius * score / 10;
    var y = centerY + Math.sin(scoreAngle) * radius * score / 10;
    if (scoreIndex === 0) context.moveTo(x, y);
    else context.lineTo(x, y);
  }
  context.closePath();
  context.fillStyle = "rgba(56,116,92,.2)";
  context.fill();
  context.strokeStyle = "#38745c";
  context.lineWidth = 2;
  context.stroke();
}

if (insightsView) {
  document.querySelectorAll("#insights input[type=date]").forEach(function (input) {
    input.value = localDate();
  });
  saveInsightForm(document.getElementById("daily-insight-form"), "/api/insights/daily", "daily-insight-status");
  saveInsightForm(document.getElementById("eco-insight-form"), "/api/insights/eco", "eco-insight-status");
  saveInsightForm(document.getElementById("balance-insight-form"), "/api/insights/balance", "balance-insight-status");
  loadInsights();
}

document.querySelectorAll(".logout-button").forEach(function (button) {
  button.addEventListener("click", async function (event) {
    event.preventDefault();
    try {
      await fetch("/api/logout", { method: "POST" });
      location.href = "login.html";
    } catch (error) {
      alert("Could not sign out. Please try again.");
    }
  });
});

var passwordForm = document.getElementById("password-form");
if (passwordForm) passwordForm.addEventListener("submit", async function (event) {
  event.preventDefault();
  var status = document.getElementById("password-status");
  status.textContent = "Updating password…";
  try {
    var response = await fetch("/api/password", { method: "POST", body: formValues(passwordForm) });
    var result = await response.json();
    if (!response.ok) throw new Error(result.error || "Could not update password.");
    passwordForm.reset();
    status.textContent = "Password updated.";
  } catch (error) {
    status.textContent = error.message;
  }
});

var captureForm = document.getElementById("quick-capture-form");
if (captureForm) {
  var captureInput = document.getElementById("quick-capture-text");
  var captureStatus = document.getElementById("capture-status");
  var confirmCard = document.getElementById("capture-confirm");
  var preview = document.getElementById("capture-preview");
  var saveButton = document.getElementById("capture-save");
  var cancelButton = document.getElementById("capture-cancel");
  var captureList = document.getElementById("capture-list");
  var recognitionType = window.SpeechRecognition || window.webkitSpeechRecognition;
  var voiceButton = document.getElementById("voice-button");

  voiceButton.disabled = !recognitionType;
  voiceButton.title = recognitionType ? "Dictate with your microphone" : "Voice input is not supported in this browser";
  async function loadCaptures() {
    try {
      var response = await fetch("/api/captures");
      var result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not load captures.");
      captureList.replaceChildren();
      if (!result.captures.length) {
        captureList.textContent = "No saved captures yet.";
        return;
      }
      result.captures.forEach(function (item) {
        var row = document.createElement("div");
        row.className = "capture-item";
        var text = document.createElement("span");
        text.textContent = item.type + " · " + item.title + (item.details ? " · " + item.details : "");
        row.appendChild(text);
        if (item.type === "Task" && !item.completed) {
          var complete = document.createElement("button");
          complete.className = "button secondary";
          complete.textContent = "Done";
          complete.addEventListener("click", async function () {
            var response = await fetch("/api/captures/complete", {
              method: "POST", body: new URLSearchParams({ id: item.id })
            });
            if (response.ok) {
              await loadCaptures();
              await loadInsights();
            } else {
              captureStatus.textContent = "Could not update this task.";
            }
          });
          row.appendChild(complete);
        } else if (item.completed) {
          text.textContent += " · Done";
        }
        captureList.appendChild(row);
      });
    } catch (error) {
      captureList.textContent = error.message;
    }
  }
  loadCaptures();

  captureForm.addEventListener("submit", async function (event) {
    event.preventDefault();
    captureStatus.textContent = "Understanding your note…";
    confirmCard.classList.add("hidden");
    saveButton.hidden = false;
    cancelButton.hidden = false;
    try {
      var response = await fetch("/api/capture/parse", {
        method: "POST", headers: { "Content-Type": "text/plain" }, body: captureInput.value
      });
      var result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not understand that note.");
      preview.textContent = "I understood: " + result.summary + ". Save?";
      confirmCard.classList.remove("hidden");
      captureStatus.textContent = "";
    } catch (error) {
      captureStatus.textContent = error.message;
    }
  });

  saveButton.addEventListener("click", async function () {
    saveButton.disabled = true;
    try {
      var response = await fetch("/api/capture/confirm", {
        method: "POST", headers: { "Content-Type": "text/plain" }, body: captureInput.value
      });
      var result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not save this capture.");
      preview.textContent = result.summary + " saved.";
      saveButton.hidden = true;
      cancelButton.hidden = true;
      captureInput.value = "";
      captureStatus.textContent = "Saved.";
      await loadCaptures();
    } catch (error) {
      captureStatus.textContent = error.message;
    } finally {
      saveButton.disabled = false;
    }
  });

  cancelButton.addEventListener("click", function () { confirmCard.classList.add("hidden"); });
  if (recognitionType) voiceButton.addEventListener("click", function () {
    var recognition = new recognitionType();
    recognition.lang = "en-US";
    recognition.onresult = function (event) {
      captureInput.value = event.results[0][0].transcript;
      captureInput.focus();
      captureStatus.textContent = "Voice captured. Review it, then choose Capture.";
    };
    recognition.onerror = function () {
      captureStatus.textContent = "Voice input failed. You can type your note instead.";
    };
    recognition.start();
  });
}
