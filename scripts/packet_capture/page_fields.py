"""Posição -> coluna dos textos/imagens de uma página do catálogo oficial.

O oficial manda `images` e `texts` por POSIÇÃO e a posição depende do layout. As tabelas abaixo são o inverso do
`when (page.pageLayout)` de `CatalogPageResponse.resolveModernPresentation` (emulador): se aquele `when` mudar, mude
aqui. Layout que não está nas tabelas usa o padrão (images = headline, teaser, special; texts = text1, details, teaser).

Os scripts rodam com `python3 -I` (sem o diretório do script no sys.path): importe assim
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from page_fields import layout_fields
"""

T1, T2, TD, TT = "page_text1", "page_text2", "page_text_details", "page_text_teaser"
HL, TE, SP = "page_headline", "page_teaser", "page_special"
ALL_COLS = (HL, TE, SP, T1, T2, TD, TT)

TEXT_DEFAULT = [T1, TD, TT]
TEXT_COLS = {
    "frontpage": [T1, T2], "frontpage4": [T1, T2],
    "vip_buy": [], "marketplace_own_items": [], "marketplace": [], "empty": [],
    "builders_club_frontpage_normal": [T1], "builders_club_frontpage": [T1], "spaces_new": [T1],
    "recycler": [T1], "recycler_prizes": [T1],
    "pets": [T1, T2, TD, TT], "pets2": [T1, T2, TD, TT], "pets3": [T1, T2, TD, TT],
    "guild_frontpage": [T1, TD, T2], "guild_custom_furni": [T1, TD, T2],
    "badge_display": [T1, T2, TD], "recycler_info": [T1, T2, TD],
    "trophies": [T1, TD], "roomads": [T1, TD],
    "single_bundle": [T1, TD, TT, T2],
}

IMAGE_DEFAULT = [HL, TE, SP]
IMAGE_COLS = {
    **{k: [HL, TE] for k in ("frontpage", "frontpage4", "vip_buy", "pets", "pets2", "pets3", "guild_frontpage",
                             "badge_display", "recycler", "recycler_info", "roomads")},
    **{k: [HL] for k in ("spaces_new", "trophies", "recycler_prizes", "marketplace_own_items", "marketplace",
                         "guild_custom_furni")},
    **{k: [] for k in ("builders_club_frontpage_normal", "builders_club_frontpage", "empty")},
}


def layout_fields(page):
    """{coluna: valor} das 7 colunas de texto/imagem de uma página oficial (`page` do catalog.json).

    Todas as colunas saem (vazias quando o layout não usa): o importador/UPDATE só sobrescreve as presentes, e um valor
    antigo em coluna que o layout agora não usa ficaria órfão.
    """
    lay = page["layout"]
    out = {c: "" for c in ALL_COLS}
    for col, v in zip(IMAGE_COLS.get(lay, IMAGE_DEFAULT), page["images"]):
        out[col] = v
    for col, v in zip(TEXT_COLS.get(lay, TEXT_DEFAULT), page["texts"]):
        out[col] = v
    return out
