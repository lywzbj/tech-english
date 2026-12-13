#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从有道词典离线词库构建 youdao.db。

离线词库 *.db 不是 SQLite，而是有道自定义的紧凑二进制格式（逆向说明见
youdao/local_data/README.md）：

  1. 全文件逐字节 XOR 0xFF 后得到明文；
  2. 9 字节文件头：u32 magic=0、u8 flag、u32 未知字段；
  3. 词条索引：[u8 词长][词头 UTF-8][u32 LE 定义偏移]，按词头排序；
  4. 定义区：[u16 LE = 0xFFFF - 记录总长][u8 pair 长度][pair][chunk...]，
     chunk = [u8 长度][UTF-8 内容]，偏移相对定义区起点。

脚本会逐条校验索引偏移、记录长度与 chunk 边界，并容忍源词库中少量在
UTF-8 字符中间被截断的释义（丢弃末尾不完整的字节，不产生替换字符）。

导入时同步提取两类衍生信息：
  - 词性：释义段首的 n./adj./vt. 等标记。词级集合存 words.pos（逗号分隔，
    固定顺序，如 "adj,n"），单个义项的词性存 senses.pos；
  - 方括号标签：释义中的 [计]/[数]/[口]/[美俚] 等领域与语域标签，
    词级集合存 words.domains（逗号分隔，按出现顺序，如 "计,数"）。

用法：
  python3 scripts/build-youdao-db.py                    # 英文库 -> backend/data/youdao.db
  python3 scripts/build-youdao-db.py --direction en2ch  # 只要英译中
  python3 scripts/build-youdao-db.py -i youdao/local_data/database/dictde.db -o /tmp/dictde.db

注意：词库内容版权归网易有道所有，仅供个人学习研究，请勿再分发或商用。
输出位于 .gitignore 忽略的 backend/data 目录中，不会被提交。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sqlite3
import struct
import sys
from datetime import datetime, timezone
from pathlib import Path

XOR_TABLE = bytes(i ^ 0xFF for i in range(256))
HEADER_SIZE = 9
MAX_WORD_BYTES = 100
NUM_TAG_RE = re.compile(r"^\[\d+\]")
WORD_WS_RE = re.compile(r"[\s\u00a0\u200b]+")
SCHEMA_VERSION = 2

# 释义段首的词性白名单（词级集合按该顺序拼接）。排除 etc./Mr./sth. 等非词性标记。
POS_ORDER = ("n", "v", "vt", "vi", "adj", "adv", "prep", "conj", "pron",
             "art", "num", "int", "aux", "abbr", "pref", "suff", "symb", "comb", "vbl")
# 长标记放在 alternation 前面，避免 "v" 抢占 "vt."。
POS_HEAD_RE = re.compile(
    r"^(vt|vi|vbl|adj|adv|abbr|prep|pron|num|pref|int|aux|comb|suff|symb|conj|art|n|v)\.")
# 方括号短标签：领域（[计][数]）、语域（[口][美俚]）等，1-6 个汉字。
DOMAIN_TAG_RE = re.compile(r"\[([\u4e00-\u9fff]{1,6})\]")

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_INPUT = REPO_ROOT / "youdao" / "local_data" / "database" / "dicten.db"
DEFAULT_OUTPUT = REPO_ROOT / "backend" / "data" / "youdao.db"

# 词库文件名 -> 语言代码，仅用于 words.language 列。
DICT_LANGUAGE = {
    "dicten": "en",
    "dictde": "de",
    "dictes": "es",
    "dictfr": "fr",
    "dictit": "it",
    "dictja": "ja",
    "dictko": "ko",
    "dictpt": "pt",
    "dictru": "ru",
}

WORD_INSERT = (
    "INSERT INTO words(id, word, word_lower, direction, language, "
    "phonetic_uk, phonetic_us, phonetics_json, definition, pos, domains, "
    "phonetic_count, sense_count, source_file) "
    "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
)
SENSE_INSERT = "INSERT INTO senses(word_id, sense_index, text, pos) VALUES (?,?,?,?)"


class DictionaryFormatError(ValueError):
    """词库结构与逆向格式不符。"""


def read_decoded(path: Path) -> tuple[bytes, str]:
    raw = path.read_bytes()
    if len(raw) < HEADER_SIZE:
        raise DictionaryFormatError(f"{path}: 文件过小，不是有效的词库")
    return raw.translate(XOR_TABLE), hashlib.sha256(raw).hexdigest()


