<?php
/*
 * Snotch – serveur du mode groupe.
 * Un seul fichier, PHP 7.4+ avec PDO (SQLite ou MySQL). Fonctionne sur un hébergement OVH Perso.
 * Toutes les requêtes : POST, corps JSON, champ "action".
 */

header('Content-Type: application/json; charset=utf-8');

function out($data, int $code = 200): void {
    http_response_code($code);
    echo json_encode($data, JSON_UNESCAPED_UNICODE);
    exit;
}
function fail(string $msg, int $code = 400): void { out(['error' => $msg], $code); }

function rid(int $len): string {
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; // sans 0/O ni 1/I
    $s = '';
    for ($i = 0; $i < $len; $i++) $s .= $alphabet[random_int(0, strlen($alphabet) - 1)];
    return $s;
}
function clean(string $s, int $max): string {
    $s = trim(preg_replace('/\s+/u', ' ', strip_tags($s)));
    return mb_substr($s, 0, $max);
}

$configFile = __DIR__ . '/config.php';
$config = file_exists($configFile) ? require $configFile : [];
// Base créée quand l'appli s'appelait TP Tempus Fugit : reprise si elle existe déjà.
$oldDb = __DIR__ . '/data/tempus-fugit.sqlite';
$defaultDb = file_exists($oldDb) ? $oldDb : __DIR__ . '/data/snotch.sqlite';
$dsn = $config['dsn'] ?? ('sqlite:' . $defaultDb);

try {
    if (strpos($dsn, 'sqlite:') === 0) {
        $dir = dirname(substr($dsn, 7));
        if (!is_dir($dir)) mkdir($dir, 0755, true);
    }
    $db = new PDO($dsn, $config['user'] ?? null, $config['pass'] ?? null, [
        PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
        PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
    ]);
} catch (Exception $e) {
    fail('Base de données indisponible', 500);
}

// Schéma portable SQLite / MySQL : pas d'auto-incrément, clés générées en PHP.
$db->exec('CREATE TABLE IF NOT EXISTS sn_groups (
    code VARCHAR(8) PRIMARY KEY, name VARCHAR(60) NOT NULL, limit_min INT NOT NULL, created_at INT NOT NULL)');
$db->exec('CREATE TABLE IF NOT EXISTS sn_members (
    token VARCHAR(40) PRIMARY KEY, id VARCHAR(12) NOT NULL, group_code VARCHAR(8) NOT NULL,
    name VARCHAR(40) NOT NULL, joined_at INT NOT NULL)');
$db->exec('CREATE TABLE IF NOT EXISTS sn_usage (
    member_id VARCHAR(12) NOT NULL, day VARCHAR(10) NOT NULL, minutes INT NOT NULL, updated_at INT NOT NULL,
    PRIMARY KEY (member_id, day))');
$db->exec('CREATE TABLE IF NOT EXISTS sn_events (
    id VARCHAR(12) PRIMARY KEY, group_code VARCHAR(8) NOT NULL, member_id VARCHAR(12) NOT NULL,
    name VARCHAR(40) NOT NULL, text VARCHAR(160) NOT NULL, created_at INT NOT NULL)');
$db->exec('CREATE TABLE IF NOT EXISTS sn_fails (who VARCHAR(64) NOT NULL, failed_at INT NOT NULL)');

// Règles du groupe ajoutées en 1.4 : plage horaire commune. Colonnes ajoutées aux bases existantes.
try {
    $db->query('SELECT sched_on FROM sn_groups LIMIT 1');
} catch (Exception $e) {
    foreach (['sched_on INT NOT NULL DEFAULT 0', 'sched_start INT NOT NULL DEFAULT 1320',
              'sched_end INT NOT NULL DEFAULT 420', 'sched_days INT NOT NULL DEFAULT 127'] as $col) {
        $db->exec("ALTER TABLE sn_groups ADD COLUMN $col");
    }
}

