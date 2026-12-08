const HTML = (room) => `<!doctype html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>LiveCap - ${room}</title>
<style>
:root{color-scheme:dark}
*{box-sizing:border-box}
body{margin:0;background:#080d18;color:#e8f1ff;font:16px/1.5 system-ui,-apple-system,sans-serif}
.wrap{max-width:900px;margin:0 auto;padding:24px 18px 60px}
header{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:22px}
h1{font-size:20px;margin:0;letter-spacing:-.02em}
.badge{display:inline-flex;align-items:center;gap:7px;background:#152036;border:1px solid #26334d;border-radius:999px;padding:6px 12px;font-size:12px;color:#9fb4d4}
.dot{width:8px;height:8px;border-radius:50%;background:#ff5470;box-shadow:0 0 12px #ff5470}
.card{background:linear-gradient(160deg,#151e31,#0e1626);border:1px solid #26334d;border-radius:18px;padding:22px;min-height:55vh;overflow:auto}
#log{white-space:pre-wrap;font-size:clamp(20px,3.2vw,30px);line-height:1.45;letter-spacing:-.01em}
.partial{color:#7f96b8;font-style:italic}
.time{font-size:12px;color:#6d84a6;margin-top:18px}
</style></head><body><div class="wrap">
<header><h1>LiveCap - ${room}</h1><span class="badge"><span class="dot"></span> LIVE CAPTIONS</span></header>
<div class="card"><div id="log">Waiting for captions...</div><div class="time" id="time"></div></div>
</div><script>
const log=document.getElementById('log'), time=document.getElementById('time');
let seen=false;
function add(text,final,ts){
  if(!seen){log.textContent='';seen=true;}
  const line=document.createElement('div');
  line.textContent=text;
  log.appendChild(line);
  log.scrollTop=log.scrollHeight;
  if(final) time.textContent='Last update: '+new Date(ts).toLocaleString();
}
fetch('transcript').then(r=>r.json()).then(d=>{
  if(d.text && d.text.length){log.textContent=d.text;seen=true;log.scrollTop=log.scrollHeight;}
}).catch(()=>{});
const es=new EventSource('/r/${room}/events');
es.onmessage=e=>{try{const o=JSON.parse(e.data);if((o.kind==='final'||o.kind==='test')&&o.final)add(o.text,true,o.ts);}catch(_){}};
</script></body></html>`;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json", "access-control-allow-origin": "*" },
  });
}

async function roomKeys(env, prefix, limit) {
  const list = await env.CAPTIONS.list({ prefix, limit });
  return list.keys.map((k) => k.name).sort();
}

/* Keep a tidy, de-duplicated transcript alongside the raw event chain. */
function mergeTranscript(current, next) {
  const tidy = (s) => String(s || '').replace(/\s+/g, ' ').replace(/[.?!。？！…]+$/, '').trim();
  const lines = current ? current.split('\n').filter(Boolean).map(tidy) : [];
  const text = tidy(next);
  if (!text) return current || '';
  if (!lines.length) return text;
  const last = lines[lines.length - 1];
  const a = last.toLowerCase(), b = text.toLowerCase();
  if (b.startsWith(a)) { lines[lines.length - 1] = text; return lines.join('\n'); }
  if (a.startsWith(b)) return current;
  for (let n = Math.min(a.length, b.length); n > 0; n--) {
    if (a.slice(a.length - n) === b.slice(0, n)) {
      lines[lines.length - 1] = last + text.slice(n);
      return lines.join('\n');
    }
  }
  lines.push(text);
  return lines.join('\n');
}

/* Follow the linked list of events backwards from the head key. cacheTtl:0 keeps
   the live stream fresh instead of serving a cached KV list. */
async function walk(env, startKey, untilKey, limit) {
  const out = [];
  let key = startKey;
  while (key && key !== untilKey && out.length < limit) {
    const value = await env.CAPTIONS.get(key);
    if (!value) break;
    out.push(value);
    let event;
    try { event = JSON.parse(value); } catch (_) { break; }
    key = event.prev || null;
  }
  return out.reverse();
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const parts = url.pathname.split("/").filter(Boolean);
    if (parts[0] === "r" && parts.length >= 2) {
      const room = parts[1];
      const rest = parts.slice(2).join("/");
      const next = new URL(request.url);
      next.pathname = "/r/" + encodeURIComponent(room) + (rest ? "/" + rest : "");
      return handleRoom(request, env, next, room);
    }
    if (url.pathname === "/" || url.pathname === "") {
      return Response.redirect(new URL("/r/live", url).toString(), 302);
    }
    return json({ service: "LiveCap relay", hint: "Open /r/<room> to watch captions" });
  },
};

