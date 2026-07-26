import sqlite3

db = sqlite3.connect(r'E:\code\mimo_code\DeepRead\resources\ecdict_extracted\stardict.db')

# Columns
cursor = db.execute('PRAGMA table_info(stardict)')
cols = cursor.fetchall()
print('Columns:')
for c in cols:
    print(f'  {c[1]} ({c[2]})')

# Row count
count = db.execute('SELECT COUNT(*) FROM stardict').fetchone()[0]
print(f'\nTotal rows: {count:,}')

# Sample rows
rows = db.execute('SELECT * FROM stardict LIMIT 3').fetchall()
for r in rows:
    print('\nSample row:')
    for i, c in enumerate(cols):
        val = str(r[i])[:120] if r[i] else 'NULL'
        print(f'  {c[1]}: {val}')

db.close()
