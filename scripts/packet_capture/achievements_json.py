#!/usr/bin/env python3
"""packets.jsonl -> achievements.json: conquistas do Habbo agrupadas por achievement_id.

Fontes: ACHIEVEMENT_LIST (uma entrada por grupo, no nível que o jogador está tentando) e ACHIEVEMENT_PROGRESS
(uma entrada, outro nível do mesmo grupo). A lista só traz UM nível por grupo, então "levels" só tem os níveis que
passaram pelo fio na captura: para a tabela completa de níveis é preciso ver o progresso subindo.

Por padrão o progresso do jogador que fez a captura (current_points, final_level, state) é omitido;
--with-user-progress o inclui.

Uso: achievements_json.py packets.jsonl -o achievements.json [--with-user-progress]
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from habbo_parsers import parse_achievement_list, parse_achievement_progress
from habbo_wire import read_jsonl

USER_FIELDS = ("current_points", "final_level", "state")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("packets")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--with-user-progress", action="store_true")
    a = ap.parse_args()

    entries, default_category, bad = [], "", 0
    for r in read_jsonl(a.packets):
        if r["dir"] != "in" or r["name"] not in ("ACHIEVEMENT_LIST", "ACHIEVEMENT_PROGRESS"):
            continue
        body = bytes.fromhex(r["hex"])
        try:
            if r["name"] == "ACHIEVEMENT_LIST":
                lst = parse_achievement_list(body)
                entries += lst["achievements"]
                default_category = lst["default_category"] or default_category
            else:
                entries.append(parse_achievement_progress(body))
        except Exception as e:
            bad += 1
            print(f"pacote seq={r['seq']} {r['name']} não fechou: {e}", file=sys.stderr)

    groups = {}
    for e in entries:
        g = groups.setdefault(e["achievement_id"], {
            "achievement_id": e["achievement_id"],
            "category": e["category"],
            "sub_category": e["sub_category"],
            "level_count": e["level_count"],
            "display_method": e["display_method"],
            "levels": {},
        })
        # o badge vem como <GRUPO><nível> quando o grupo tem vários níveis (ACH_Login4); o nome do grupo é o prefixo
        lv = {k: v for k, v in e.items()
              if k not in ("achievement_id", "category", "sub_category", "level_count", "display_method")}
        if not a.with_user_progress:
            for k in USER_FIELDS:
                lv.pop(k, None)
        g["levels"][str(e["level"])] = lv

    result = {"default_category": default_category,
              "groups": [groups[k] for k in sorted(groups)]}
    result["stats"] = {"groups": len(groups), "level_entries": sum(len(g["levels"]) for g in groups.values()),
                       "packets_that_failed": bad}
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=1)
    print(result["stats"], f"-> {a.out}")


if __name__ == "__main__":
    main()
