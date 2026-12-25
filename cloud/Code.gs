/**
 * NEXORA Cloud Relay — Google Apps Script
 *
 * Deploy as a Web App (Execute as: Me; access: Anyone).
 * Set Script Property NEXORA_TOKEN to a long random secret before deployment.
 * The Android client authenticates every request with that token.
 */

const TOKEN_KEY = "NEXORA_TOKEN";
const COMMAND_KEY = "NEXORA_PENDING_COMMAND";
const STATE_KEY = "NEXORA_LATEST_STATE";
const RESULT_KEY = "NEXORA_LATEST_RESULT";
const SEQ_KEY = "NEXORA_SEQUENCE";

function doGet(e) {
  const p = (e && e.parameter) || {};
  if (p.view === "dashboard") return HtmlService.createHtmlOutputFromFile("Dashboard")
    .setTitle("NEXORA Cloud Console")
    .addMetaTag("viewport", "width=device-width, initial-scale=1");
  if (!authorized_(p.token)) return json_({ ok: false, error: "unauthorized" });
  if (p.action === "poll") return poll_();
  if (p.action === "state") return json_({ ok: true, state: readJson_(STATE_KEY), result: readJson_(RESULT_KEY) });
  if (p.action === "health") return json_({ ok: true, service: "NEXORA Cloud Relay", time: new Date().toISOString() });
  return json_({ ok: false, error: "unknown_action" });
}

function doPost(e) {
  let body;
  try { body = JSON.parse((e && e.postData && e.postData.contents) || "{}"); }
  catch (_) { return json_({ ok: false, error: "invalid_json" }); }
  if (!authorized_(body.token)) return json_({ ok: false, error: "unauthorized" });
  if (body.action === "state") {
    PropertiesService.getScriptProperties().setProperty(STATE_KEY, JSON.stringify({
      device: String(body.device || "android"),
      packageName: String(body.packageName || ""),
      text: String(body.text || "").slice(0, 16000),
      updatedAt: new Date().toISOString()
    }));
    return json_({ ok: true });
  }
  if (body.action === "result") {
    PropertiesService.getScriptProperties().setProperty(RESULT_KEY, JSON.stringify({
      id: String(body.id || ""),
      ok: !!body.ok,
      message: String(body.message || "").slice(0, 1000),
      updatedAt: new Date().toISOString()
    }));
    return json_({ ok: true });
  }
  return json_({ ok: false, error: "unknown_action" });
}

function queueCommand(type, value) {
  const allowed = ["open_url", "click_text", "type_text", "scroll", "back", "inspect"];
  if (allowed.indexOf(type) < 0) throw new Error("Unsupported command.");
  const lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    const props = PropertiesService.getScriptProperties();
    const pending = readJson_(COMMAND_KEY);
    if (pending && pending.status === "queued") throw new Error("A command is already queued.");
    const id = String(Number(props.getProperty(SEQ_KEY) || "0") + 1);
    props.setProperty(SEQ_KEY, id);
    const command = { id: id, type: type, value: String(value || ""), status: "queued", createdAt: new Date().toISOString() };
    props.setProperty(COMMAND_KEY, JSON.stringify(command));
    return command;
  } finally { lock.releaseLock(); }
}

function getConsoleData() {
  return {
    state: readJson_(STATE_KEY),
    result: readJson_(RESULT_KEY),
    command: readJson_(COMMAND_KEY)
  };
}

function poll_() {
  const lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    const props = PropertiesService.getScriptProperties();
    const command = readJson_(COMMAND_KEY);
    if (!command || command.status !== "queued") return json_({ ok: true, command: null });
    command.status = "delivered";
    command.deliveredAt = new Date().toISOString();
    props.setProperty(COMMAND_KEY, JSON.stringify(command));
    return json_({ ok: true, command: command });
  } finally { lock.releaseLock(); }
}

function authorized_(provided) {
  const expected = PropertiesService.getScriptProperties().getProperty(TOKEN_KEY);
  return !!expected && !!provided && constantTimeEquals_(String(provided), expected);
}
function constantTimeEquals_(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
function readJson_(key) {
  const raw = PropertiesService.getScriptProperties().getProperty(key);
  if (!raw) return null;
  try { return JSON.parse(raw); } catch (_) { return null; }
}
function json_(value) {
  return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON);
}
