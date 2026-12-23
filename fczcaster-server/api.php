<?php
/**
 * FCZCaster guest-call API (plain PHP, independent of CodyChat ionCube core).
 *
 * Endpoints (POST or GET with ?action=):
 *   create     — host creates room + invite code
 *   join       — guest redeems code (unique UID per guest, max_guests cap)
 *   leave      — guest frees their slot (so another can join)
 *   heartbeat  — guest keep-alive so crashed tabs free slots after stale timeout
 *   kick       — host removes one guest (v3); status returns participants to the host
 *   status     — waiting / connected / ended + guestCount
 *   end        — host ends room (requires hostKey)
 *   renew      — fresh Agora token before expiry (host: hostKey, guest: uid + guestKey)
 *
 * Security (v2):
 *   - create returns a random hostKey; end / renew / keep-alive require it.
 *   - join returns a per-guest guestKey; leave / heartbeat require it, so nobody can kick
 *     guests just by guessing a uid (they are sequential: 2001, 2002, ...).
 *   - create is rate-limited per IP (default 20 per 10 minutes) so the URL cannot be used
 *     to mint unlimited Agora tokens on your bill. Optional 'app_key' in config.php adds a
 *     shared secret that the app must send.
 *   - Internal errors are logged server-side and not echoed to clients.
 *
 * Revert to classic 1-to-1: set max_guests => 1 in config.php
 */
header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
header('Access-Control-Allow-Headers: Content-Type');

if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
    http_response_code(204);
    exit;
}

$configFile = __DIR__ . '/config.php';
if (!is_file($configFile)) {
    json_error('Missing config.php — copy config.example.php and fill Agora credentials.', 500);
}
$config = require $configFile;

require_once __DIR__ . '/lib/RtcTokenBuilder2.php';

// 'data_dir' in config.php can move the database outside the public web folder (see README).
$dataDir = rtrim((string)($config['data_dir'] ?? ''), '/');
if ($dataDir === '') {
    $dataDir = __DIR__ . '/data';
}
if (!is_dir($dataDir)) {
    mkdir($dataDir, 0755, true);
}
$dbPath = $dataDir . '/invites.sqlite';

/**
 * Stale guest slots free after this many seconds without heartbeat/leave.
 * Browsers slow timers in background tabs to one per minute, so 60 s dropped guests who were
 * still talking. It must stay well above that.
 */
const PARTICIPANT_STALE_SECONDS = 150;
/** Finished invites are deleted from the database after this long. */
const INVITE_KEEP_SECONDS = 7 * 86400;

try {
    $pdo = new PDO('sqlite:' . $dbPath);
    $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS invites (
            code TEXT PRIMARY KEY,
            room_id TEXT NOT NULL,
            host_uid INTEGER NOT NULL,
            guest_uid INTEGER NOT NULL,
            status TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            expires_at INTEGER NOT NULL,
            guest_joined_at INTEGER
        )'
    );
    $pdo->exec('PRAGMA journal_mode=WAL');
    $pdo->exec('PRAGMA busy_timeout=3000');
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS participants (
            code TEXT NOT NULL,
            uid INTEGER NOT NULL,
            joined_at INTEGER NOT NULL,
            last_seen INTEGER NOT NULL,
            PRIMARY KEY (code, uid)
        )'
    );
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS rate_limits (
            ip TEXT NOT NULL,
            ts INTEGER NOT NULL
        )'
    );
    // v2 columns (idempotent migrations for existing databases).
    add_column_if_missing($pdo, 'invites', 'host_key', "TEXT NOT NULL DEFAULT ''");
    add_column_if_missing($pdo, 'participants', 'guest_key', "TEXT NOT NULL DEFAULT ''");
    // v3: guest display name + IP (so a removed guest cannot simply rejoin the same room).
    add_column_if_missing($pdo, 'participants', 'name', "TEXT NOT NULL DEFAULT ''");
    add_column_if_missing($pdo, 'participants', 'ip', "TEXT NOT NULL DEFAULT ''");
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS kicked (
            code TEXT NOT NULL,
            uid INTEGER NOT NULL,
            guest_key TEXT NOT NULL DEFAULT \'\',
            ip TEXT NOT NULL DEFAULT \'\',
            ts INTEGER NOT NULL
        )'
    );
} catch (Throwable $e) {
    error_log('fczcaster db: ' . $e->getMessage());
    json_error('Server database unavailable', 500);
}

