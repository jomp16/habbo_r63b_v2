#!/usr/bin/env python3
"""catalog.json (NORMAL oficial) -> mascotes_plan.json: a aba Mascotes (pets_new) exatamente como a Sulek manda.

SÓ LEITURA. Cada página oficial vira uma operação: atualizar uma página de produção (PROD_MAP) ou criar uma nova, com
todos os campos (nome, code_name, ícone, layout, imagens, textos, visível) e as ofertas oficiais (mobi pelo furnidata,
catalog_name = localization_id, preço oficial). Páginas ocultas no índice oficial (sem pacote de página capturado) só
são escondidas e renomeadas. Ofertas com 2+ produtos viram pacote (deal).

Uso: mascotes_plan.py catalog.json -o mascotes_plan.json [--furnidata furnidata.json]
"""
import argparse
import json
import sys

DEFAULT_FURNIDATA = "/home/jomp16/Downloads/Habbo/swf.habbo.rwx.ovh/gamedata/furnidata.json"

# code_name oficial -> id da página que já existe em produção (a ser atualizada). Os códigos de produção são outros
# (pet_croco, pet_bear, pet_pig...) e o emulador não depende de nenhum deles.
PROD_MAP = {
    "pets_new": 4, "pets_info": 402, "pets_pet_equipment": 442, "babypets_all": 437, "monster_plants_info": 439,
    "pet_dog": 403, "pet_cat": 405, "pet_crocodile": 406, "pet_terrier": 407, "pet_polar_bear": 408, "pet_boar": 409,
    "pet_lion": 410, "pet_rhino": 411, "pet_spider": 412, "pet_turtle": 413, "pet_dragon": 416, "pet_monkey": 417,
    "pet_horse": 418, "pet_frog": 415, "monster_plant_seeds": 440, "monster_plant_potions": 436,
    # equipamentos: reaproveita as 4 páginas antigas (421 Água e Brinquedos, 420 Comida, 419 Acessórios p/ Cavalos, 422 Camas)
    "pet_accessories": 420, "baby_pet_accessories": 421, "horse_saddle": 419, "horse_dyes": 422,
    # ocultas no oficial (sem página capturada): só renomear + esconder
    "pet_chick": 414, "bunny": 443, "pet_bunnyblack": 444, "pet_bunnybrown": 445, "pet_bunnypink": 446,
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("catalog")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--furnidata", default=DEFAULT_FURNIDATA)
    a = ap.parse_args()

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

    top = find(root, "pets_new")
    ops, hide_only, unknown, bundles = [], [], [], []

    def cn(prod):
        return (floor if prod["type"] == "s" else wall).get(prod["furni_sprite_id"]) if prod["type"] in ("s", "i") else None

    def offer_entry(o, page_code):
        prods = o["products"]
        names = [cn(p) for p in prods]
        if len(prods) != 1 or None in names:
            bundles.append({"page": page_code, "localization": o["localization_id"], "products": names,
                            "amounts": [p["amount"] for p in prods], "credits": o["price_credits"]})
            return {"bundle": True, "catalog_name": o["localization_id"], "products": names,
                    "amounts": [p["amount"] for p in prods], "cost_credits": o["price_credits"],
                    "price_points": o["price_activity_points"], "point_type": o["activity_point_type"]}
        e = {"item_name": names[0]}
        if o["localization_id"] != names[0]:
            e["catalog_name"] = o["localization_id"]
        if prods[0]["amount"] != 1:
            e["amount"] = prods[0]["amount"]
        if o["price_credits"]:
            e["cost_credits"] = o["price_credits"]
        if o["price_activity_points"]:
            e["price_points"] = o["price_activity_points"]
            e["point_type"] = o["activity_point_type"]
        if o["club_level"]:
            e["club_only"] = True
        return e

    def visit(n, parent_code, order):
        code, page = n["name"], n.get("page")
        entry = {"code_name": code, "parent_code_name": parent_code, "order": order, "name": n["caption"],
                 "icon_image": n["icon"], "visible": n["visible"], "prod_id": PROD_MAP.get(code)}
        if page is not None:
            img = page["images"] + ["", "", ""]
            txt = page["texts"] + ["", "", ""]
            entry.update({
                "page_layout": page["layout"], "page_headline": img[0], "page_teaser": img[1], "page_special": img[2],
                "page_text1": txt[0], "page_text_details": txt[1], "page_text_teaser": txt[2],
                "offers": [offer_entry(o, code) for o in page["offers"]],
            })
            ops.append(entry)
        elif n["page_id"] == -1 and n["children"]:  # categoria só do índice
            entry.update({"page_layout": "category", "offers": []})
            ops.append(entry)
        elif not n["visible"]:
            hide_only.append(entry)
        for i, c in enumerate(n["children"]):
            visit(c, code, i + 1)

    visit(top, "", 1)

    all_names = {e["item_name"] for op in ops for e in op["offers"] if "item_name" in e}
    for op in ops:
        for e in op["offers"]:
            for nm in ([e["item_name"]] if "item_name" in e else e["products"]):
                if nm is None:
                    unknown.append((op["code_name"], e))
    plan = {"pages": ops, "hide_only": hide_only, "bundles": bundles, "unknown_products": unknown}
    json.dump(plan, open(a.out, "w"), ensure_ascii=False, indent=1)
    print("páginas:", len(ops), "| a criar:", sum(1 for o in ops if o["prod_id"] is None),
          "| atualizar:", sum(1 for o in ops if o["prod_id"]), "| ocultas só renomear:", len(hide_only))
    print("ofertas:", sum(len(o["offers"]) for o in ops), "| pacotes:", len(bundles), "| produtos sem mapeamento:", len(unknown))
    for o in ops:
        print(f'  {o["code_name"]:24} id={o["prod_id"]}  {o.get("page_layout",""):16} ofertas={len(o["offers"])}  "{o["name"]}"')


if __name__ == "__main__":
    main()
