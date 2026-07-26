import sqlite3
import os

db_path = r'E:\code\mimo_code\NewDeepRead\resources\ecdict_20k_lite.db'
conn = sqlite3.connect(db_path)
cursor = conn.cursor()

# List tables
cursor.execute("SELECT name FROM sqlite_master WHERE type='table'")
tables = cursor.fetchall()
print("Tables:", [t[0] for t in tables])

# Get schema for first table
if tables:
    table_name = tables[0][0]
    cursor.execute(f"PRAGMA table_info({table_name})")
    schema = cursor.fetchall()
    print(f"\n{table_name} schema:")
    for col in schema:
        print(f"  {col[1]} ({col[2]})")

    # Count
    cursor.execute(f"SELECT COUNT(*) FROM {table_name}")
    print(f"\nRow count: {cursor.fetchone()[0]}")

    # Sample
    cursor.execute(f"SELECT * FROM {table_name} LIMIT 3")
    sample = cursor.fetchall()
    print(f"\nSample rows:")
    for row in sample:
        print(f"  {row}")

conn.close()