$input = read_input();
$action = strtolower(trim((string)($input['action'] ?? $_GET['action'] ?? '')));

switch ($action) {
    case 'create':
        handle_create($pdo, $config, $input);
        break;
    case 'join':
        handle_join($pdo, $config, $input);
        break;
    case 'leave':
        handle_leave($pdo, $input);
        break;
    case 'heartbeat':
        handle_heartbeat($pdo, $input);
        break;
    case 'status':
        handle_status($pdo, $config, $input);
        break;
    case 'end':
        handle_end($pdo, $input);
        break;
    case 'renew':
        handle_renew($pdo, $config, $input);
        break;
    case 'kick':
        handle_kick($pdo, $input);
        break;
    default:
        json_error('Unknown action. Use create, join, leave, heartbeat, status, end, renew or kick.', 400);
}

function add_column_if_missing(PDO $pdo, string $table, string $column, string $definition): void
{
    $cols = $pdo->query("PRAGMA table_info($table)")->fetchAll(PDO::FETCH_ASSOC);
    foreach ($cols as $c) {
        if (($c['name'] ?? '') === $column) {
            return;
        }
    }
    $pdo->exec("ALTER TABLE $table ADD COLUMN $column $definition");
}

function new_secret(): string
{
    return bin2hex(random_bytes(16));
}

/** Constant-time check of a host key against the invite row. */
function require_host(array $row, array $input): void
{
    $given = (string)($input['hostKey'] ?? '');
    $expected = (string)($row['host_key'] ?? '');
    if ($expected === '' || $given === '' || !hash_equals($expected, $given)) {
        json_error('Not authorised for this call', 403);
    }
}

function client_ip(): string
{
    return (string)($_SERVER['REMOTE_ADDR'] ?? 'unknown');
}

function enforce_create_limits(PDO $pdo, array $config, array $input): void
{
    $appKey = (string)($config['app_key'] ?? '');
    if ($appKey !== '') {
        $given = (string)($input['appKey'] ?? '');
        if ($given === '' || !hash_equals($appKey, $given)) {
            json_error('Not authorised', 403);
        }
    }
    $window = (int)($config['create_window_seconds'] ?? 600);
    $max = (int)($config['create_max_per_window'] ?? 20);
    $now = time();
    $ip = client_ip();
    $pdo->prepare('DELETE FROM rate_limits WHERE ts < ?')->execute([$now - $window]);
    $stmt = $pdo->prepare('SELECT COUNT(*) FROM rate_limits WHERE ip = ?');
    $stmt->execute([$ip]);
    if ((int)$stmt->fetchColumn() >= $max) {
        json_error('Too many invites from this network — try again in a few minutes.', 429);
    }
    $pdo->prepare('INSERT INTO rate_limits (ip, ts) VALUES (?, ?)')->execute([$ip, $now]);
}

function max_guests(array $config): int
{
    // 1 = classic 1-to-1; 5 = group (default). Clamped 1..8 for safety.
    $n = (int)($config['max_guests'] ?? 5);
    return max(1, min(8, $n));
}

function handle_create(PDO $pdo, array $config, array $input): void
{
    cleanup_expired($pdo);
    enforce_create_limits($pdo, $config, $input);

    $ttl = (int)($config['invite_ttl_seconds'] ?? 7200);
    $tokenTtl = (int)($config['token_ttl_seconds'] ?? 7200);
    $now = time();
    $code = generate_code();
    $roomId = 'fcz_' . bin2hex(random_bytes(8));
    $hostUid = 1001;
    // Kept for schema/backward compat — first guest slot still starts at 2001.
    $guestUid = 2001;
    $maxGuests = max_guests($config);

    $appId = (string)$config['agora_app_id'];
    $cert = (string)$config['agora_app_certificate'];
    if ($appId === '' || str_starts_with($appId, 'YOUR_')) {
        json_error('Agora App ID not configured in config.php', 500);
    }

    $hostToken = build_token($appId, $cert, $roomId, $hostUid, $tokenTtl);
    if ($hostToken === '') {
        json_error('Failed to build Agora host token', 500);
    }

    $hostKey = new_secret();
    $stmt = $pdo->prepare(
        'INSERT INTO invites (code, room_id, host_uid, guest_uid, status, created_at, expires_at, guest_joined_at, host_key)
         VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?)'
    );
    $stmt->execute([$code, $roomId, $hostUid, $guestUid, 'waiting', $now, $now + $ttl, $hostKey]);

    $base = rtrim((string)$config['public_base_url'], '/');
    $inviteUrl = $base . '/guest.html?code=' . rawurlencode($code);

    json_ok([
        'code' => $code,
        'roomId' => $roomId,
        'appId' => $appId,
        'uid' => $hostUid,
        'token' => $hostToken,
        'role' => 'host',
        'inviteUrl' => $inviteUrl,
        'status' => 'waiting',
        'expiresAt' => $now + $ttl,
        'guestCount' => 0,
        'maxGuests' => $maxGuests,
        'hostKey' => $hostKey,
    ]);
}

