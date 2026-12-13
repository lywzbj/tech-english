#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""《中学英语专练百分百·初中英语语法专练》EPUB → 试卷模块导入。

一章 = 一份 exam_paper（17 份）；章内每个练习块（专项训练N / 综合训练 / 真题自测）
是一组题：块标题与指令行写进每题 prompt，做题时像翻书一样有上下文。

- MCQ 答案存选项全文（判分走 normalize 全文比对）；
- 填空/改写答案来自书末参考答案区；判断题 T/F → TRUE_FALSE；
- 多空改写题保留一题多空、答案按书给形式整体比对；
- 讲解小节（i. / ii. / ⅹ. 头）夹在练习块之间，块边界 = 下一块锚或下一讲解头。

题入统一题库（domain=EXAM，V11/V12 口径）。书内容有版权：仅限个人学习研究，
不入 git（题目文本不进仓库，本脚本只提交解析逻辑）。

用法:
  python3 -I scripts/import-grammar-epub.py <book.epub> <sqlite_db> <user_id> [draft]
  draft 模式只解析打印统计 + 落 /tmp 草稿，不写库。

重复执行安全：按 question_key 前缀 epub- 幂等 —— 重跑前会先清掉旧导入再重插
（学习进度仅对未做过的卷受影响；做过的卷建议不要重复导入）。
"""
import json
import re
import sqlite3
import sys
import zipfile
from html import unescape
from pathlib import Path

DRILL = re.compile(r'^专项训练(\d+)$')
COMP = re.compile(r'^综合训练$')
REAL = re.compile(r'^真题自测$')
# 讲解小节头：小罗马数字 + 中文（'ii. 可数名词' ASCII 或 'ⅹ. 疑问代词' Unicode）。
# 'Ⅰ. 用所给单词…' 这类块内子节是大罗马数字，不在此列。
LECTURE_HEAD = re.compile(r'^[ivxⅰⅱⅲⅳⅴⅵⅶⅷⅸⅹ]+\.\s*[\u4e00-\u9fff]')
Q_MCQ = re.compile(r'^（\s*）\s*(\d+)\.\s*(.*)$')
Q_NUM = re.compile(r'^(\d+)\.\s*(.*)$')
OPT = re.compile(r'^([A-D])\.\s*(.*)$')
BLANK = re.compile(r'_{2,}')
RANGE_ANS = re.compile(r'^(\d+)-(\d+)\s*([A-DTF]+)\s*$')
NUM_ANS = re.compile(r'^(\d+)\.\s*(.+)$')
ROMAN_SUB_ANS = re.compile(r'^([ⅠⅡⅢⅣⅤⅥⅦⅧⅨ]+)\.\s*(.*)$')

CHAPTER_FILES = [
    ('text00005.html', '第1章　名词'), ('text00006.html', '第2章　代词'),
    ('text00007.html', '第3章　数词'), ('text00008.html', '第4章　冠词'),
    ('text00009.html', '第5章　形容词'), ('text00010.html', '第6章　副词'),
    ('text00011.html', '第7章　介词'), ('text00012.html', '第8章　连词'),
    ('text00013.html', '第9章　动词'), ('text00014.html', '第10章　动词不定式'),
    ('text00015.html', '第11章　动名词'), ('text00016.html', '第12章　分词'),
    ('text00017.html', '第13章　基本句型'), ('text00018.html', '第14章　宾语从句'),
    ('text00019.html', '第15章　状语和状语从句'), ('text00020.html', '第16章　定语和定语从句'),
    ('text00021.html', '第17章　语言功能'),
]

SCORE_MCQ = 2.0
SCORE_FILL = 1.0
SCORE_TF = 1.0
DURATION = 45


def to_lines(html_text):
    text = re.sub(r'<[^>]+>', lambda m: '\n' if m.group(0).startswith(
        ('<p', '<div', '<h', '<li', '<br', '<tr')) else '', html_text)
    text = unescape(text)
    return [l.strip() for l in text.split('\n') if l.strip()]


def is_block_anchor(line):
    return bool(DRILL.match(line) or COMP.match(line) or REAL.match(line))


def block_ends_at(line):
    """块边界：下一块锚、小罗马讲解头（i./ii.+中文）、或非指令型大罗马头
    （如 'Ⅱ. 名词所有格' —— 讲解标题而非 '选择填空。' 这类指令句）。"""
    if is_block_anchor(line):
        return True
    if LECTURE_HEAD.match(line):
        return True
    rm = ROMAN_SUB_ANS.match(line)
    if rm and re.search(r'[\u4e00-\u9fff]', line) \
            and not looks_instruction(rm.group(2).strip()):
        return True
    return False


def parse_blocks(lines):
    """[(kind, no, title, start, end)] — end = next block anchor OR next
    lecture head, whichever comes first (lectures sit between blocks)."""
    anchors = []
    for i, l in enumerate(lines):
        m = DRILL.match(l)
        if m:
            anchors.append(('drill', int(m.group(1)), l, i))
        elif COMP.match(l):
            anchors.append(('comp', 0, l, i))
        elif REAL.match(l):
            anchors.append(('real', 0, l, i))
    bounds = []
    for bi, (kind, no, title, s) in enumerate(anchors):
        end = len(lines)
        for j in range(s + 1, len(lines)):
            if block_ends_at(lines[j]):
                end = j
                break
        bounds.append((kind, no, title, s, end))
    return bounds


def parse_answer_key(lines):
    """Answer key -> {chapter: {(kind, no): {qnum: answer}}}.

    Roman sub-heads inside 综合训练 ('Ⅰ. 1. invitation' or 'Ⅰ. 1-5 BDADC')
    start a numbered sub-section: subsequent bare 'N. answer' lines belong
    to the last roman head. Question numbers restart per sub-section, so
    later sub-sections OVERWRITE earlier answers — to keep all of them the
    sub-section index is folded into the qnum key (offset 1000/2000/...).
    """
    key = {}
    ch = block = None
    roman_base = 0
    for l in lines:
        if re.match(r'^第\d+章$', l):
            ch, block, roman_base = l, None, 0
            continue
        m = DRILL.match(l)
        if m:
            block, roman_base = ('drill', int(m.group(1))), 0
            continue
        if COMP.match(l):
            block, roman_base = ('comp', 0), 0
            continue
        if REAL.match(l):
            block, roman_base = ('real', 0), 0
            continue
        if ch is None or block is None:
            continue
        rm = ROMAN_SUB_ANS.match(l)
        if rm:
            roman_idx = 'ⅠⅡⅢⅣⅤⅥⅦⅧⅨ'.index(rm.group(1))
            roman_base = roman_idx * 1000
            rest = rm.group(2).strip()
            if rest:
                store_answer(key, ch, block, rest, roman_base)
            continue
        store_answer(key, ch, block, l, roman_base)
    return key


def store_answer(key, ch, block, line, roman_base=0):
    # 修复出版排版粘连：'did6. so, that' —— 上一题答案结尾粘连下一题号
    line = re.sub(r'(?<=[A-Za-z\)])(?=\d+\.\s)', '\n', line)
    for piece in line.split('\n'):
        piece = piece.strip()
        if not piece:
            continue
        m = RANGE_ANS.match(piece)
        if m:
            start, letters = int(m.group(1)), m.group(3)
            for offset, letter in enumerate(letters):
                key.setdefault(ch, {}).setdefault(block, {})[roman_base + start + offset] = letter
            continue
        m = NUM_ANS.match(piece)
        if m:
            key.setdefault(ch, {}).setdefault(block, {})[roman_base + int(m.group(1))] = m.group(2).strip()


def looks_instruction(line):
    """Block instruction line: Chinese meta text ending with 。：:；."""
    if Q_MCQ.match(line) or Q_NUM.match(line) or OPT.match(line):
        return False
    if LECTURE_HEAD.match(line):
        return False
    return bool(re.search(r'[。：:；]$', line) and re.search(
        r'题|空|词|正确|读|写|选|填|译|改|完成|判断|计算|回答', line))


def is_lecture_text(stem):
    """纯中文讲解行（如 '2. will/ would 主要指请求、建议'）：中文为主且无空格空。
    这类行是块尾泄漏的讲解，不是题。"""
    if re.search(r'_{2,}', stem):
        return False
    ascii_words = re.findall(r'[A-Za-z]+', stem)
    cjk = len(re.findall(r'[\u4e00-\u9fff]', stem))
    return cjk >= 4 and cjk > len(ascii_words) * 2


def parse_block(ch, kind, no, title, block_lines, key, roman_base_lookup):
    """One practice block -> list of question dicts."""
    ans_map = key.get(ch, {}).get((kind, no), {})
    instruction = ''
    body = block_lines
    if body and looks_instruction(body[0]):
        instruction = body[0]
        body = body[1:]

    # 块内大罗马子节头（如 'Ⅰ. 用所给单词的适当形式填空…' / 'Ⅱ. 选择填空。'）：
    # 后续题号重置，答案映射需切到对应 roman_base。
    items = []
    roman_base = 0
    cur = None  # MCQ in progress
    i = 0
    while i < len(body):
        line = body[i]
        rm = ROMAN_SUB_ANS.match(line) if ROMAN_SUB_ANS.match(line) else None
        if rm and looks_instruction(rm.group(2).strip() or line):
            # 大罗马子节头（正文版）：先按旧 base flush 在途题，再切答案基址
            if cur:
                items.append(build_mcq(ch, kind, no, title, instruction, cur, ans_map, roman_base))
                cur = None
            roman_idx = 'ⅠⅡⅢⅣⅤⅥⅦⅧⅨ'.index(rm.group(1))
            roman_base = roman_idx * 1000
            sub_instruction = rm.group(2).strip()
            instruction = (instruction + ' ' + sub_instruction).strip() if sub_instruction else instruction
            i += 1
            continue
        qm = Q_MCQ.match(line)
        if qm:
            if cur:
                items.append(build_mcq(ch, kind, no, title, instruction, cur, ans_map, roman_base))
            cur = {'qnum': int(qm.group(1)), 'stem': qm.group(2), 'opts': []}
            # stem 续行：题干折行（如 '— _____'），直到出现 A. 选项行
            j = i + 1
            while j < len(body):
                if OPT.match(body[j]):
                    break
                if Q_MCQ.match(body[j]) or ROMAN_SUB_ANS.match(body[j]):
                    break
                nxt = body[j]
                if not cur['stem'].rstrip().endswith(('?', '.', '。', ':', '：', '!')) \
                        or nxt.startswith('—'):
                    cur['stem'] += '\n' + nxt
                    j += 1
                else:
                    break
            while j < len(body):
                om = OPT.match(body[j])
                if om:
                    cur['opts'].append(om.group(2).strip())
                    j += 1
                    # 选项折行：选项文本太长换行（如 'C. 32nd' + 'page'），
                    # 下一行不是 A-D 选项、也不是题行时并入当前选项
                    while j < len(body) and not OPT.match(body[j]) \
                            and not Q_MCQ.match(body[j]) and not ROMAN_SUB_ANS.match(body[j]):
                        if re.match(r'^[A-Za-z0-9]', body[j]) and cur['opts']:
                            cur['opts'][-1] += ' ' + body[j].strip()
                            j += 1
                        else:
                            break
                else:
                    break
            i = j
            continue
        nm = Q_NUM.match(line)
        if nm:
            stem = nm.group(2)
            if is_lecture_text(stem):
                # 讲解泄漏行（无头讲解直接跟在题后）：到此为止，块内后续都是讲解
                break
            j = i + 1
            extra = []
            while j < len(body):
                nxt = body[j]
                if Q_NUM.match(nxt) or Q_MCQ.match(nxt) or ROMAN_SUB_ANS.match(nxt):
                    break
                if nxt.startswith('→') or BLANK.search(nxt) or nxt.startswith('_') \
                        or (extra and not re.match(r'^[A-Za-z]', nxt)) \
                        or (stem and not stem.rstrip().endswith(('?', '.', '。', ':', '：'))
                            and re.match(r'^[A-Za-z]', nxt)):
                    extra.append(nxt)
                    j += 1
                else:
                    break
            items.append(build_fill(ch, kind, no, title, instruction,
                                    roman_base + int(nm.group(1)), [stem] + extra, ans_map))
            i = j
            continue
        i += 1
    if cur:
        items.append(build_mcq(ch, kind, no, title, instruction, cur, ans_map, roman_base))
    return items


def build_mcq(ch, kind, no, title, instruction, cur, ans_map, roman_base=0):
    qnum, stem, opts = cur['qnum'], cur['stem'], cur['opts']
    key_num = roman_base + qnum
    letter = ans_map.get(key_num)
    if letter in ('T', 'F'):
        return item_dict('TRUE_FALSE', ch, kind, no, title, instruction, key_num,
                         stem, [], 'TRUE' if letter == 'T' else 'FALSE', SCORE_TF)
    if letter and len(letter) == 1 and 'A' <= letter <= 'D' and len(opts) == 4:
        return item_dict('MCQ', ch, kind, no, title, instruction, key_num,
                         stem, opts, opts[ord(letter) - ord('A')], SCORE_MCQ)
    # 无选项但有文本答案（改写/填空混用（　　）N. 行式的题型）→ 按填空处理
    if letter and len(opts) < 2:
        return item_dict('FILL_BLANK', ch, kind, no, title, instruction, key_num,
                         stem, [], letter, SCORE_FILL)
    return item_dict('ORPHAN', ch, kind, no, title, instruction, key_num,
                     stem, opts, '', 0.0)


def build_fill(ch, kind, no, title, instruction, qkey_num, stem_lines, ans_map):
    stem = '\n'.join(stem_lines)
    answer = ans_map.get(qkey_num)
    if answer is None:
        return item_dict('ORPHAN', ch, kind, no, title, instruction, qkey_num,
                         stem, [], '', 0.0)
    return item_dict('FILL_BLANK', ch, kind, no, title, instruction, qkey_num,
                     stem, [], answer.strip(), SCORE_FILL)


def item_dict(type_, ch, kind, no, title, instruction, qnum, stem, opts, answer, score):
    return {
        'type': type_, 'chapter': ch, 'block': title, 'blockno': no,
        'qnum': qnum, 'stem': stem, 'options': opts, 'answer': answer,
        'score': score,
        'prompt': '\n'.join([title] + ([instruction] if instruction else []) + [stem]),
    }


def read_chapters(epub):
    with zipfile.ZipFile(epub) as zf:
        for fname, title in CHAPTER_FILES:
            yield title, to_lines(zf.read('OEBPS/' + fname).decode('utf-8'))


def main():
    epub, db_path, user_id = sys.argv[1], Path(sys.argv[2]), int(sys.argv[3])
    draft = len(sys.argv) > 4 and sys.argv[4] == 'draft'

    with zipfile.ZipFile(epub) as zf:
        ans_lines = to_lines(zf.read('OEBPS/text00022.html').decode('utf-8'))
    key = parse_answer_key(ans_lines)

    papers = []
    for title, lines in read_chapters(epub):
        ch = title.split('　')[0]
        items = []
        for kind, no, block_title, start, end in parse_blocks(lines):
            items.extend(parse_block(ch, kind, no, block_title,
                                     lines[start + 1:end], key, None))
        papers.append({'title': title, 'chapter': ch, 'items': items})

    orphan_total = 0
    for p in papers:
        live = [it for it in p['items'] if it['type'] != 'ORPHAN']
        mcq = sum(1 for it in live if it['type'] == 'MCQ')
        tf = sum(1 for it in live if it['type'] == 'TRUE_FALSE')
        fill = sum(1 for it in live if it['type'] == 'FILL_BLANK')
        orphan_total += len(p['items']) - len(live)
        print(f'{p["title"]}: 总{len(live)} (MCQ {mcq} / TF {tf} / FILL {fill})')
    total = sum(len([it for it in p['items'] if it['type'] != 'ORPHAN']) for p in papers)
    print(f'全书合计 {total} 题，ORPHAN {orphan_total}')

    if draft:
        out = Path('/tmp/epub-parse/draft.json')
        out.write_text(json.dumps(papers, ensure_ascii=False, indent=1), encoding='utf-8')
        print('draft ->', out)
        return
    import_to_db(papers, db_path, user_id)


def import_to_db(papers, db_path, user_id):
    con = sqlite3.connect(db_path)
    con.execute('PRAGMA foreign_keys=ON')
    try:
        con.execute('BEGIN')
        # 幂等：先清旧导入（按 question_key 前缀 + 试卷名「第N章」双口径）
        old_papers = [r[0] for r in con.execute(
            "SELECT id FROM exam_paper WHERE user_id=? AND name LIKE '第%章%' AND deleted=0",
            (user_id,)).fetchall()]
        if old_papers:
            ph = ','.join('?' * len(old_papers))
            con.execute(f'DELETE FROM exam_paper_question WHERE exam_paper_id IN ({ph})', old_papers)
            con.execute(f'DELETE FROM exam_paper WHERE id IN ({ph})', old_papers)
            con.execute("DELETE FROM question WHERE question_key LIKE 'epub-%' AND deleted=0")
            print(f'清理旧导入：{len(old_papers)} 份试卷')
        # 既有行的 created_at 是 epoch 毫秒整数（SQLite JDBC 按数字读 TIMESTAMP）
        import time
        now = int(time.time() * 1000)
        papers_made = questions_made = 0
        for p in papers:
            live = [it for it in p['items'] if it['type'] != 'ORPHAN']
            if not live:
                continue
            kind_cn = {'drill': '专项训练', 'comp': '综合训练', 'real': '真题自测'}
            cur = con.execute(
                'INSERT INTO exam_paper (created_at, updated_at, deleted, enable_status, '
                'user_id, name, tag, duration_minutes, total_score) '
                'VALUES (?,?,?,?,?,?,?,?,?)',
                (now, now, 0, 0, user_id, p['title'], 'UNIT', DURATION, 0.0))
            paper_id = cur.lastrowid
            papers_made += 1
            total_score = 0.0
            sort = 0
            for it in live:
                qkey = f'epub-{p["chapter"]}-{it["block"]}-{it["blockno"]}-{it["qnum"]}'
                cur = con.execute(                    'INSERT INTO question (created_at, updated_at, deleted, enable_status, '
                    'question_key, domain, question_type, prompt, options_json, answer, '
                    'source, sort_order, difficulty_level) '
                    'VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)',
                    (now, now, 0, 0, qkey, 'EXAM', it['type'], it['prompt'],
                     json.dumps(it['options'], ensure_ascii=False), it['answer'],
                     'IMPORT', sort, 1))
                qid = cur.lastrowid
                con.execute(
                    'INSERT INTO exam_paper_question (created_at, updated_at, deleted, '
                    'enable_status, exam_paper_id, question_id, score, sort_order) '
                    'VALUES (?,?,?,?,?,?,?,?)',
                    (now, now, 0, 0, paper_id, qid, it['score'], sort))
                total_score += it['score']
                sort += 1
                questions_made += 1
            con.execute('UPDATE exam_paper SET total_score=? WHERE id=?',
                        (round(total_score, 2), paper_id))
        con.commit()
        print(f'已插入 {papers_made} 份试卷 / {questions_made} 题')
    except Exception:
        con.rollback()
        raise
    finally:
        con.close()


if __name__ == '__main__':
    main()