def parse_index(data: bytes) -> tuple[list[tuple[bytes, int]], int]:
    """返回 ([(词头 bytes, 定义偏移)], 定义区起始偏移)。"""
    magic, _flag = struct.unpack_from("<IB", data, 0)
    if magic != 0:
        raise DictionaryFormatError("magic 不是 0，不是有道离线词库")
    pos = HEADER_SIZE
    entries: list[tuple[bytes, int]] = []
    prev_off = -1
    while pos < len(data):
        word_len = data[pos]
        if word_len == 0 or word_len > MAX_WORD_BYTES:
            break
        if pos + 1 + word_len + 4 > len(data):
            raise DictionaryFormatError("词条索引被截断")
        word = data[pos + 1:pos + 1 + word_len]
        off = struct.unpack_from("<I", data, pos + 1 + word_len)[0]
        if off < prev_off:
            raise DictionaryFormatError("索引偏移非递增")
        entries.append((word, off))
        prev_off = off
        pos += 1 + word_len + 4
    if not entries:
        raise DictionaryFormatError("没有解析到任何词条")
    if entries[0][1] != 0:
        raise DictionaryFormatError("首条定义的偏移不是 0")
    return entries, pos


def parse_record(data: bytes, defs_start: int, offset: int) -> tuple[str, list[str], int, int]:
    """解析一条定义记录，返回 (pair, chunks, 记录总长, 被截断的 chunk 数)。"""
    p = defs_start + offset
    if p + 3 > len(data):
        raise DictionaryFormatError(f"定义偏移越界: {offset}")
    total_len = 0xFFFF - struct.unpack_from("<H", data, p)[0]
    pair_len = data[p + 2]
    if total_len < 3 + pair_len:
        raise DictionaryFormatError(f"记录长度不合法: offset={offset}, total={total_len}")
    end = p + total_len
    if end > len(data):
        raise DictionaryFormatError(f"记录越界: offset={offset}")
    pair = data[p + 3:p + 3 + pair_len].decode("ascii", "replace")
    chunks: list[str] = []
    truncated = 0
    q = p + 3 + pair_len
    while q < end:
        n = data[q]
        if q + 1 + n > end:
            raise DictionaryFormatError(f"chunk 长度越过记录边界: offset={offset}")
        raw = data[q + 1:q + 1 + n]
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError as exc:
            # 源词库有极少数释义按字节数截断，末尾停留在 UTF-8 字符中间。
            # 只容忍这种情况，其他非法编码直接报错。
            if exc.reason == "unexpected end of data" and exc.end == len(raw):
                text = raw[:exc.start].decode("utf-8")
                truncated += 1
            else:
                raise DictionaryFormatError(
                    f"chunk 不是合法 UTF-8: offset={offset}, chunk={len(chunks)}"
                ) from exc
        chunks.append(text)
        q += 1 + n
    if q != end:
        raise DictionaryFormatError(f"chunk 总长与记录长度不一致: offset={offset}")
    return pair, chunks, total_len, truncated


def clean_word(text: str) -> str:
    return WORD_WS_RE.sub(" ", text).strip()


def clean_phonetic(text: str) -> str:
    return text.replace("\u200b", "").strip()


def split_chunks(chunks: list[str]) -> tuple[list[str], list[str]]:
    """拆出音标与释义；音标只可能出现在首个 chunk，形如 [3]/英音/美音/。"""
    phonetics: list[str] = []
    senses: list[str] = []
    for idx, chunk in enumerate(chunks):
        body = NUM_TAG_RE.sub("", chunk, count=1)
        if idx == 0 and body.startswith("/"):
            inner = body.strip("/").strip()
            parts = [clean_phonetic(p) for p in inner.split("/") if p.strip()]
            if parts:
                phonetics = parts
            elif inner:
                # 极少数词条首个 chunk 是 "/xx/ 释义" 的混合形式。
                senses.append(inner)
        elif chunk.strip():
            senses.append(chunk.strip())
    return phonetics, senses


def sense_pos(text: str) -> str:
    """单个释义段段首的词性标记，如「adj. 幸福的」返回 adj；无标记返回空串。"""
    m = POS_HEAD_RE.match(text)
    return m.group(1) if m else ""


def word_pos(sense_pos_list: list[str]) -> str:
    """词级词性集合：全部义项的词性去重，按 POS_ORDER 固定顺序逗号连接。"""
    found = set(sense_pos_list)
    return ",".join(pos for pos in POS_ORDER if pos in found)


def word_domains(senses: list[str]) -> str:
    """词级方括号标签集合：全部释义中的 [计]/[口] 等标签按首次出现顺序去重。"""
    seen: dict[str, None] = {}
    for sense in senses:
        for tag in DOMAIN_TAG_RE.findall(sense):
            seen.setdefault(tag)
    return ",".join(seen)


