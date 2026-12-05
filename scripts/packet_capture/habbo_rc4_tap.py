"""mitmproxy addon: expõe a chave RC4 do cliente classic-js e grava os frames do WebSocket em ordem.

Uso:  mitmdump -s habbo_rc4_tap.py --set tap_out=/caminho/tap.jsonl
- O HabboAirLauncher.browser.js é reescrito em trânsito: o init() do RC4 passa a logar "RC4KEY <hex>" no console do
  navegador (contexto do iframe do cliente) e a guardar em window.__rc4keys. A chave NÃO vai para o tap.jsonl.
- tap.jsonl: uma linha por frame {"flow","dir":"c2s|s2c","hex"}, na ordem em que chegaram (c2s = cliente→servidor).
- Se a build mudar, NEEDLE deixa de casar e o addon avisa no log ("trecho encontrado 0x"): ajuste-o.
"""
import json
from mitmproxy import ctx

NEEDLE = "init(e){let t=e.toUint8Array(),r=e.length;for(this._re8a08428300ad7=0;"
HOOK = ('init(e){let t=e.toUint8Array(),r=e.length;'
        'try{let h=[...t].map(b=>b.toString(16).padStart(2,"0")).join("");'
        '(window.__rc4keys=window.__rc4keys||[]).push(h);console.log("RC4KEY",h)}catch(_){}'
        'for(this._re8a08428300ad7=0;')


def load(loader):
    loader.add_option("tap_out", str, "tap.jsonl", "arquivo de saída dos frames")


def response(flow):
    if flow.request.path.split("?")[0].endswith("HabboAirLauncher.browser.js"):
        text = flow.response.text
        n = text.count(NEEDLE)
        if n != 1:
            ctx.log.error(f"RC4 hook: trecho encontrado {n}x (esperado 1): a build mudou, ajuste NEEDLE")
            return
        flow.response.text = text.replace(NEEDLE, HOOK)
        for h in ("content-security-policy", "etag", "last-modified", "cache-control"):
            flow.response.headers.pop(h, None)
        flow.response.headers["cache-control"] = "no-store"
        ctx.log.info("RC4 hook injetado no launcher")


def websocket_message(flow):
    m = flow.websocket.messages[-1]
    with open(ctx.options.tap_out, "a") as f:
        f.write(json.dumps({"flow": flow.id, "dir": "c2s" if m.from_client else "s2c", "hex": m.content.hex()}) + "\n")
