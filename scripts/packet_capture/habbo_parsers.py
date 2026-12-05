"""Parsers (corpo sem header) do que sai do cliente web classic-js: índice e página de catálogo, conquistas.

Todos são ESTRITOS: lançam exceção se o corpo não fecha exatamente. É isso que permite usá-los também para
inferir o nome de um pacote pela forma (INFERRERS), já que o Sulek não tem os ids do classic-js.
"""
from habbo_wire import Reader

MAX_STR_SANE = 20000


# ---------------------------------------------------------------- índice do catálogo
def _index_node(r: Reader, depth=0):
    if depth > 12:
        raise ValueError("índice fundo demais")
    n = {
        "visible": r.bool(),
        "icon": r.int(),
        "page_id": r.int(),
        "name": r.string(),
        "caption": r.string(),
    }
    n["offer_ids"] = [r.int() for _ in range(r.count())]
    n["children"] = [_index_node(r, depth + 1) for _ in range(r.count())]
    return n


def parse_catalog_index(body: bytes):
    r = Reader(body)
    root = _index_node(r)
    new_additions = r.bool()
    catalog_type = r.string()
    if r.left():
        raise ValueError(f"índice com {r.left()} bytes de sobra")
    if not catalog_type or not catalog_type.replace("_", "").isalpha() or catalog_type != catalog_type.upper():
        raise ValueError("tipo de catálogo inválido")
    return {"catalog_type": catalog_type, "new_additions": new_additions, "root": root}


# ---------------------------------------------------------------- página do catálogo
def _product(r: Reader):
    # AS3 (_SafeStr_2270 / WIN63-202612020921): "b" lê só o badge; QUALQUER outro tipo lê como mobi
    t = r.string()
    if t == "b":
        return {"type": "b", "badge": r.string()}
    if not t or len(t) > 3 or not t.isalnum():
        raise ValueError(f"tipo de produto {t!r}")
    p = {"type": t, "furni_sprite_id": r.int(), "extra": r.string(), "amount": r.int(), "limited": r.bool()}
    if p["limited"]:
        p["limited_total"] = r.int()
        p["limited_left"] = r.int()
    return p


def _offer(r: Reader):
    o = {
        "offer_id": r.int(),
        "localization_id": r.string(),
        "rent": r.bool(),
        "price_credits": r.int(),
        "price_activity_points": r.int(),
        "activity_point_type": r.int(),
        "price_silver": r.int(),
        "giftable": r.bool(),
    }
    o["products"] = [_product(r) for _ in range(r.count(2000))]
    o["club_level"] = r.int()
    o["bundle_allowed"] = r.bool()
    o["unused_flag"] = r.bool()  # o AS3 lê (_SafeStr_5090) e nunca usa: sem getter
    o["preview_image"] = r.string()
    return o


def parse_catalog_page(body: bytes):
    r = Reader(body)
    page = {
        "page_id": r.int(),
        "catalog_type": r.string(),
        "layout": r.string(),
    }
    if not page["layout"] or len(page["layout"]) > 64:
        raise ValueError("layout inválido")
    page["images"] = [r.string() for _ in range(r.count(64))]
    page["texts"] = [r.string() for _ in range(r.count(64))]
    page["offers"] = [_offer(r) for _ in range(r.count(5000))]
    # depois das ofertas (CatalogPageResponse.kt do emulador): chosenOfferId, aceitar moeda de temporada como créditos
    page["chosen_offer_id"] = r.int()
    page["accept_season_currency_as_credits"] = r.bool()
    page["front_page_items"] = []
    if r.left():  # itens da página inicial (frontpage4 etc.): position, nome, imagem, tipo, destino, expiração
        for _ in range(r.count(500)):
            it = {"position": r.int(), "item_name": r.string(), "promo_image": r.string(), "type": r.int()}
            # AS3 (_SafeStr_2156): tipo 0 e 2 leem string, tipo 1 lê int, qualquer outro não lê nada
            # (o emulador escreve "" nesse caso, o que desalinharia o cliente)
            if it["type"] in (0, 2):
                it["target"] = r.string()
            elif it["type"] == 1:
                it["target"] = r.int()
            it["expiration"] = r.int()  # segundos; o cliente converte para ms + getTimer()
            page["front_page_items"].append(it)
    if r.left():
        raise ValueError(f"página com {r.left()} bytes de sobra")
    return page


# ---------------------------------------------------------------- conquistas
def _achievement_entry(r: Reader):
    # AchievementUser.serializeHabboResponse do emulador (layout AIR 2021+)
    return {
        "achievement_id": r.int(),
        "level": r.int(),
        "badge": r.string(),
        "score_at_start": r.int(),
        "score_limit": r.int(),
        "reward_points": r.int(),
        "reward_point_type": r.int(),
        "current_points": r.int(),
        "final_level": r.bool(),
        "category": r.string(),
        "sub_category": r.string(),
        "level_count": r.int(),
        "display_method": r.int(),
        "state": r.short(),
    }


def parse_achievement_progress(body: bytes):
    r = Reader(body)
    e = _achievement_entry(r)
    if r.left():
        raise ValueError(f"progresso com {r.left()} bytes de sobra")
    return e


def parse_achievement_list(body: bytes):
    r = Reader(body)
    entries = [_achievement_entry(r) for _ in range(r.count(5000))]
    default_category = r.string()
    if r.left():
        raise ValueError(f"lista de conquistas com {r.left()} bytes de sobra")
    return {"achievements": entries, "default_category": default_category}


def _ok(fn, min_len=8):
    def check(body: bytes) -> bool:
        if len(body) < min_len:
            return False
        try:
            fn(body)
            return True
        except Exception:
            return False
    return check


def _page_ok(body: bytes) -> bool:
    try:
        p = parse_catalog_page(body)
    except Exception:
        return False
    return p["catalog_type"].isupper() and p["catalog_type"].replace("_", "").isalpha()


# (nome, teste de forma) — só são usados para pacotes que o chain_db não nomeou
INFERRERS = [
    ("CATALOG_INDEX", _ok(parse_catalog_index, 20)),
    ("CATALOG_PAGE", _page_ok),
    ("ACHIEVEMENT_LIST", _ok(parse_achievement_list, 20)),
]
