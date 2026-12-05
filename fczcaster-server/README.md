# FCZCaster guest call API

Upload this entire `fczcaster` folder to your live site next to the chatroom (aaPanel → site root), e.g.:

`public_html/fczcaster/` or `public_html/10.1/fczcaster/`

## Setup

1. Copy `config.example.php` → `config.php` if needed.
2. Set `agora_app_id` and `agora_app_certificate` to the same values as chatroom **Call API** settings.
3. Set `public_base_url` to the public URL of this folder (no trailing slash), e.g. `https://www.friendchatzone.com/fczcaster`.
4. Ensure PHP has PDO SQLite enabled. The `data/` folder must be writable by the web server.
5. In the FCZCaster Android app, set **Guest Call server URL** to that same base URL (with trailing slash OK).

## Group guests (default)

Up to **5** guests can join the same invite link at once (`max_guests` in `config.php`).
When someone leaves (or goes stale ~60s without heartbeat), their slot frees and another guest can join.

**Revert to 1-to-1:** set `'max_guests' => 1` in `config.php` (no Android rebuild required for the cap).

## Endpoints

`POST api.php` with JSON:

- `create` / `join` / `status` / `end` — host + guest room lifecycle
- `leave` — `{ "action":"leave", "code":"…", "uid":2001 }` frees a guest slot
- `heartbeat` — `{ "action":"heartbeat", "code":"…", "uid":2001 }` keep-alive while connected

Guest page: `guest.html?code=XXXXXX`
