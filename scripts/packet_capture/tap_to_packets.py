#!/usr/bin/env python3
"""decrypted.jsonl -> packets.jsonl, um pacote por linha: {flow, seq, dir, id, name, name_src, size, hex}.

dir (perspectiva do cliente, como no Sulek): "out" = cliente→servidor, "in" = servidor→cliente.
hex = corpo do pacote SEM o prefixo de tamanho e SEM o header de 2 bytes.

Nomes: o Sulek não tem JSON do classic-js (os ids são embaralhados por build), então vêm de inferência:
  1. chain_db.json do headers-work/classic-js (casamento estrutural JS↔AIR, nomes do Sulek/emulador) — name_src "chain";
  2. forma do corpo (habbo_parsers.INFERRERS: página de catálogo, índice, lista de conquistas…) — name_src "structure";
  3. sem nome: name = null.

Uso: tap_to_packets.py decrypted.jsonl -o packets.jsonl [--chain chain_db.json]
"""
import argparse
import json
import os
import struct
import sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from habbo_parsers import INFERRERS
from habbo_wire import read_jsonl, split_packets, write_jsonl

DEFAULT_CHAIN = "/mnt/DADOS/Downloads/Habbo/headers-work/classic-js/out/chain_db.json"


def load_names(path):
    table = {"in": {}, "out": {}}
    if not os.path.exists(path):
        print(f"aviso: {path} não existe — só inferência por estrutura", file=sys.stderr)
        return table
    for x in json.load(open(path)):
        if x.get("status") != "ok" or x.get("js_header") is None:
            continue
        # emulador "incoming" = cliente→servidor = "out"; "outgoing" = servidor→cliente = "in"
        d = "out" if x["emu_dir"] == "incoming" else "in"
        table[d].setdefault(x["js_header"], []).append(x["name"])
    return table


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("decrypted")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--chain", default=DEFAULT_CHAIN)
    a = ap.parse_args()

    names = load_names(a.chain)
    flows = {}
    for r in read_jsonl(a.decrypted):
        flows.setdefault(r["flow"], []).append(r)

    out = []
    stats = Counter()
    for flow, rows in flows.items():
        for d_in, d_out in (("s2c", "in"), ("c2s", "out")):
            sel = [r for r in rows if r["dir"] == d_in]
            if d_out == "out" and not any(r.get("dec") for r in sel) and len(sel) > 3:
                stats["flow_sem_decifrar"] += 1
                continue  # c2s cifrado e sem chave: bytes inúteis
            stream = b"".join(bytes.fromhex(r["hex"]) for r in sel)
            # c2s sem chave só tem os frames em claro do handshake; o que não fecha vira sobra
            pk, rem = split_packets(stream)
            if rem:
                stats[f"sobra_{d_out}"] += len(rem)
            for seq, p in enumerate(pk):
                hid = struct.unpack(">H", p[:2])[0]
                body = p[2:]
                cand = names[d_out].get(hid, [])
                name, src = (cand[0], "chain") if cand else (None, None)
                if len(cand) > 1:
                    stats["ids_ambiguos"] += 1
                if name is None and d_out == "in":
                    for nm, fn in INFERRERS:
                        if fn(body):
                            name, src = nm, "structure"
                            break
                out.append({"flow": flow[:8], "seq": seq, "dir": d_out, "id": hid, "name": name,
                            "name_src": src, "size": len(body), "hex": body.hex()})
                stats[f"{d_out}_{src or 'sem_nome'}"] += 1
    write_jsonl(a.out, out)
    print(dict(stats))
    unnamed = Counter((r["dir"], r["id"]) for r in out if r["name"] is None)
    if unnamed:
        print("sem nome (dir,id)×n:", unnamed.most_common(15))
    print(f"{len(out)} pacotes -> {a.out}")


if __name__ == "__main__":
    main()
