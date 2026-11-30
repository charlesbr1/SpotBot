-- Table definitions from SpotBot 6f948d7.

CREATE TABLE IF NOT EXISTS user_settings (
discord_user_id INTEGER PRIMARY KEY,
locale TEXT NOT NULL,
timezone TEXT NOT NULL,
last_access INTEGER NOT NULL) STRICT;

CREATE TABLE IF NOT EXISTS server_settings (
discord_server_id INTEGER PRIMARY KEY,
timezone TEXT NOT NULL,
channel TEXT NOT NULL,
role TEXT NOT NULL,
admin_role TEXT NOT NULL,
last_access INTEGER NOT NULL) STRICT;

CREATE TABLE IF NOT EXISTS alerts (
id INTEGER PRIMARY KEY,
creation_date INTEGER NOT NULL,
listening_date INTEGER,
type TEXT NOT NULL,
client_type TEXT NOT NULL,
user_id INTEGER NOT NULL,
server_id INTEGER NOT NULL,
exchange TEXT NOT NULL,
pair TEXT NOT NULL,
message TEXT NOT NULL,
last_trigger INTEGER,
margin TEXT NOT NULL,
repeat INTEGER NOT NULL,
snooze INTEGER NOT NULL,
from_price TEXT,
to_price TEXT,
from_date INTEGER,
to_date INTEGER,
FOREIGN KEY(user_id) REFERENCES user_settings(discord_user_id),
FOREIGN KEY(server_id) REFERENCES server_settings(discord_server_id)) STRICT;

CREATE TABLE IF NOT EXISTS last_candlesticks (
exchange TEXT NOT NULL,
pair TEXT NOT NULL,
open_time INTEGER NOT NULL,
close_time INTEGER NOT NULL,
open TEXT NOT NULL,
close TEXT NOT NULL,
high TEXT NOT NULL,
low TEXT NOT NULL,
PRIMARY KEY (exchange, pair)) STRICT, WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS notifications (
id INTEGER PRIMARY KEY AUTOINCREMENT,
creation_date INTEGER NOT NULL,
status TEXT NULL,
type TEXT NOT NULL,
recipient_type TEXT NOT NULL,
recipient_id TEXT NOT NULL,
locale TEXT NOT NULL,
fields TEXT NOT NULL) STRICT;