def check_layout(data: bytes, defs_start: int, layouts: list[tuple[int, int]], name: str) -> bool:
    """校验定义区无重叠，并报告是否连续覆盖到文件末尾。"""
    ordered = sorted(layouts)
    covered = 0
    prev_end = 0
    for off, total_len in ordered:
        if off < prev_end:
            raise DictionaryFormatError(f"{name}: 定义记录重叠，offset={off}")
        covered += total_len
        prev_end = off + total_len
    expected = len(data) - defs_start
    if covered != expected or prev_end != expected:
        print(
            f"警告: {name} 定义区未完全连续（覆盖 {covered} / {expected} 字节），"
            "可能仍有可解析数据",
            file=sys.stderr,
        )
        return False
    return True


def create_schema(con: sqlite3.Connection) -> None:
    con.executescript(
        """
        PRAGMA journal_mode=OFF;
        PRAGMA synchronous=OFF;
        PRAGMA temp_store=MEMORY;
        PRAGMA foreign_keys=OFF;

        CREATE TABLE meta (
            key   TEXT PRIMARY KEY,
            value TEXT NOT NULL
        );

        CREATE TABLE words (
            id             INTEGER PRIMARY KEY,
            word           TEXT NOT NULL,
            word_lower     TEXT NOT NULL,
            direction      TEXT NOT NULL,
            language       TEXT NOT NULL,
            phonetic_uk    TEXT NOT NULL DEFAULT '',
            phonetic_us    TEXT NOT NULL DEFAULT '',
            phonetics_json TEXT NOT NULL DEFAULT '[]',
            definition     TEXT NOT NULL DEFAULT '',
            pos            TEXT NOT NULL DEFAULT '',
            domains        TEXT NOT NULL DEFAULT '',
            phonetic_count INTEGER NOT NULL DEFAULT 0,
            sense_count    INTEGER NOT NULL DEFAULT 0,
            source_file    TEXT NOT NULL
        );

        CREATE TABLE senses (
            word_id     INTEGER NOT NULL REFERENCES words(id) ON DELETE CASCADE,
            sense_index INTEGER NOT NULL,
            text        TEXT NOT NULL,
            pos         TEXT NOT NULL DEFAULT '',
            PRIMARY KEY (word_id, sense_index)
        ) WITHOUT ROWID;
        """
    )


