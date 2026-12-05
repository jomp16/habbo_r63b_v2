"""Leitura do fio do Habbo (big-endian, strings com prefixo u16) e utilitários de stream.

Perspectiva do cliente, como no Sulek/Flash: "out" = cliente→servidor, "in" = servidor→cliente.
"""
import json
import struct


class Reader:
    def __init__(self, data: bytes, pos: int = 0):
        self.d = data
        self.p = pos

    def left(self) -> int:
        return len(self.d) - self.p

    def take(self, n: int) -> bytes:
        if n < 0 or self.p + n > len(self.d):
            raise EOFError(f"faltam {n} bytes em {self.p}/{len(self.d)}")
        b = self.d[self.p:self.p + n]
        self.p += n
        return b

    def byte(self) -> int:
        return self.take(1)[0]

    def bool(self) -> bool:
        return self.byte() != 0

    def short(self) -> int:
        return struct.unpack(">H", self.take(2))[0]

    def int(self) -> int:
        return struct.unpack(">i", self.take(4))[0]

    def string(self) -> str:
        n = self.short()
        return self.take(n).decode("utf-8")

    def count(self, limit: int = 100000) -> int:
        n = self.int()
        if n < 0 or n > limit:
            raise ValueError(f"contagem absurda {n}")
        return n


def split_packets(stream: bytes):
    """Corta um fluxo em pacotes [u32 tamanho][u16 header][corpo]. Devolve (pacotes, sobra)."""
    out = []
    o = 0
    while o + 4 <= len(stream):
        n = struct.unpack(">I", stream[o:o + 4])[0]
        if n < 2 or n > 8_000_000 or o + 4 + n > len(stream):
            break
        out.append(stream[o + 4:o + 4 + n])
        o += 4 + n
    return out, stream[o:]


def read_jsonl(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                yield json.loads(line)


def write_jsonl(path, rows):
    with open(path, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")


class RC4:
    def __init__(self, key: bytes):
        s = list(range(256))
        j = 0
        for i in range(256):
            j = (j + s[i] + key[i % len(key)]) % 256
            s[i], s[j] = s[j], s[i]
        self.s, self.i, self.j = s, 0, 0

    def process(self, data: bytes) -> bytes:
        s, i, j = self.s, self.i, self.j
        out = bytearray(len(data))
        for n, b in enumerate(data):
            i = (i + 1) & 255
            j = (j + s[i]) & 255
            s[i], s[j] = s[j], s[i]
            out[n] = b ^ s[(s[i] + s[j]) & 255]
        self.i, self.j = i, j
        return bytes(out)
