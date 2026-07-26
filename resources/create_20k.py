import sqlite3
import os
import time

SRC = r'E:\code\mimo_code\DeepRead\resources\ecdict_extracted\stardict.db'
DIR = r'E:\code\mimo_code\DeepRead\resources'

src = sqlite3.connect(SRC)

# 策略：用考试标签+柯林斯星级+牛津标签筛选高频词
# 这些字段标记了"值得学"的词
print('Analyzing word quality signals...')

# 有考试标签的词（cet4/cet6/gk/zk/toefl/ielts/gre）
tagged = src.execute("""
    SELECT word FROM stardict
    WHERE tag IS NOT NULL AND tag != ''
    AND (tag LIKE '%cet4%' OR tag LIKE '%cet6%' OR tag LIKE '%gk%'
         OR tag LIKE '%zk%' OR tag LIKE '%toefl%' OR tag LIKE '%ielts%'
         OR tag LIKE '%gre%' OR tag LIKE '%kaoyan%')
""").fetchall()
tagged_words = set(r[0] for r in tagged)
print(f'Words with exam tags: {len(tagged_words):,}')

# 有柯林斯星级的词（1-5星）
collins = src.execute("""
    SELECT word FROM stardict
    WHERE collins IS NOT NULL AND collins > 0
""").fetchall()
collins_words = set(r[0] for r in collins)
print(f'Words with Collins rating: {len(collins_words):,}')

# 有牛津标签的词
oxford = src.execute("""
    SELECT word FROM stardict
    WHERE oxford IS NOT NULL AND oxford > 0
""").fetchall()
oxford_words = set(r[0] for r in oxford)
print(f'Words with Oxford label: {len(oxford_words):,}')

# 合并：取并集
high_freq = tagged_words | collins_words | oxford_words
print(f'Total unique high-freq words: {len(high_freq):,}')

# 如果不够 2 万，补充有音标+翻译的常见词
if len(high_freq) < 20000:
    print(f'\nOnly {len(high_freq):,} quality words. Filling to 20K with complete entries...')
    # 取有音标+翻译+词性的词（数据完整的词通常更常见）
    complete = src.execute("""
        SELECT word FROM stardict
        WHERE phonetic IS NOT NULL AND phonetic != ''
        AND translation IS NOT NULL AND translation != ''
        AND pos IS NOT NULL AND pos != ''
        AND word NOT IN (SELECT word FROM stardict WHERE tag LIKE '%cet4%' OR tag LIKE '%cet6%'
                         OR collins > 0 OR oxford > 0)
        ORDER BY id ASC
    """).fetchall()
    for r in complete:
        if len(high_freq) >= 20000:
            break
        high_freq.add(r[0])

print(f'Final word count: {len(high_freq):,}')

# 取 top 20000
word_list = sorted(high_freq)[:20000]
print(f'Using top {len(word_list):,} words')

# === 版本1：全部15字段 ===
print('\n--- Version 1: All 15 fields ---')
DST1 = os.path.join(DIR, 'ecdict_20k_full.db')
dst1 = sqlite3.connect(DST1)
dst1.execute('DROP TABLE IF EXISTS ecdict')
dst1.execute('''CREATE TABLE ecdict (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    word VARCHAR(64) COLLATE NOCASE NOT NULL UNIQUE,
    sw VARCHAR(64) COLLATE NOCASE,
    phonetic VARCHAR(64),
    definition TEXT,
    translation TEXT,
    pos VARCHAR(16),
    collins INTEGER DEFAULT 0,
    oxford INTEGER DEFAULT 0,
    tag VARCHAR(64),
    bnc INTEGER DEFAULT NULL,
    frq INTEGER DEFAULT NULL,
    exchange TEXT,
    detail TEXT,
    audio TEXT
)''')
dst1.execute('CREATE INDEX idx_word ON ecdict(word COLLATE NOCASE)')

placeholders = ','.join(['?' for _ in word_list])
t0 = time.time()
rows = src.execute(f"SELECT * FROM stardict WHERE word IN ({placeholders})", word_list).fetchall()
dst1.executemany('INSERT OR IGNORE INTO ecdict VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)', rows)
dst1.commit()
dst1.execute('VACUUM')
dst1.close()
size1 = os.path.getsize(DST1) / 1024 / 1024
print(f'Rows: {len(rows):,}, Size: {size1:.1f} MB ({time.time()-t0:.1f}s)')

# === 版本2：4字段精简 ===
print('\n--- Version 2: 4 core fields ---')
DST2 = os.path.join(DIR, 'ecdict_20k_lite.db')
dst2 = sqlite3.connect(DST2)
dst2.execute('DROP TABLE IF EXISTS ecdict')
dst2.execute('''CREATE TABLE ecdict (
    word VARCHAR(64) PRIMARY KEY COLLATE NOCASE,
    phonetic VARCHAR(64),
    translation TEXT,
    pos VARCHAR(16)
)''')
dst2.execute('CREATE INDEX idx_word ON ecdict(word COLLATE NOCASE)')

t0 = time.time()
rows2 = src.execute(f"SELECT word, phonetic, translation, pos FROM stardict WHERE word IN ({placeholders})", word_list).fetchall()
dst2.executemany('INSERT OR IGNORE INTO ecdict VALUES (?,?,?,?)', rows2)
dst2.commit()
dst2.execute('VACUUM')
dst2.close()
size2 = os.path.getsize(DST2) / 1024 / 1024
print(f'Rows: {len(rows2):,}, Size: {size2:.1f} MB ({time.time()-t0:.1f}s)')

# Verify
dst1_check = sqlite3.connect(DST1)
r = dst1_check.execute("SELECT word, phonetic, translation FROM ecdict WHERE word='hello'").fetchone()
print(f'\nSample (hello): phonetic={r[1]}, translation={r[2][:60]}...')
dst1_check.close()

src.close()
print(f'\n=== Summary ===')
print(f'Full (15 fields): {size1:.1f} MB')
print(f'Lite (4 fields):  {size2:.1f} MB')