def build_database(inputs: list[Path], out_path: Path, directions: set[str] | None) -> dict:
    sources: list[dict] = []
    entries_total = 0
    senses_total = 0
    truncated_total = 0
    direction_counts: dict[str, int] = {}
    pos_word_total = 0
    domain_word_total = 0
    pos_counts: dict[str, int] = {}

    out_path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = out_path.with_name(f".{out_path.name}.{os.getpid()}.tmp")
    if tmp_path.exists():
        tmp_path.unlink()

    con = sqlite3.connect(tmp_path)
    next_id = 1
    words_buf: list[tuple] = []
    senses_buf: list[tuple] = []

    def flush() -> None:
        if not words_buf:
            return
        con.executemany(WORD_INSERT, words_buf)
        con.executemany(SENSE_INSERT, senses_buf)
        words_buf.clear()
        senses_buf.clear()

    try:
        create_schema(con)

        for src in inputs:
            data, sha256 = read_decoded(src)
            entries, defs_start = parse_index(data)
            stem = src.stem.lower()
            language = DICT_LANGUAGE.get(stem) or (
                stem[4:] if stem.startswith("dict") else stem
            ) or "unknown"
            layouts: list[tuple[int, int]] = []
            included = 0
            file_truncated = 0
            per_direction: dict[str, int] = {}

            for raw_word, off in entries:
                pair, chunks, total_len, truncated = parse_record(data, defs_start, off)
                layouts.append((off, total_len))
                file_truncated += truncated
                truncated_total += truncated
                if directions and pair not in directions:
                    continue

                try:
                    word = clean_word(raw_word.decode("utf-8"))
                except UnicodeDecodeError as exc:
                    raise DictionaryFormatError(f"词头不是合法 UTF-8: offset={off}") from exc
                phonetics, senses = split_chunks(chunks)
                definition = " | ".join(senses)
                sense_pos_list = [sense_pos(s) for s in senses]
                pos = word_pos(sense_pos_list)
                domains = word_domains(senses)
                if pos:
                    pos_word_total += 1
                    for p in set(sense_pos_list):
                        pos_counts[p] = pos_counts.get(p, 0) + 1
                if domains:
                    domain_word_total += 1
                word_id = next_id
                next_id += 1
                included += 1
                entries_total += 1
                senses_total += len(senses)
                per_direction[pair] = per_direction.get(pair, 0) + 1
                direction_counts[pair] = direction_counts.get(pair, 0) + 1

                words_buf.append((
                    word_id,
                    word,
                    word.lower(),
                    pair,
                    language,
                    phonetics[0] if len(phonetics) > 0 else "",
                    phonetics[1] if len(phonetics) > 1 else "",
                    json.dumps(phonetics, ensure_ascii=False, separators=(",", ":")),
                    definition,
                    pos,
                    domains,
                    len(phonetics),
                    len(senses),
                    src.name,
                ))
                for sense_index, (sense, sense_pos_text) in enumerate(zip(senses, sense_pos_list)):
                    senses_buf.append((word_id, sense_index, sense, sense_pos_text))

                if len(words_buf) >= 2000:
                    flush()

            contiguous = check_layout(data, defs_start, layouts, src.name)
            sources.append({
                "file": src.name,
                "sha256": sha256,
                "bytes": len(data),
                "entries": len(entries),
                "included": included,
                "directions": per_direction,
                "truncated_chunks": file_truncated,
                "definitions_contiguous": contiguous,
            })

        flush()
        if entries_total == 0:
            raise RuntimeError("没有导出任何词条，请检查 --direction 参数")
        con.executescript(
            """
            CREATE INDEX idx_words_word ON words(word);
            CREATE INDEX idx_words_word_lower ON words(word_lower);
            CREATE INDEX idx_words_direction ON words(direction);
            CREATE INDEX idx_words_pos ON words(pos);
            """
        )

        meta = {
            "schema_version": str(SCHEMA_VERSION),
            "builder": "scripts/build-youdao-db.py",
            "built_at_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "sources": json.dumps(sources, ensure_ascii=False),
            "entry_count": str(entries_total),
            "sense_count": str(senses_total),
            "truncated_chunks": str(truncated_total),
            "pos_words": str(pos_word_total),
            "domain_words": str(domain_word_total),
            "pos_distribution": json.dumps(pos_counts, ensure_ascii=False, sort_keys=True),
        }
        for pair, count in sorted(direction_counts.items()):
            meta[f"direction.{pair}"] = str(count)
        con.executemany("INSERT INTO meta(key, value) VALUES (?,?)", meta.items())

        con.execute(f"PRAGMA user_version = {SCHEMA_VERSION}")
        con.commit()
        con.execute("VACUUM")
        con.commit()

        integrity = con.execute("PRAGMA integrity_check").fetchone()[0]
        if integrity != "ok":
            raise RuntimeError(f"SQLite integrity_check 失败: {integrity}")
        con.execute("PRAGMA foreign_keys=ON")
        fk_errors = con.execute("PRAGMA foreign_key_check").fetchall()
        if fk_errors:
            raise RuntimeError(f"外键校验失败: {fk_errors[:5]}")
        con.close()

        os.replace(tmp_path, out_path)
    except BaseException:
        try:
            con.close()
        except sqlite3.ProgrammingError:
            pass
        tmp_path.unlink(missing_ok=True)
        raise

    return {
        "entries": entries_total,
        "senses": senses_total,
        "truncated": truncated_total,
        "directions": direction_counts,
        "pos_words": pos_word_total,
        "domain_words": domain_word_total,
        "size": out_path.stat().st_size,
    }


def main() -> int:
    ap = argparse.ArgumentParser(
        description="把有道离线词库 (*.db) 解析为 SQLite 数据库",
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    ap.add_argument(
        "-i", "--input", dest="inputs", action="append", metavar="PATH",
        help="离线词库路径，可重复指定；默认使用英文库 dicten.db",
    )
    ap.add_argument(
        "-o", "--out", default=str(DEFAULT_OUTPUT), metavar="PATH",
        help=f"输出 SQLite 路径（默认 {DEFAULT_OUTPUT.relative_to(REPO_ROOT)}）",
    )
    ap.add_argument(
        "--direction", action="append", metavar="PAIR",
        help="只导出指定方向，如 en2ch；可重复，默认导出全部方向",
    )
    args = ap.parse_args()

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")

    inputs = [Path(p) for p in args.inputs] if args.inputs else [DEFAULT_INPUT]
    for p in inputs:
        if not p.is_file():
            print(f"找不到词库文件: {p}", file=sys.stderr)
            return 1
    directions = set(args.direction) if args.direction else None

    try:
        result = build_database(inputs, Path(args.out), directions)
    except (DictionaryFormatError, RuntimeError, OSError, sqlite3.Error) as exc:
        print(f"错误: {exc}", file=sys.stderr)
        return 1

    dirs = " / ".join(f"{k} {v:,}" for k, v in sorted(result["directions"].items()))
    print(f"解析 {len(inputs)} 个词库：{result['entries']:,} 词条（{dirs}），"
          f"{result['senses']:,} 条释义")
    print(f"词性解析：{result['pos_words']:,} 词条带词性，"
          f"{result['domain_words']:,} 词条带领域/语域标签")
    if result["truncated"]:
        print(f"注意：{result['truncated']} 条释义在源文件中被截断，已保留可解码部分")
    print(f"已生成 {args.out}（{result['size'] / 1024 / 1024:.1f} MiB）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
