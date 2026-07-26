import sqlite3
import os
import time

SRC = r'E:\code\mimo_code\DeepRead\resources\ecdict_extracted\stardict.db'
DST = r'E:\code\mimo_code\DeepRead\resources\ecdict_lite_v2.db'

print(f'Source: {SRC} ({os.path.getsize(SRC) / 1024 / 1024:.0f} MB)')

src = sqlite3.connect(SRC)
dst = sqlite3.connect(DST)

dst.execute('''
    CREATE TABLE ecdict (
        word VARCHAR(64) PRIMARY KEY COLLATE NOCASE,
        phonetic VARCHAR(64),
        translation TEXT,
        pos VARCHAR(16)
    )
''')
dst.execute('CREATE INDEX idx_word ON ecdict(word COLLATE NOCASE)')

def trim_translation(text):
    """Keep only first 2 lines of translation (core meaning)"""
    if not text:
        return text
    lines = text.strip().split('\n')
    # Filter out [网络] lines and keep first 2 meaningful lines
    meaningful = [l.strip() for l in lines if l.strip() and not l.strip().startswith('[网络]')]
    result = '\n'.join(meaningful[:2])
    return result if result else text[:200]

t0 = time.time()
batch = []
total = 0

cursor = src.execute("SELECT word, phonetic, translation, pos FROM stardict WHERE translation IS NOT NULL AND translation != ''")
for row in cursor:
    word, phonetic, translation, pos = row
    trimmed = trim_translation(translation)
    batch.append((word, phonetic, trimmed, pos))
    if len(batch) >= 50000:
        dst.executemany('INSERT OR IGNORE INTO ecdict VALUES (?, ?, ?, ?)', batch)
        total += len(batch)
        batch = []
        elapsed = time.time() - t0
        print(f'  Processed {total:,} rows ({elapsed:.1f}s)')

if batch:
    dst.executemany('INSERT OR IGNORE INTO ecdict VALUES (?, ?, ?, ?)', batch)
    total += len(batch)

dst.commit()
dst.execute('ANALYZE')
dst.commit()

elapsed = time.time() - t0
dst_size = os.path.getsize(DST) / 1024 / 1024
src_size = os.path.getsize(SRC) / 1024 / 1024

print(f'\nDone in {elapsed:.1f}s')
print(f'Rows inserted: {total:,}')
print(f'Source: {src_size:.0f} MB -> Lite v2: {dst_size:.1f} MB')

# Sample
row = dst.execute("SELECT * FROM ecdict WHERE word = 'hello'").fetchone()
if row:
    print(f'\nSample (hello): phonetic={row[1]}')
    print(f'  translation: {row[2]}')
    print(f'  pos: {row[3]}')

row2 = dst.execute("SELECT * FROM ecdict WHERE word = 'abandon'").fetchone()
if row2:
    print(f'\nSample (abandon): phonetic={row2[1]}')
    print(f'  translation: {row2[2]}')

src.close()
dst.close()
