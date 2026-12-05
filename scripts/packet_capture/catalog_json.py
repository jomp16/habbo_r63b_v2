#!/usr/bin/env python3
"""packets.jsonl -> catalog.json: índice de cada catálogo (NORMAL, BUILDERS_CLUB) com as páginas penduradas nos nós.

Usa os pacotes servidor→cliente CATALOG_INDEX e CATALOG_PAGE (nomeados pelo chain_db ou pela estrutura).
Cada nó do índice ganha "page" quando a página foi capturada. Se a mesma página chegou mais de uma vez, vale a última.
Páginas capturadas que não estão no índice vão em "orphan_pages".

Uso: catalog_json.py packets.jsonl -o catalog.json
"""
import argparse
import json
import os
import sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from habbo_parsers import parse_catalog_index, parse_catalog_page
from habbo_wire import read_jsonl


def walk(node, pages, seen):
    node["has_page"] = False
    pid = node["page_id"]
    if pid in pages:
        node["page"] = pages[pid]
        node["has_page"] = True
        seen.add(pid)
    for c in node["children"]:
        walk(c, pages, seen)


def count(node):
    n, w = 1, int(node["has_page"])
    for c in node["children"]:
        a, b = count(c)
        n, w = n + a, w + b
    return n, w


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("packets")
    ap.add_argument("-o", "--out", required=True)
    a = ap.parse_args()

    indexes, pages, dup, bad = {}, {}, Counter(), 0
    for r in read_jsonl(a.packets):
        if r["dir"] != "in" or r["name"] not in ("CATALOG_INDEX", "CATALOG_PAGE"):
            continue
        body = bytes.fromhex(r["hex"])
        try:
            if r["name"] == "CATALOG_INDEX":
                ix = parse_catalog_index(body)
                indexes[ix["catalog_type"]] = ix
            else:
                p = parse_catalog_page(body)
                key = (p["catalog_type"], p["page_id"])
                dup[key] += 1
                pages.setdefault(p["catalog_type"], {})[p["page_id"]] = p
        except Exception as e:
            bad += 1
            print(f"pacote seq={r['seq']} id={r['id']} não fechou: {e}", file=sys.stderr)

    out = {"catalogs": {}}
    for ctype in sorted(set(indexes) | set(pages)):
        ix = indexes.get(ctype)
        pg = pages.get(ctype, {})
        seen = set()
        entry = {}
        if ix:
            walk(ix["root"], pg, seen)
            total, with_page = count(ix["root"])
            entry["new_additions"] = ix["new_additions"]
            entry["index"] = ix["root"]
            entry["stats"] = {"index_nodes": total, "nodes_with_page": with_page}
        else:
            entry["stats"] = {"index_nodes": 0, "nodes_with_page": 0}
        orphans = {str(k): v for k, v in pg.items() if k not in seen}
        entry["orphan_pages"] = orphans
        entry["stats"].update(pages_captured=len(pg), orphan_pages=len(orphans))
        out["catalogs"][ctype] = entry
        print(ctype, entry["stats"])
    out["stats"] = {"packets_that_failed": bad, "pages_received_twice_or_more": sum(1 for v in dup.values() if v > 1)}
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)
    print(f"-> {a.out}")


if __name__ == "__main__":
    main()