function handle_join(PDO $pdo, array $config, array $input): void
{
    cleanup_expired($pdo);

    $code = strtoupper(trim((string)($input['code'] ?? '')));
    if ($code === '') {
        json_error('Missing invite code', 400);
    }

    $row = fetch_invite($pdo, $code);
    if (!$row) {
        json_error('Invite not found or expired', 404);
    }
    if ($row['status'] === 'ended') {
        json_error('This call has ended', 410);
    }
    if ((int)$row['expires_at'] < time()) {
        mark_ended($pdo, $code);
        json_error('Invite expired', 410);
    }

    $ip = client_ip();
    $blocked = $pdo->prepare('SELECT 1 FROM kicked WHERE code = ? AND ip = ? AND ip != \'\' LIMIT 1');
    $blocked->execute([$code, $ip]);
    if ($blocked->fetch()) {
        json_error('The host removed you from this call', 403);
    }
    $guestName = trim(preg_replace('/[\x00-\x1F\x7F]/u', '', (string)($input['name'] ?? '')));
    if (function_exists('mb_substr')) {
        $guestName = mb_substr($guestName, 0, 32);
    } else {
        $guestName = substr($guestName, 0, 32);
    }
    // The host must always see who is calling: at least one letter or number, in any language.
    if (!preg_match('/[\p{L}\p{N}]/u', $guestName)) {
        json_error('Enter your name to join', 400);
    }

    $maxGuests = max_guests($config);
    $tokenTtl = (int)($config['token_ttl_seconds'] ?? 7200);
    $appId = (string)$config['agora_app_id'];
    $cert = (string)$config['agora_app_certificate'];
    $now = time();

    try {
        // IMMEDIATE takes the write lock now, so two guests joining at the same moment
        // cannot both be handed the same uid (the old deferred transaction allowed that).
        $pdo->exec('BEGIN IMMEDIATE');
        // Lock invite row while allocating a slot.
        $lock = $pdo->prepare('SELECT code FROM invites WHERE code = ?');
        $lock->execute([$code]);
        if (!$lock->fetch()) {
            $pdo->exec('ROLLBACK');
            json_error('Invite not found or expired', 404);
        }

        purge_stale_participants($pdo, $code, $now);

        $used = active_uids($pdo, $code);
        if (count($used) >= $maxGuests) {
            $pdo->exec('ROLLBACK');
            json_error("Call is full (max {$maxGuests} guests). Try again when someone leaves.", 409);
        }

        $guestUid = 0;
        for ($i = 0; $i < $maxGuests; $i++) {
            $candidate = 2001 + $i;
            if (!in_array($candidate, $used, true)) {
                $guestUid = $candidate;
                break;
            }
        }
        if ($guestUid === 0) {
            $pdo->exec('ROLLBACK');
            json_error("Call is full (max {$maxGuests} guests). Try again when someone leaves.", 409);
        }

        $guestKey = new_secret();
        $ins = $pdo->prepare(
            'INSERT INTO participants (code, uid, joined_at, last_seen, guest_key, name, ip) VALUES (?, ?, ?, ?, ?, ?, ?)'
        );
        $ins->execute([$code, $guestUid, $now, $now, $guestKey, $guestName, $ip]);

        if ($row['status'] === 'waiting' || $row['guest_joined_at'] === null) {
            $pdo->prepare(
                "UPDATE invites SET status = 'connected', guest_joined_at = ? WHERE code = ?"
            )->execute([$now, $code]);
        } else {
            $pdo->prepare("UPDATE invites SET status = 'connected' WHERE code = ? AND status != 'ended'")
                ->execute([$code]);
        }

        $pdo->exec('COMMIT');
    } catch (Throwable $e) {
        try {
            $pdo->exec('ROLLBACK');
        } catch (Throwable $ignored) {
        }
        error_log('fczcaster join: ' . $e->getMessage());
        json_error('Could not join right now — please try again', 500);
    }

    $guestToken = build_token($appId, $cert, $row['room_id'], $guestUid, $tokenTtl);
    if ($guestToken === '' && $cert !== '' && !str_starts_with($cert, 'YOUR_')) {
        // Roll back the slot if token build failed with a real certificate.
        $pdo->prepare('DELETE FROM participants WHERE code = ? AND uid = ?')->execute([$code, $guestUid]);
        json_error('Failed to build Agora guest token', 500);
    }

    $count = count(active_uids($pdo, $code));
    json_ok([
        'code' => $code,
        'roomId' => $row['room_id'],
        'appId' => $appId,
        'uid' => $guestUid,
        'token' => $guestToken,
        'role' => 'guest',
        'status' => 'connected',
        'guestCount' => $count,
        'maxGuests' => $maxGuests,
        'guestKey' => $guestKey,
    ]);
}

