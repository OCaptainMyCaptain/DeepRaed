import sqlite3
import os
import time

SRC = r'E:\code\mimo_code\DeepRead\resources\ecdict_extracted\stardict.db'
DST = r'E:\code\mimo_code\DeepRead\resources\ecdict_lite.db'

print(f'Source: {SRC} ({os.path.getsize(SRC) / 1024 / 1024:.0f} MB)')
print('Creating lite database...')

src = sqlite3.connect(SRC)
dst = sqlite3.connect(DST)

# Create lite table with only core fields
dst.execute('''
    CREATE TABLE ecdict (
        word VARCHAR(64) PRIMARY KEY COLLATE NOCASE,
        phonetic VARCHAR(64),
        translation TEXT,
        pos VARCHAR(16)
    )
''')
dst.execute('CREATE INDEX idx_word ON ecdict(word COLLATE NOCASE)')

# Copy data - skip rows where translation is NULL or empty (no useful data)
t0 = time.time()
batch = []
total = 0
skipped = 0

cursor = src.execute("SELECT word, phonetic, translation, pos FROM stardict WHERE translation IS NOT NULL AND translation != ''")
for row in cursor:
    batch.append(row)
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

# Analyze for better query performance
dst.execute('ANALYZE')
dst.commit()

elapsed = time.time() - t0
dst_size = os.path.getsize(DST) / 1024 / 1024
src_size = os.path.getsize(SRC) / 1024 / 1024

print(f'\nDone in {elapsed:.1f}s')
print(f'Rows inserted: {total:,}')
print(f'Rows skipped: {skipped:,}')
print(f'Source: {src_size:.0f} MB')
print(f'Lite: {dst_size:.1f} MB')
print(f'Compression ratio: {dst_size / src_size * 100:.1f}%')

# Verify
count = dst.execute('SELECT COUNT(*) FROM ecdict').fetchone()[0]
print(f'Verified rows: {count:,}')

# Sample
row = dst.execute("SELECT * FROM ecdict WHERE word = 'hello'").fetchone()
if row:
    print(f'\nSample (hello): phonetic={row[1]}, translation={row[2][:80]}..., pos={row[3]}')

src.close()
dst.close()
