#!/usr/bin/env python3
"""catalog.json (BUILDERS_CLUB oficial) x banco -> plan.json: o que falta para o Builders daqui ficar igual ao oficial.

SÓ LEITURA. Não escreve em banco nenhum; a aplicação do plano é um passo à parte (MCP do catálogo ou CMS).
Páginas são casadas por code_name dentro da subárvore da raiz do Builders (catalog_pages.id = 247, parent -2).
Ofertas são casadas por classname do mobi: sprite_id oficial -> furnidata.json (roomitemtypes p/ 's', wallitemtypes p/ 'i')
-> furnishings.item_name. Nunca remove nada: o que existe só aqui vai em "extra_in_prod" (informativo).

Uso: builders_plan.py catalog.json -o plan.json [--furnidata furnidata.json] [--root 247]
O banco é lido pelo cliente `mariadb` (host/usuário/senha em DB_HOST/DB_USER/MYSQL_PWD/DB_NAME; padrão = banco dev local).
"""
import argparse
import json
import os
import subprocess
import sys
from collections import Counter, defaultdict

# páginas oficiais que aqui já existem com outro code_name e outro modelo (um item por cor): substituir o conteúdo
# (prod: 248 bc_blocks_b = Bloco-a-Bloco, 249 bc_alphabet = Blocos Alfabeto)
REPLACE_PAGES = {"bc_blocks_recolorable": 248, "bc_alphabet_recolorable": 249}

DEFAULT_FURNIDATA ="/home/jomp16/Downloads/Habbo/swf.habbo.rwx.ovh/gamedata/furnidata.json"


