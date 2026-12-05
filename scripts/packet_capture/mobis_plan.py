#!/usr/bin/env python3
"""catalog.json (NORMAL oficial) -> mobis_import.json: a aba Mobis (nó `furni`) no formato do importador do CMS
(`POST /api/catalog/import`, ver backend/catalog_import.go).

SÓ LEITURA: gera o plano e um resumo; quem grava é o CMS (rode antes com "dry_run": true).

- Cada nó oficial com página vira uma entrada com TODOS os campos (nome, code_name, ícone, layout, imagens, textos) e
  as ofertas oficiais (mobi pelo furnidata, preço oficial; silver ignorado). Nó sem página mas com filhos vira
  categoria (layout `category`). Nó oculto sem página (visible=false) é ignorado: o emulador recusa páginas ocultas.
- PROD_MAP liga o code_name oficial ao id de produção (atualiza/move); o que não está lá é criado.
- Ofertas com 2+ produtos (pacotes) NÃO entram: o importador não cria `catalog_deals`; saem em `bundles` do resumo.
- Páginas de produção fora do plano (ex.: 10 Decoração, 35 Habbo Rollers) ficam como estão: nunca são apagadas aqui.
- `replace_items` só com --replace (padrão: não apaga ofertas que o oficial não tem; pode ser pessoal do usuário).

ATENÇÃO: o plano NÃO é idempotente sem --ids. Páginas fora de PROD_MAP não têm `id` e o importador as CRIA de novo a
cada execução (já duplicou 88 páginas uma vez). Depois da primeira gravação, passe sempre --ids e rode antes o dry_run.

Uso: mobis_plan.py catalog.json -o mobis_import.json [--furnidata f.json] [--ids ids.json] [--replace] [--apply]
  --apply grava "dry_run": false (padrão do arquivo gerado é true).
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from page_fields import layout_fields  # noqa: E402

DEFAULT_FURNIDATA = "/home/jomp16/Downloads/Habbo/swf.habbo.rwx.ovh/gamedata/furnidata.json"

# code_name oficial -> id da página em produção (conferido por db_query em 2026-12-04).
PROD_MAP = {
    "furni": 2, "credit_exchange": 7, "2020_bydesign": 79, "2020_bytype": 78, "2020_byenvironment": 14,
    "gaming": 71, "wired2": 37, "ecotron_transform": 43, "roombuild": 9, "guild_frontpage": 68,
    "set_anna": 12, "set_pixelnew": 64, "set_bath": 65, "set_picnic": 66, "set_cubie": 13,
    "set_extras": 30, "set_dimmer": 15, "badge_display": 16, "set_teleports2": 36,
    "gaming_furni": 72, "set_rollers": 73, "hhe24gates": 74, "gameset_battle_banzai": 75,
    "gameset_football": 76, "gameset_snowboard": 77,
    "wired_triggers": 38, "wired_effects": 39, "wired_conditions": 69, "wired_selectors": 70,
    "ecotron_info": 44, "ecotron_rewards": 45,
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("catalog")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--furnidata", default=DEFAULT_FURNIDATA)
    ap.add_argument("--ids", help="JSON {code_name: id} das páginas que JÁ existem em produção (SELECT code_name, id "
                                  "da subárvore de id=2): sem isso o plano recria as páginas que não estão em PROD_MAP")
    ap.add_argument("--root", default="furni", help="code_name do nó oficial da aba (furni = Mobis, clothing = Roupas)")
    ap.add_argument("--replace", action="store_true")
    ap.add_argument("--apply", action="store_true")
    a = ap.parse_args()

    if a.ids:
        PROD_MAP.update(json.load(open(a.ids)))
    fd = json.load(open(a.furnidata))
    floor = {x["id"]: x["classname"] for x in fd["roomitemtypes"]["furnitype"]}
    wall = {x["id"]: x["classname"] for x in fd["wallitemtypes"]["furnitype"]}
    root = json.load(open(a.catalog))["catalogs"]["NORMAL"]["index"]

    def find(n, code):
        if n["name"] == code:
            return n
        for k in n["children"]:
            r = find(k, code)
            if r:
                return r
        return None

    def classname(p):
        if p["type"] == "s":
            return floor.get(p["furni_sprite_id"])
        if p["type"] == "i":
            return wall.get(p["furni_sprite_id"])
        if p["type"] == "e":  # efeito de avatar: furnishing `avatar_effect<id>` (V49), sem furnidata
            return "avatar_effect%d" % p["furni_sprite_id"]
        return None

    pages, bundles, unmapped, hidden_skipped = [], [], [], []

    def offer(o, code):
        prods = o["products"]
        names = [classname(p) for p in prods]
        if len(prods) != 1 or names[0] is None:  # sem produto, pacote ou tipo sem classname (e/b/h...)
            bundles.append({"page": code, "localization": o["localization_id"], "products": names,
                            "amounts": [p.get("amount") for p in prods], "types": [p["type"] for p in prods],
                            "credits": o["price_credits"]})
            return None
        pts = max(0, o["price_activity_points"])  # o oficial manda -1 (sem moeda alternativa) em alguns mobis
        return {"item_name": names[0], "catalog_name": o["localization_id"] or names[0],
                "amount": prods[0]["amount"] or 1, "cost_credits": o["price_credits"],
                "price_points": pts, "point_type": o["activity_point_type"] if pts else 0,
                "club_only": bool(o["club_level"])}

    def visit(n, parent_code, order):
        code, page = n["name"], n.get("page")
        if page is None and not n["children"] and not n["visible"]:
            hidden_skipped.append(code)
            return
        e = {"key": code, "name": n["caption"].strip(), "code_name": code, "icon_image": n["icon"],
             "visible": n["visible"], "order_num": order}
        if code in PROD_MAP:
            e["id"] = PROD_MAP[code]
        if parent_code:
            e["parent"] = parent_code
        if code == a.root:  # raiz já existe: só garante o id (sem mexer em nome/layout/ícone)
            if code not in PROD_MAP:
                sys.exit("a raiz %r não tem id em produção: passe --ids com {%r: id}" % (code, code))
            e = {"key": code, "id": PROD_MAP[code]}
        elif page is not None:
            e["page_layout"] = page["layout"]
            e.update(layout_fields(page))  # a posição dos textos/imagens depende do layout (ver page_fields.py)
            items = [x for x in (offer(o, code) for o in page["offers"]) if x]
            e["items"] = items
            if a.replace:
                e["replace_items"] = True
        else:
            e["page_layout"] = "category"
        pages.append(e)
        for i, c in enumerate(n["children"]):
            visit(c, code, i + 1)

    top = find(root, a.root)
    if top is None:
        sys.exit("nó oficial %r não existe em NORMAL" % a.root)
    visit(top, "", 1)

    plan = {"dry_run": not a.apply, "skip_unknown": True, "pages": pages}
    json.dump(plan, open(a.out, "w"), ensure_ascii=False, indent=1)
    upd = sum(1 for p in pages if "id" in p)
    offers = sum(len(p.get("items", [])) for p in pages)
    print(f"páginas: {len(pages)} | atualizar/mover: {upd} | criar: {len(pages) - upd}")
    print(f"ofertas (mobis simples): {offers} | pacotes fora do plano: {len(bundles)} | ocultas ignoradas: {hidden_skipped}")
    print(f"dry_run={plan['dry_run']} replace_items={a.replace} -> {a.out}")
    for p in pages:
        print(f'  {p["key"]:42} id={p.get("id", "novo"):>5} {p.get("page_layout", ""):22} ofertas={len(p.get("items", []))}')
    if bundles:
        print("pacotes:", json.dumps(bundles[:10], ensure_ascii=False))


if __name__ == "__main__":
    main()