function handle_leave(PDO $pdo, array $input): void
{
    $code = strtoupper(trim((string)($input['code'] ?? '')));
    $uid = (int)($input['uid'] ?? 0);
    if ($code === '' || $uid < 1) {
        json_error('Missing code or uid', 400);
    }

    $guestKey = (string)($input['guestKey'] ?? '');
    $pdo->prepare("DELETE FROM participants WHERE code = ? AND uid = ? AND guest_key = ? AND guest_key != ''")
        ->execute([$code, $uid, $guestKey]);
    refresh_invite_status_from_participants($pdo, $code);

    $count = count(active_uids($pdo, $code));
    $row = fetch_invite($pdo, $code);
    json_ok([
        'code' => $code,
        'status' => $row['status'] ?? 'ended',
        'guestCount' => $count,
    ]);
}

function handle_heartbeat(PDO $pdo, array $input): void
{
    $code = strtoupper(trim((string)($input['code'] ?? '')));
    $uid = (int)($input['uid'] ?? 0);
    if ($code === '' || $uid < 1) {
        json_error('Missing code or uid', 400);
    }

    $now = time();
    $guestKey = (string)($input['guestKey'] ?? '');
    $stmt = $pdo->prepare(
        "UPDATE participants SET last_seen = ? WHERE code = ? AND uid = ? AND guest_key = ? AND guest_key != ''"
    );
    $stmt->execute([$now, $code, $uid, $guestKey]);
    if ($stmt->rowCount() < 1) {
        $k = $pdo->prepare('SELECT 1 FROM kicked WHERE code = ? AND uid = ? AND guest_key = ? LIMIT 1');
        $k->execute([$code, $uid, $guestKey]);
        if ($k->fetch()) {
            json_error('The host removed you from this call', 403);
        }
        $inv = fetch_invite($pdo, $code);
        if (!$inv || $inv['status'] === 'ended' || (int)$inv['expires_at'] < $now) {
            json_error('This call has ended', 410);
        }
        // Slot already freed (stale cleanup or leave) — guest should re-join.
        json_error('Not in call', 410);
    }

    json_ok([
        'code' => $code,
        'uid' => $uid,
        'guestCount' => count(active_uids($pdo, $code)),
    ]);
}

