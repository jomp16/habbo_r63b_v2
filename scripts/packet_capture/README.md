# packet_capture — captura e decodificação do cliente web oficial (classic-js)

Captura o tráfego do cliente web oficial da Sulake (`classic-js`, AS3 do AIR compilado para JS) e converte em JSON de
catálogo e de conquistas. Perspectiva do cliente, como no Sulek: `out` = cliente→servidor, `in` = servidor→cliente.

O servidor→cliente vem em claro (só TLS). O cliente→servidor é RC4; a chave sai do `init()` do RC4 no navegador.

## Scripts

| Script | Função |
|---|---|
| `habbo_rc4_tap.py` | addon do mitmproxy: reescreve o launcher para expor a chave RC4 e grava os frames do WebSocket |
| `rc4_decrypt.py` | `tap.jsonl` + chave -> jsonl com o cliente→servidor decifrado |
| `tap_to_packets.py` | jsonl decifrado -> `packets.jsonl` (`dir`, `id`, `name`, `name_src`, `hex`) |
| `catalog_json.py` | `packets.jsonl` -> `catalog.json` (NORMAL e BUILDERS_CLUB, páginas penduradas no índice) |
| `achievements_json.py` | `packets.jsonl` -> `achievements.json` |
| `builders_plan.py` | `catalog.json` + banco -> `plan.json`: o que falta no Builders daqui para ficar igual ao oficial (só leitura) |
| `mascotes_plan.py` | `catalog.json` -> `plan.json` da aba Mascotes (páginas, textos, layouts, ofertas, pacotes; só leitura) |
| `habbo_wire.py`, `habbo_parsers.py` | leitura do fio e parsers (conferidos com o AS3 WIN63-202612020921) |

Só `python3` (stdlib) e, para capturar, `mitmproxy`. Rode os scripts com `python3 -I` (cada um já põe a própria pasta no
`sys.path`).

## 1. Capturar

```
mitmdump -s scripts/packet_capture/habbo_rc4_tap.py --set tap_out=$HOME/tap.jsonl
```

1. Use um **perfil separado do Firefox** (o SSO e os cookies passam pelo proxy e ficam no `tap.jsonl`).
   Proxy HTTP/HTTPS em `127.0.0.1:8080` e o CA do mitmproxy (`http://mitm.it` ou `~/.mitmproxy/mitmproxy-ca-cert.pem`).
2. **Desligue o cache** (DevTools -> Network -> "Disable cache"), senão o launcher vem do cache e não é reescrito.
   O log do mitmproxy mostra `RC4 hook injetado no launcher`; se mostrar `trecho encontrado 0x`, a build mudou e é preciso
   ajustar `NEEDLE`.
3. Abra o hotel, faça login e navegue (abra as páginas do catálogo que quiser capturar: só entra o que passar pelo fio).
4. A chave aparece no console do navegador como `RC4KEY <hex>`, no contexto do iframe do cliente (ou digite
   `window.__rc4keys` em cada contexto). **Cada login tem uma chave nova**: copie antes de fechar a aba.

O `tap.jsonl` é anexado a cada execução (várias conexões no mesmo arquivo, separadas pelo campo `flow`).

## 2. Decifrar e converter

```
D=PACKET_INFOS/classic_capture   # qualquer pasta
S=scripts/packet_capture
echo <chave hex> > $D/rc4_key.txt                     # uma chave por linha; pode ter várias
python3 -I $S/rc4_decrypt.py   $D/tap.jsonl --key-file $D/rc4_key.txt -o $D/decrypted.jsonl
python3 -I $S/tap_to_packets.py $D/decrypted.jsonl -o $D/packets.jsonl
python3 -I $S/catalog_json.py   $D/packets.jsonl -o $D/catalog.json
python3 -I $S/achievements_json.py $D/packets.jsonl -o $D/achievements.json   # --with-user-progress inclui o progresso de quem capturou
```

- `rc4_decrypt.py` testa cada chave em cada conexão e em cada ponto de início da cifra (os primeiros frames do cliente
  são o handshake em claro). Conexão sem chave que sirva é copiada sem alteração e fica de fora do `packets.jsonl` no
  sentido `out`.
- `tap_to_packets.py` usa `--chain` (padrão `/mnt/DADOS/Downloads/Habbo/headers-work/classic-js/out/chain_db.json`) para
  os nomes; os pacotes que o chain não conhece e que têm a forma de índice/página/conquistas recebem o nome por estrutura
  (`name_src: structure`). O resto fica `name: null`.

## Limites

- O catálogo só tem as páginas que passaram pelo fio. Páginas ocultas (`visible: false` no índice) não aparecem na
  árvore do cliente e não dá para abri-las clicando.
- A lista de conquistas traz um nível por grupo (o que o jogador está tentando); os demais níveis só aparecem quando
  o progresso sobe.
- Os ids de header do classic-js mudam a cada build da Sulake: refaça o `chain_db.json`
  (`headers-work/classic-js/tools/run_all.sh`) quando a build mudar.
- Nunca commite `tap.jsonl`/`decrypted.jsonl` (SSO e cookies). `PACKET_INFOS/` já é ignorado pelo git.
