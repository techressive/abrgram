"""Exercise the shipped v1→v2 migration and queue SQL against in-memory SQLite."""
from pathlib import Path
import re
import sqlite3

source = (Path(__file__).resolve().parents[1] / 'app/src/main/java/app/abrgram/data/Database.kt').read_text()
db = sqlite3.connect(':memory:')
db.executescript('''
CREATE TABLE nodes (id TEXT NOT NULL PRIMARY KEY, json TEXT NOT NULL);
CREATE TABLE transfers (id TEXT NOT NULL PRIMARY KEY, uri TEXT NOT NULL, parent TEXT, name TEXT NOT NULL, stagedPath TEXT NOT NULL, messageId INTEGER NOT NULL, checksum TEXT NOT NULL, size INTEGER NOT NULL, mime TEXT NOT NULL, status TEXT NOT NULL, progress INTEGER NOT NULL, session INTEGER NOT NULL);
CREATE TABLE offline (id TEXT NOT NULL PRIMARY KEY, path TEXT NOT NULL, openedAt INTEGER NOT NULL);
INSERT INTO nodes VALUES ('node','{"name":"keep"}');
INSERT INTO transfers VALUES ('t','content://source',NULL,'file','/private/staged',42,'sha',123,'application/pdf','waiting',60,7);
INSERT INTO offline VALUES ('node','/private/offline',123);
''')
for sql in re.findall(r'db\.execSQL\("([^"\n]+)"\)', source):
    db.execute(sql)
assert db.execute('SELECT stagedPath,messageId,checksum,size,status,progress,session,queueOrder FROM transfers').fetchone() == ('/private/staged',42,'sha',123,'waiting',60,7,1)
assert db.execute('SELECT json FROM nodes').fetchone() == ('{"name":"keep"}',)
assert db.execute('SELECT path FROM offline').fetchone() == ('/private/offline',)
assert db.execute('SELECT session,status,done,total FROM offline_pins').fetchone() == (-1,'available',1,1)
assert len(db.execute('PRAGMA table_info(provider_drafts)').fetchall()) == 7

def query(method):
    match = re.search(r'@Query\("([^"\n]+)"\)\s+suspend fun ' + method + r'\(', source)
    assert match, method
    return match.group(1)

assert db.execute(query('pauseTransfer'), {'id':'t','session':7}).rowcount == 1
assert db.execute(query('updateTransferRow'), dict(id='t',session=7,path='new',messageId=0,checksum='',size=0,status='running',progress=0)).rowcount == 0
assert db.execute(query('interruptTransfer'), {'id':'t','session':7}).rowcount == 0
assert db.execute(query('resumeTransfer'), {'id':'t','session':7}).rowcount == 1
assert db.execute(query('cancelTransfer'), {'id':'t','session':8}).rowcount == 0
assert db.execute(query('cancelTransfer'), {'id':'t','session':7}).rowcount == 1
assert db.execute(query('retryTransfer'), {'id':'t','session':7}).rowcount == 1
db.execute("UPDATE transfers SET status='running',progress=100 WHERE id='t'")
assert db.execute(query('pauseTransfer'), {'id':'t','session':7}).rowcount == 0
assert db.execute(query('cancelTransfer'), {'id':'t','session':7}).rowcount == 0
db.execute(query('batchStop'), dict(session=7,target='paused',includePaused=True,ids='t'))
assert db.execute('SELECT status,progress FROM transfers').fetchone() == ('running',100)
db.execute("INSERT INTO transfers SELECT 'new',uri,parent,name,stagedPath,messageId,checksum,size,mime,'running',20,session,2 FROM transfers WHERE id='t'")
db.execute(query('batchStop'), dict(session=7,target='paused',includePaused=True,ids='t'))
assert db.execute("SELECT status FROM transfers WHERE id='new'").fetchone() == ('running',)
print('PASS: migration preserves v1 data; pause/resume/session guards and final-publication SQL')