function handle_status(PDO $pdo, array $config, array $input): void
{
    cleanup_expired($pdo);

    $code = strtoupper(trim((string)($input['code'] ?? '')));
    if ($code === '') {
        json_error('Missing invite code', 400);
    }
    $row = fetch_invite($pdo, $code);
    if (!$row) {
        json_ok([
            'code' => $code,
            'status' => 'ended',
            'exists' => false,
            'guestCount' => 0,
            'maxGuests' => max_guests($config),
        ]);
        return;
    }
    $now = time();
    // Host keep-alive: a valid hostKey on the poll extends the invite, so shows longer than
    // invite_ttl_seconds are not cut off mid-air (previously every call died at 2 h).
    $givenHost = (string)($input['hostKey'] ?? '');
    $isHost = $givenHost !== '' && ($row['host_key'] ?? '') !== '' && hash_equals((string)$row['host_key'], $givenHost);
    if ($isHost && $row['status'] !== 'ended') {
        $ttl = (int)($config['invite_ttl_seconds'] ?? 7200);
        $newExpiry = max((int)$row['expires_at'], $now + $ttl);
        $pdo->prepare('UPDATE invites SET expires_at = ? WHERE code = ?')->execute([$newExpiry, $code]);
        $row['expires_at'] = $newExpiry;
    }
    if ((int)$row['expires_at'] < $now && $row['status'] !== 'ended') {
        mark_ended($pdo, $code);
        $row['status'] = 'ended';
    }

    if ($row['status'] !== 'ended') {
        purge_stale_participants($pdo, $code, $now);
        refresh_invite_status_from_participants($pdo, $code);
        $row = fetch_invite($pdo, $code) ?? $row;
    }

    $count = $row['status'] === 'ended' ? 0 : count(active_uids($pdo, $code));
    $payload = [
        'code' => $code,
        'roomId' => $row['room_id'],
        'status' => $row['status'],
        'exists' => true,
        'expiresAt' => (int)$row['expires_at'],
        'guestJoinedAt' => $row['guest_joined_at'] !== null ? (int)$row['guest_joined_at'] : null,
        'guestCount' => $count,
        'maxGuests' => max_guests($config),
    ];
    // Host only: who is in the room (names are never shown to other guests).
    if ($isHost && $row['status'] !== 'ended') {
        $list = [];
        $q = $pdo->prepare('SELECT uid, name, joined_at FROM participants WHERE code = ? ORDER BY uid ASC');
        $q->execute([$code]);
        while ($p = $q->fetch(PDO::FETCH_ASSOC)) {
            $list[] = ['uid' => (int)$p['uid'], 'name' => (string)$p['name'], 'joinedAt' => (int)$p['joined_at']];
        }
        $payload['participants'] = $list;
    }
    json_ok($payload);
}

function handle_end(PDO $pdo, array $input): void
{
    $code = strtoupper(trim((string)($input['code'] ?? '')));
    if ($code === '') {
        json_error('Missing invite code', 400);
    }
    $row = fetch_invite($pdo, $code);
    if (!$row) {
        json_ok(['code' => $code, 'status' => 'ended', 'guestCount' => 0]);
        return;
    }
    require_host($row, $input);
    mark_ended($pdo, $code);
    json_ok(['code' => $code, 'status' => 'ended', 'guestCount' => 0]);
}

function handle_renew(PDO $pdo, array $config, array $input): void
{
    $code = strtoupper(trim((string)($input['code'] ?? '')));
    if ($code === '') {
        json_error('Missing invite code', 400);
    }
    $row = fetch_invite($pdo, $code);
    if (!$row || $row['status'] === 'ended') {
        json_error('Call has ended', 410);
    }
    $guestKey = (string)($input['guestKey'] ?? '');
    if ($guestKey !== '') {
        // Guests need new tokens too, or they drop out of shows longer than token_ttl_seconds.
        $uid = (int)($input['uid'] ?? 0);
        $q = $pdo->prepare('SELECT guest_key FROM participants WHERE code = ? AND uid = ?');
        $q->execute([$code, $uid]);
        $expected = (string)($q->fetchColumn() ?: '');
        if ($expected === '' || !hash_equals($expected, $guestKey)) {
            json_error('Not authorised for this call', 403);
        }
    } else {
        require_host($row, $input);
        $uid = (int)$row['host_uid'];
    }
    $tokenTtl = (int)($config['token_ttl_seconds'] ?? 7200);
    $token = build_token(
        (string)$config['agora_app_id'],
        (string)$config['agora_app_certificate'],
        $row['room_id'],
        $uid,
        $tokenTtl
    );
    if ($token === '') {
        json_error('Failed to build Agora token', 500);
    }
    json_ok(['code' => $code, 'uid' => $uid, 'token' => $token]);
}

function build_token(string $appId, string $cert, string $channel, int $uid, int $ttl): string
{
    if ($cert === '' || str_starts_with($cert, 'YOUR_')) {
        // App certificate disabled — empty token (dev only)
        return '';
    }
    return RtcTokenBuilder2::buildTokenWithUid(
        $appId,
        $cert,
        $channel,
        $uid,
        RtcTokenBuilder2::ROLE_PUBLISHER,
        $ttl,
        $ttl
    );
}

