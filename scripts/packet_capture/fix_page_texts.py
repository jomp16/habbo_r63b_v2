#!/usr/bin/env python3
"""catalog.json + {catalog: {code_name: [id_prod, layout_prod]}} -> plano do importador só com os CAMPOS DE TEXTO/IMAGEM.

Corrige páginas já gravadas com o mapeamento antigo (texts = text1, details, teaser para todo layout). Só entram
páginas cujo layout oficial = layout de produção E tem ordem própria em page_fields.py (pets*, guild_*, badge_display,
trophies, roomads, recycler*, frontpage...); as de layout padrão já estavam certas. Não toca em ofertas, layout, ordem
nem pai. O resultado vai para `POST /api/catalog/import` (dry_run primeiro).

Uso: fix_page_texts.py catalog.json ids.json -o plan.json [--apply]
  ids.json: {"NORMAL": {"pet_dog": [403, "pets"], ...}, "BUILDERS_CLUB": {"wired_variables_parent": [392, "pets2"]}}
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from page_fields import IMAGE_COLS, TEXT_COLS, layout_fields  # noqa: E402


def walk(n):
    yield n
    for c in n["children"]:
        yield from walk(c)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("catalog")
    ap.add_argument("ids")
    ap.add_argument("-o", "--out", required=True)
    ap.add_argument("--apply", action="store_true")
    a = ap.parse_args()

    cats = json.load(open(a.catalog))["catalogs"]
    ids = json.load(open(a.ids))
    pages, skipped = [], []
    for cat, mapping in ids.items():
        for n in walk(cats[cat]["index"]):
            code, page = n["name"], n.get("page")
            if code not in mapping or page is None:
                continue
            pid, prod_layout = mapping[code]
            lay = page["layout"]
            if lay != prod_layout:
                skipped.append((cat, code, pid, "layout oficial %s != produção %s" % (lay, prod_layout)))
                continue
            if lay not in TEXT_COLS and lay not in IMAGE_COLS:
                skipped.append((cat, code, pid, "layout %s usa a ordem padrão (já estava certo)" % lay))
                continue
            pages.append({"key": "%s:%s" % (cat, code), "id": pid, **layout_fields(page)})
    json.dump({"dry_run": not a.apply, "pages": pages}, open(a.out, "w"), ensure_ascii=False, indent=1)
    print("páginas a corrigir: %d | puladas: %d | dry_run=%s -> %s" % (len(pages), len(skipped), not a.apply, a.out))
    for s in skipped:
        print("  pulada:", *s)


if __name__ == "__main__":
    main()