def sql(query):
    cmd = ["mariadb", "-h", os.environ.get("DB_HOST", "127.0.0.1"), "-u", os.environ.get("DB_USER", "root"),
           os.environ.get("DB_NAME", "habbixed_r63b_v2"), "-N", "-B", "-e", query]
    env = dict(os.environ)
    env.setdefault("MYSQL_PWD", "habbo")
    out = subprocess.run(cmd, env=env, check=True, capture_output=True, text=True).stdout
    return [l.split("\t") for l in out.splitlines()]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("catalog")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--furnidata", default=DEFAULT_FURNIDATA)
    ap.add_argument("--root", type=int, default=247)
    a = ap.parse_args()

    fd = json.load(open(a.furnidata))
    floor = {x["id"]: x["classname"] for x in fd["roomitemtypes"]["furnitype"]}
    wall = {x["id"]: x["classname"] for x in fd["wallitemtypes"]["furnitype"]}
    furnishings = {r[0] for r in sql("SELECT item_name FROM furnishings")}

    prod_pages = sql(
        "WITH RECURSIVE t AS (SELECT id FROM catalog_pages WHERE id=%d UNION ALL SELECT p.id FROM catalog_pages p "
        "JOIN t ON p.parent_id=t.id) SELECT id,parent_id,code_name FROM catalog_pages WHERE id IN (SELECT id FROM t)" % a.root)
    by_code = defaultdict(list)
    for pid, par, code in prod_pages:
        by_code[code].append(int(pid))
    prod_items = defaultdict(list)
    for pid, name in sql(
            "WITH RECURSIVE t AS (SELECT id FROM catalog_pages WHERE id=%d UNION ALL SELECT p.id FROM catalog_pages p "
            "JOIN t ON p.parent_id=t.id) SELECT page_id,item_name FROM catalog_items WHERE page_id IN (SELECT id FROM t)" % a.root):
        prod_items[int(pid)].append(name)

    off = json.load(open(a.catalog))["catalogs"]["BUILDERS_CLUB"]["index"]
    plan = {"pages_to_create": [], "pages_with_missing_items": [], "notes": {}}
    unknown, multi, nonfurni, ambiguous = Counter(), [], Counter(), []

    def classnames(offer):
        """-> (classname|None, motivo)"""
        prods = offer["products"]
        if len(prods) != 1:
            return None, "pacote"
        p = prods[0]
        if p["type"] == "s":
            return floor.get(p["furni_sprite_id"]), "sprite sem furnidata"
        if p["type"] == "i":
            return wall.get(p["furni_sprite_id"]), "sprite sem furnidata"
        return None, "tipo " + p["type"]

    def visit(node, parent_code, order):
        code = node["name"]
        page = node.get("page")
        if code in REPLACE_PAGES and page is not None:
            # blocos coloridos: aqui eram um item por cor (bc_block_1*N); o oficial vende o mobi recolorível.
            # Os itens por cor NÃO são apagados (o MCP não apaga): vão para uma página oculta de arquivo.
            pid = REPLACE_PAGES[code]
            old_ids = [int(r[0]) for r in sql("SELECT id FROM catalog_items WHERE page_id=%d ORDER BY id" % pid)]
            want = []
            for o in page["offers"]:
                cn, _ = classnames(o)
                if cn and cn in furnishings:
                    want.append({"item_name": cn, "catalog_name": o["localization_id"], "offer_id": o["offer_id"]})
            plan.setdefault("replace_pages", []).append({
                "code_name": code, "prod_page_id": pid, "new_items": want, "archive_item_ids": old_ids,
                "official_offers": len(page["offers"]), "unmapped_offers": len(page["offers"]) - len(want)})
            return
        ids = by_code.get(code, [])
        if node["page_id"] != -1 and page is not None:
            if len(ids) > 1:
                ambiguous.append(code)
            if not ids:
                plan["pages_to_create"].append({
                    "code_name": code, "parent_code_name": parent_code, "order_num": order,
                    "name": node["caption"], "icon_image": node["icon"], "visible": node["visible"],
                    "page_layout": page["layout"],
                    "page_headline": (page["images"] + ["", "", ""])[0],
                    "page_teaser": (page["images"] + ["", "", ""])[1],
                    "page_special": (page["images"] + ["", "", ""])[2],
                    "page_text1": (page["texts"] + ["", "", ""])[0],
                    "page_text_details": (page["texts"] + ["", "", ""])[1],
                    "page_text_teaser": (page["texts"] + ["", "", ""])[2],
                    "official_offers": len(page["offers"]),
                })
            have = set(prod_items.get(ids[0], [])) if ids else set()
            want, skipped = [], Counter()
            for o in page["offers"]:
                cn, why = classnames(o)
                if cn is None:
                    skipped[why] += 1
                    if why == "sprite sem furnido".replace("furnido", "furnidata"):
                        unknown[o["products"][0]["furni_sprite_id"]] += 1
                    continue
                if cn not in furnishings:
                    nonfurni[cn] += 1
                    continue
                want.append({"item_name": cn, "catalog_name": o["localization_id"], "offer_id": o["offer_id"]})
            missing = [w for w in want if w["item_name"] not in have]
            seen, uniq = set(), []
            for w in missing:
                if w["item_name"] not in seen:
                    seen.add(w["item_name"]); uniq.append(w)
            extra = sorted(have - {w["item_name"] for w in want})
            entry = {"code_name": code, "prod_page_id": ids[0] if ids else None, "official_offers": len(page["offers"]),
                     "prod_items": len(have), "missing_items": uniq, "extra_in_prod": extra,
                     "skipped": dict(skipped)}
            if uniq or skipped or not ids:
                plan["pages_with_missing_items"].append(entry)
        elif node["page_id"] == -1 and node["children"] and parent_code and not ids:
            # categoria que o cliente só monta no índice (sem pacote de página): aqui precisa de uma página "category"
            plan["pages_to_create"].append({
                "code_name": code, "parent_code_name": parent_code, "order_num": order,
                "name": node["caption"], "icon_image": node["icon"], "visible": node["visible"],
                "page_layout": "category", "page_headline": "", "page_teaser": "", "page_special": "",
                "page_text1": "", "page_text_details": "", "page_text_teaser": "", "official_offers": 0,
            })
        for i, c in enumerate(node["children"]):
            visit(c, code, i + 1)

    visit(off, "", 0)
    plan["notes"] = {
        "sprites_sem_furnidata": dict(unknown),
        "classnames_fora_de_furnishings": dict(nonfurni),
        "codes_ambiguos_em_prod": ambiguous,
    }
    json.dump(plan, open(a.out, "w"), ensure_ascii=False, indent=1)

    new_items = sum(len(e["missing_items"]) for e in plan["pages_with_missing_items"])
    print("páginas a criar:", len(plan["pages_to_create"]), "| ofertas a criar (únicas por página):", new_items)
    print("páginas existentes com itens faltando:",
          sum(1 for e in plan["pages_with_missing_items"] if e["prod_page_id"] and e["missing_items"]))
    print("ofertas puladas (pacote/tipo/sem mapeamento):",
          sum(sum(e["skipped"].values()) for e in plan["pages_with_missing_items"]))
    print("classnames que não existem em furnishings:", len(nonfurni), "| sprites sem furnidata:", len(unknown))
    print("codes ambíguos em prod:", ambiguous)


if __name__ == "__main__":
    main()