/** Host removes one guest: frees the slot, blocks rejoin from that IP, guest page is told on heartbeat. */
function handle_kick(PDO $pdo, array $input): void
{
    $code = strtoupper(trim((string)($input['code'] ?? '')));
    $uid = (int)($input['uid'] ?? 0);
    if ($code === '' || $uid < 1) {
        json_error('Missing code or uid', 400);
    }
    $row = fetch_invite($pdo, $code);
    if (!$row) {
        json_error('Invite not found', 404);
    }
    require_host($row, $input);
    $p = $pdo->prepare('SELECT guest_key, ip FROM participants WHERE code = ? AND uid = ?');
    $p->execute([$code, $uid]);
    $part = $p->fetch(PDO::FETCH_ASSOC);
    $pdo->prepare('INSERT INTO kicked (code, uid, guest_key, ip, ts) VALUES (?, ?, ?, ?, ?)')
        ->execute([$code, $uid, (string)($part['guest_key'] ?? ''), (string)($part['ip'] ?? ''), time()]);
    $pdo->prepare('DELETE FROM participants WHERE code = ? AND uid = ?')->execute([$code, $uid]);
    refresh_invite_status_from_participants($pdo, $code);
    json_ok([
        'code' => $code,
        'uid' => $uid,
        'removed' => true,
        'guestCount' => count(active_uids($pdo, $code)),
    ]);
}

function fetch_invite(PDO $pdo, string $code): ?array
{
    $stmt = $pdo->prepare('SELECT * FROM invites WHERE code = ?');
    $stmt->execute([$code]);
    $row = $stmt->fetch(PDO::FETCH_ASSOC);
    return $row ?: null;
}

function active_uids(PDO $pdo, string $code): array
{
    $stmt = $pdo->prepare('SELECT uid FROM participants WHERE code = ? ORDER BY uid ASC');
    $stmt->execute([$code]);
    $uids = [];
    while ($r = $stmt->fetch(PDO::FETCH_ASSOC)) {
        $uids[] = (int)$r['uid'];
    }
    return $uids;
}

function purge_stale_participants(PDO $pdo, string $code, int $now): void
{
    $cutoff = $now - PARTICIPANT_STALE_SECONDS;
    $pdo->prepare('DELETE FROM participants WHERE code = ? AND last_seen < ?')
        ->execute([$code, $cutoff]);
}

function refresh_invite_status_from_participants(PDO $pdo, string $code): void
{
    $row = fetch_invite($pdo, $code);
    if (!$row || $row['status'] === 'ended') {
        return;
    }
    $count = count(active_uids($pdo, $code));
    if ($count > 0) {
        $pdo->prepare("UPDATE invites SET status = 'connected' WHERE code = ?")
            ->execute([$code]);
    } else {
        $pdo->prepare("UPDATE invites SET status = 'waiting' WHERE code = ?")
            ->execute([$code]);
    }
}

function mark_ended(PDO $pdo, string $code): void
{
    $pdo->prepare("UPDATE invites SET status = 'ended' WHERE code = ?")->execute([$code]);
    $pdo->prepare('DELETE FROM participants WHERE code = ?')->execute([$code]);
    $pdo->prepare('DELETE FROM kicked WHERE code = ?')->execute([$code]);
}

function cleanup_expired(PDO $pdo): void
{
    $now = time();
    $stmt = $pdo->prepare(
        "SELECT code FROM invites WHERE status != 'ended' AND expires_at < ?"
    );
    $stmt->execute([$now]);
    while ($r = $stmt->fetch(PDO::FETCH_ASSOC)) {
        mark_ended($pdo, $r['code']);
    }
    $pdo->prepare("DELETE FROM invites WHERE status = 'ended' AND expires_at < ?")
        ->execute([$now - INVITE_KEEP_SECONDS]);
}

function generate_code(): string
{
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    $code = '';
    for ($i = 0; $i < 6; $i++) {
        $code .= $alphabet[random_int(0, strlen($alphabet) - 1)];
    }
    return $code;
}

function read_input(): array
{
    $data = [];
    if (!empty($_GET)) {
        $data = array_merge($data, $_GET);
    }
    if (!empty($_POST)) {
        $data = array_merge($data, $_POST);
    }
    $raw = file_get_contents('php://input');
    if ($raw) {
        $json = json_decode($raw, true);
        if (is_array($json)) {
            $data = array_merge($data, $json);
        }
    }
    return $data;
}

function json_ok(array $payload): void
{
    echo json_encode(array_merge(['ok' => true], $payload), JSON_UNESCAPED_SLASHES);
    exit;
}

function json_error(string $message, int $code = 400): void
{
    http_response_code($code);
    echo json_encode(['ok' => false, 'error' => $message], JSON_UNESCAPED_SLASHES);
    exit;
}