async function handleRoom(request, env, url, room) {
  const path = url.pathname;
  const prefix = "room:" + room + ":";

  if (path.endsWith("/publish")) {
    if (request.method !== "POST") return json({ error: "POST required" }, 405);
    if (!env.PUBLISH_TOKEN || request.headers.get("X-LiveCap-Token") !== env.PUBLISH_TOKEN) {
      return json({ error: "unauthorized" }, 401);
    }
    let body;
    try { body = await request.json(); } catch (_) { return json({ error: "invalid json" }, 400); }
    const event = {
      ts: String(body.ts || new Date().toISOString()).slice(0, 40),
      kind: String(body.kind || "final").slice(0, 32),
      text: String(body.text || "").slice(0, 4000),
      final: !!body.final,
    };
    const headKey = prefix + "head";
    const head = await env.CAPTIONS.get(headKey);
    const previous = head ? (JSON.parse(head).key || null) : null;
    const key = prefix + String(Date.now()).padStart(16, "0") + "-" + Math.random().toString(36).slice(2, 8);
    await env.CAPTIONS.put(key, JSON.stringify({ ...event, prev: previous }));
    await env.CAPTIONS.put(headKey, JSON.stringify({ key: key }));
    return json({ ok: true, room: room, key: key });
  }

  if (path.endsWith("/asr")) {
    if (request.method !== "POST") return json({ error: "POST required" }, 405);
    if (!env.PUBLISH_TOKEN || request.headers.get("X-LiveCap-Token") !== env.PUBLISH_TOKEN) {
      return json({ error: "unauthorized" }, 401);
    }
    let body;
    try { body = await request.json(); } catch (_) { return json({ error: "invalid json" }, 400); }
    if (!body.audio) return json({ error: "audio required" }, 400);
    try {
      const input = {
        audio: String(body.audio),
        task: "transcribe",
        vad_filter: true,
        condition_on_previous_text: false,
      };
      if (body.language) input.language = String(body.language).slice(0, 20);
      if (body.initial_prompt) input.initial_prompt = String(body.initial_prompt).slice(0, 500);
      const out = await env.AI.run("@cf/openai/whisper-large-v3-turbo", input);
      const text = out && (out.text || (out.transcription_info && out.transcription_info.text)) || "";
      return json({ text: String(text), room: room });
    } catch (e) {
      return json({ error: "ASR failed: " + (e && e.message ? e.message : String(e)) }, 502);
    }
  }

  if (path.endsWith("/events")) {
    let interval;
    let last = null;
    const headKey = prefix + "head";
    const stream = new ReadableStream({
      async start(controller) {
        try {
          const head = await env.CAPTIONS.get(headKey);
          last = head ? JSON.parse(head).key : null;
          // The viewer loads the tidy transcript separately; only live events go here.
          controller.enqueue(": connected\n\n");
        } catch (e) {
          controller.enqueue(": replay unavailable\n\n");
        }
        interval = setInterval(async () => {
          try {
            const head = await env.CAPTIONS.get(headKey);
            const key = head ? JSON.parse(head).key : null;
            if (key && key !== last) {
              const fresh = await walk(env, key, last, 100);
              for (const value of fresh) controller.enqueue("data: " + value + "\n\n");
              last = key;
            }
          } catch (_) {}
        }, 400);
      },
      cancel() { if (interval) clearInterval(interval); },
    });
    return new Response(stream, {
      headers: {
        "content-type": "text/event-stream; charset=utf-8",
        "cache-control": "no-cache",
        "access-control-allow-origin": "*",
        "connection": "keep-alive",
      },
    });
  }

  if (path.endsWith("/transcript")) {
    const head = await env.CAPTIONS.get(prefix + "head");
    const records = await walk(env, head ? JSON.parse(head).key : null, null, 500);
    let tidy = "";
    for (const record of records) {
      try {
        const e = JSON.parse(record);
        if (e.final && (e.kind === "final" || e.kind === "test")) tidy = mergeTranscript(tidy, e.text);
      } catch (_) {}
    }
    return json({ room: room, text: tidy });
  }

  if (path.endsWith("/latest")) {
    const head = await env.CAPTIONS.get(prefix + "head");
    const records = await walk(env, head ? JSON.parse(head).key : null, null, 50);
    return json({ room: room, events: records.map((r) => JSON.parse(r)) });
  }

  return new Response(HTML(room.replace(/[<>&"]/g, "")), {
    headers: { "content-type": "text/html; charset=utf-8", "access-control-allow-origin": "*" },
  });
}
