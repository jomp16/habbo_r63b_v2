#!/usr/bin/env python3
"""Decifra o stream cliente→servidor de um tap.jsonl (RC4) e grava um novo jsonl.

Uso: rc4_decrypt.py tap.jsonl --key HEX [--key HEX ...] [--key-file arq] -o decrypted.jsonl

Para cada conexão (flow) tenta cada chave e cada ponto de início da cifra (os primeiros frames do cliente
são o handshake em claro). Vale o par cujo resultado fecha como pacotes [tamanho][header][corpo] sem sobra.
O servidor→cliente já vem em claro e é copiado como está. Conexão sem chave que sirva é copiada sem alteração.
Cada linha decifrada recebe "dec": true.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from habbo_wire import RC4, read_jsonl, split_packets, write_jsonl

MAX_SKIP = 12


def valid(stream: bytes) -> bool:
    pk, rem = split_packets(stream)
    return len(pk) >= 3 and not rem


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("tap")
    ap.add_argument("--key", action="append", default=[], help="chave RC4 em hex (repetível)")
    ap.add_argument("--key-file", action="append", default=[], help="arquivo com uma chave hex por linha")
    ap.add_argument("-o", "--out", required=True)
    a = ap.parse_args()

    keys = list(a.key)
    for kf in a.key_file:
        keys += [l.strip() for l in open(kf) if l.strip() and not l.startswith("#")]
    keys = [bytes.fromhex(k) for k in keys]
    if not keys:
        sys.exit("informe ao menos uma chave (--key / --key-file)")

    rows = list(read_jsonl(a.tap))
    flows = {}
    for idx, r in enumerate(rows):
        flows.setdefault(r["flow"], []).append(idx)

    plan = {}  # índice da linha -> bytes decifrados
    for flow, idxs in flows.items():
        c2s = [i for i in idxs if rows[i]["dir"] == "c2s"]
        chosen = None
        for key in keys:
            for skip in range(0, min(MAX_SKIP, len(c2s))):
                frames = [bytes.fromhex(rows[i]["hex"]) for i in c2s[skip:]]
                if not frames:
                    continue
                rc4 = RC4(key)
                plain = [rc4.process(f) for f in frames]
                if valid(b"".join(plain)):
                    chosen = (key, skip, c2s[skip:], plain)
                    break
            if chosen:
                break
        if chosen:
            key, skip, sel, plain = chosen
            for i, p in zip(sel, plain):
                plan[i] = p
            print(f"flow {flow[:8]}: chave {key.hex()[:12]}… a partir do frame c2s #{skip} ({len(sel)} frames)")
        else:
            print(f"flow {flow[:8]}: nenhuma chave serve ({len(c2s)} frames c2s) — copiado sem decifrar")

    out = []
    for idx, r in enumerate(rows):
        r = dict(r)
        if idx in plan:
            r["hex"] = plan[idx].hex()
            r["dec"] = True
        out.append(r)
    write_jsonl(a.out, out)
    print(f"{len(out)} linhas -> {a.out}")


if __name__ == "__main__":
    main()