// Ouvert dans un navigateur : simple test que PHP et la base fonctionnent.
if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    $n = (int)$db->query('SELECT COUNT(*) FROM sn_groups')->fetchColumn();
    out(['ok' => true, 'app' => 'snotch', 'base' => strtok($dsn, ':'), 'groupes' => $n]);
}

$in = json_decode(file_get_contents('php://input'), true);
if (!is_array($in)) fail('JSON attendu');
$action = $in['action'] ?? '';

// Codes erronés : 30 essais par heure et par adresse. Seule une empreinte est gardée, une heure.
$who = hash('sha256', $_SERVER['REMOTE_ADDR'] ?? '');
$db->prepare('DELETE FROM sn_fails WHERE failed_at < ?')->execute([time() - 3600]);

function member(PDO $db, array $in): array {
    $st = $db->prepare('SELECT * FROM sn_members WHERE token = ?');
    $st->execute([(string)($in['token'] ?? '')]);
    $m = $st->fetch();
    if (!$m) fail('Tu ne fais plus partie de ce groupe', 403);
    return $m;
}

function addMember(PDO $db, string $code, string $name): array {
    $m = ['token' => bin2hex(random_bytes(16)), 'id' => rid(10), 'group_code' => $code, 'name' => $name, 'joined_at' => time()];
    $db->prepare('INSERT INTO sn_members (token, id, group_code, name, joined_at) VALUES (?, ?, ?, ?, ?)')
       ->execute(array_values($m));
    event($db, $m, 'a rejoint le groupe');
    return $m;
}

/** Règles envoyées par l'appli : limite commune et plage horaire (minutes depuis minuit, bits lundi..dimanche). */
function rules(array $in): array {
    $minutes = function ($v, int $def): int { return is_numeric($v) ? max(0, min(24 * 60 - 1, (int)$v)) : $def; };
    return [
        'limit_min' => max(0, min(24 * 60, (int)($in['limit_min'] ?? 120))),
        'sched_on' => empty($in['sched_on']) ? 0 : 1,
        'sched_start' => $minutes($in['sched_start'] ?? null, 22 * 60),
        'sched_end' => $minutes($in['sched_end'] ?? null, 7 * 60),
        'sched_days' => max(0, min(127, (int)($in['sched_days'] ?? 127))),
    ];
}

function hhmm(int $m): string { return sprintf('%02d:%02d', intdiv($m, 60), $m % 60); }

function event(PDO $db, array $m, string $text): void {
    $db->prepare('INSERT INTO sn_events (id, group_code, member_id, name, text, created_at) VALUES (?, ?, ?, ?, ?, ?)')
       ->execute([rid(12), $m['group_code'], $m['id'], $m['name'], $text, time()]);
}

