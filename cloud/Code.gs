/**
 * NEXORA Cloud Relay — Google Apps Script
 * Set Script Property NEXORA_TOKEN to a long random secret before deployment.
 */
const TOKEN_KEY="NEXORA_TOKEN", COMMAND_KEY="NEXORA_PENDING_COMMAND", STATE_KEY="NEXORA_LATEST_STATE", RESULT_KEY="NEXORA_LATEST_RESULT", SEQ_KEY="NEXORA_SEQUENCE";
const COMMAND_LEASE_MS = 30000;

function doGet(e) {
  const p=(e&&e.parameter)||{};
  if(p.view==="dashboard") return HtmlService.createHtmlOutputFromFile("Dashboard").setTitle("NEXORA Cloud Console").addMetaTag("viewport","width=device-width, initial-scale=1");
  if(!authorized_(p.token)) return json_({ok:false,error:"unauthorized"});
  if(p.action==="poll") return poll_();
  if(p.action==="state") return json_({ok:true,state:readJson_(STATE_KEY),result:readJson_(RESULT_KEY)});
  if(p.action==="health") return json_({ok:true,service:"NEXORA Cloud Relay",time:new Date().toISOString()});
  return json_({ok:false,error:"unknown_action"});
}
function doPost(e) {
  let b; try { b=JSON.parse((e&&e.postData&&e.postData.contents)||"{}"); } catch(_){ return json_({ok:false,error:"invalid_json"}); }
  if(!authorized_(b.token)) return json_({ok:false,error:"unauthorized"});
  const props=PropertiesService.getScriptProperties();
  if(b.action==="state") {
    props.setProperty(STATE_KEY,JSON.stringify({device:String(b.device||"android"),packageName:String(b.packageName||""),text:String(b.text||"").slice(0,16000),updatedAt:new Date().toISOString()}));
    return json_({ok:true});
  }
  if(b.action==="result") {
    const result={id:String(b.id||""),ok:!!b.ok,message:String(b.message||"").slice(0,1000),updatedAt:new Date().toISOString()};
    props.setProperty(RESULT_KEY,JSON.stringify(result));
    const cmd=readJson_(COMMAND_KEY);
    if(cmd && cmd.id===result.id) { cmd.status="complete"; cmd.completedAt=result.updatedAt; props.setProperty(COMMAND_KEY,JSON.stringify(cmd)); }
    return json_({ok:true});
  }
  return json_({ok:false,error:"unknown_action"});
}
function queueCommand(token,type,value) {
  if(!authorized_(token)) throw new Error("Unauthorized. Enter the device pairing token.");
  const allowed=["open_url","click_text","type_text","scroll","back","inspect"];
  if(allowed.indexOf(type)<0) throw new Error("Unsupported command.");
  const lock=LockService.getScriptLock(); lock.waitLock(5000);
  try {
    const props=PropertiesService.getScriptProperties(), pending=readJson_(COMMAND_KEY);
    if(pending && (pending.status==="queued" || (pending.status==="delivered" && !leaseExpired_(pending)))) throw new Error("Previous command has not completed.");
    const id=String(Number(props.getProperty(SEQ_KEY)||"0")+1); props.setProperty(SEQ_KEY,id);
    const cmd={id:id,type:type,value:String(value||""),status:"queued",createdAt:new Date().toISOString()};
    props.setProperty(COMMAND_KEY,JSON.stringify(cmd)); return cmd;
  } finally { lock.releaseLock(); }
}
function getConsoleData(token) {
  if(!authorized_(token)) throw new Error("Unauthorized. Enter the device pairing token.");
  return {state:readJson_(STATE_KEY),result:readJson_(RESULT_KEY),command:readJson_(COMMAND_KEY)};
}
function poll_() {
  const lock=LockService.getScriptLock(); lock.waitLock(5000);
  try {
    const props=PropertiesService.getScriptProperties(), cmd=readJson_(COMMAND_KEY);
    if(!cmd) return json_({ok:true,command:null});
    if(cmd.status==="delivered" && !leaseExpired_(cmd)) return json_({ok:true,command:null});
    if(cmd.status!=="queued" && cmd.status!=="delivered") return json_({ok:true,command:null});
    // A delivered command whose acknowledgement was lost can be retried after its lease.
    cmd.status="delivered";
    cmd.deliveredAt=new Date().toISOString();
    cmd.attempts=(Number(cmd.attempts)||0)+1;
    props.setProperty(COMMAND_KEY,JSON.stringify(cmd));
    return json_({ok:true,command:cmd});
  } finally { lock.releaseLock(); }
}
function leaseExpired_(cmd) {
  const deliveredAt=Date.parse(String(cmd.deliveredAt||""));
  return !Number.isFinite(deliveredAt) || (Date.now()-deliveredAt)>=COMMAND_LEASE_MS;
}
function authorized_(given) {
  const expected=PropertiesService.getScriptProperties().getProperty(TOKEN_KEY);
  return !!expected && !!given && constantTimeEquals_(String(given),expected);
}
function constantTimeEquals_(a,b) {
  if(a.length!==b.length) return false; let d=0;
  for(let i=0;i<a.length;i++) d|=a.charCodeAt(i)^b.charCodeAt(i);
  return d===0;
}
function readJson_(key) { const s=PropertiesService.getScriptProperties().getProperty(key); if(!s)return null; try{return JSON.parse(s);}catch(_){return null;} }
function json_(v) { return ContentService.createTextOutput(JSON.stringify(v)).setMimeType(ContentService.MimeType.JSON); }