function status(PDO $db, array $m, string $day): array {
    $g = $db->prepare('SELECT code, name, limit_min, sched_on, sched_start, sched_end, sched_days FROM sn_groups WHERE code = ?');
    $g->execute([$m['group_code']]);
    $group = $g->fetch();
    if (!$group) fail('Groupe introuvable', 404);
    foreach (['limit_min', 'sched_on', 'sched_start', 'sched_end', 'sched_days'] as $k) $group[$k] = (int)$group[$k];

    $st = $db->prepare('SELECT m.id, m.name, COALESCE(u.minutes, 0) AS minutes
        FROM sn_members m LEFT JOIN sn_usage u ON u.member_id = m.id AND u.day = ?
        WHERE m.group_code = ? ORDER BY m.joined_at');
    $st->execute([$day, $m['group_code']]);
    $members = array_map(function ($r) { $r['minutes'] = (int)$r['minutes']; return $r; }, $st->fetchAll());

    $ev = $db->prepare('SELECT member_id AS member, name, text, created_at AS at FROM sn_events
        WHERE group_code = ? ORDER BY created_at DESC LIMIT 20');
    $ev->execute([$m['group_code']]);
    $events = array_map(function ($r) { $r['at'] = (int)$r['at']; return $r; }, $ev->fetchAll());

    return ['me' => $m['id'], 'group' => $group, 'members' => $members, 'events' => $events];
}

$day = preg_match('/^\d{4}-\d{2}-\d{2}$/', $in['day'] ?? '') ? $in['day'] : date('Y-m-d');

switch ($action) {
    case 'create':
        $name = clean((string)($in['name'] ?? ''), 40);
        if ($name === '') fail('Prénom manquant');
        $code = rid(6);
        $r = rules($in);
        $db->prepare('INSERT INTO sn_groups (code, name, limit_min, sched_on, sched_start, sched_end, sched_days, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)')
           ->execute([$code, clean((string)($in['group_name'] ?? 'Mon groupe'), 60) ?: 'Mon groupe',
               $r['limit_min'], $r['sched_on'], $r['sched_start'], $r['sched_end'], $r['sched_days'], time()]);
        $m = addMember($db, $code, $name);
        out(status($db, $m, $day) + ['token' => $m['token']]);

    case 'join':
        $name = clean((string)($in['name'] ?? ''), 40);
        if ($name === '') fail('Prénom manquant');
        $code = strtoupper(clean((string)($in['code'] ?? ''), 8));
        $f = $db->prepare('SELECT COUNT(*) FROM sn_fails WHERE who = ?');
        $f->execute([$who]);
        if ((int)$f->fetchColumn() >= 30) fail('Trop d\'essais, réessaie dans une heure', 429);
        $g = $db->prepare('SELECT code FROM sn_groups WHERE code = ?');
        $g->execute([$code]);
        if (!$g->fetch()) {
            $db->prepare('INSERT INTO sn_fails (who, failed_at) VALUES (?, ?)')->execute([$who, time()]);
            fail('Aucun groupe avec ce code', 404);
        }
        $m = addMember($db, $code, $name);
        out(status($db, $m, $day) + ['token' => $m['token']]);

    case 'report':
        $m = member($db, $in);
        $minutes = max(0, min(24 * 60, (int)($in['minutes'] ?? 0)));
        $db->prepare('DELETE FROM sn_usage WHERE member_id = ? AND day = ?')->execute([$m['id'], $day]);
        $db->prepare('INSERT INTO sn_usage (member_id, day, minutes, updated_at) VALUES (?, ?, ?, ?)')
           ->execute([$m['id'], $day, $minutes, time()]);
        out(status($db, $m, $day));

    case 'status':
        out(status($db, member($db, $in), $day));

    case 'snitch':
        $m = member($db, $in);
        $app = clean((string)($in['app'] ?? 'une appli'), 60);
        event($db, $m, "a craqué sur $app");
        out(['ok' => true]);

    case 'rules':
        // N'importe quel membre peut changer les règles ; le groupe en est prévenu.
        $m = member($db, $in);
        $r = rules($in);
        $db->prepare('UPDATE sn_groups SET limit_min = ?, sched_on = ?, sched_start = ?, sched_end = ?, sched_days = ? WHERE code = ?')
           ->execute([$r['limit_min'], $r['sched_on'], $r['sched_start'], $r['sched_end'], $r['sched_days'], $m['group_code']]);
        $text = 'a changé les règles : ' . $r['limit_min'] . ' min par jour';
        if ($r['sched_on']) $text .= ', plage bloquée de ' . hhmm($r['sched_start']) . ' à ' . hhmm($r['sched_end']);
        event($db, $m, $text);
        out(status($db, $m, $day));

    case 'leave':
        $m = member($db, $in);
        // Le prénom disparaît aussi de l'historique d'activité.
        $db->prepare('DELETE FROM sn_events WHERE member_id = ?')->execute([$m['id']]);
        event($db, ['name' => 'Un membre'] + $m, 'a quitté le groupe');
        $db->prepare('DELETE FROM sn_members WHERE token = ?')->execute([$m['token']]);
        $db->prepare('DELETE FROM sn_usage WHERE member_id = ?')->execute([$m['id']]);
        out(['ok' => true]);

    default:
        fail('Action inconnue');
}
