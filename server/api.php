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

try {
    require __DIR__ . '/db.php';
} catch (Exception $e) {
    fail('Base de données indisponible', 500);
}

const INVITE_TTL = 12 * 3600;
// Garde-fous contre le remplissage de la base.
const MAX_CREATE_PER_HOUR = 10;
const MAX_MEMBERS = 50;
const MAX_ICONS = 200;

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
    if (!$m) {
        $r = $db->prepare('SELECT 1 FROM sn_removed WHERE token = ?');
        $r->execute([(string)($in['token'] ?? '')]);
        fail($r->fetchColumn() ? 'Tu as été retiré de ce groupe' : 'Tu ne fais plus partie de ce groupe', 403);
    }
    return $m;
}

/** Le plus ancien membre du groupe : le seul qui peut en retirer un autre. */
function eldest(PDO $db, string $code): string {
    $st = $db->prepare('SELECT id FROM sn_members WHERE group_code = ? ORDER BY joined_at, id LIMIT 1');
    $st->execute([$code]);
    return (string)$st->fetchColumn();
}

/** Efface un membre et ses données ; [$text] reste dans l'historique, sans son prénom. */
function dropMember(PDO $db, array $m, array $by, string $text): void {
    $db->prepare('DELETE FROM sn_events WHERE member_id = ?')->execute([$m['id']]);
    event($db, $by, $text);
    $db->prepare('DELETE FROM sn_members WHERE token = ?')->execute([$m['token']]);
    $db->prepare('DELETE FROM sn_usage WHERE member_id = ?')->execute([$m['id']]);
}

function addMember(PDO $db, string $code, string $name): array {
    $m = ['token' => bin2hex(random_bytes(16)), 'id' => rid(10), 'group_code' => $code, 'name' => $name, 'joined_at' => time()];
    $db->prepare('INSERT INTO sn_members (token, id, group_code, name, joined_at) VALUES (?, ?, ?, ?, ?)')
       ->execute(array_values($m));
    event($db, $m, 'a rejoint le groupe');
    return $m;
}

/**
 * Règles envoyées par l'appli : limite et plage horaire (minutes depuis minuit, bits lundi..dimanche).
 * limit_min : 0 = toujours bloqué, -1 = pas de temps par jour (seulement avec une plage).
 * per_member : 1 = la limite vaut pour chacun, 0 = temps commun. null si l'appli ne l'envoie pas (version ancienne).
 */
function rules(array $in): array {
    $minutes = function ($v, int $def): int { return is_numeric($v) ? max(0, min(24 * 60 - 1, (int)$v)) : $def; };
    $lowest = empty($in['sched_on']) ? 0 : -1;
    return [
        'limit_min' => max($lowest, min(24 * 60, (int)($in['limit_min'] ?? 120))),
        'per_member' => isset($in['per_member']) ? (empty($in['per_member']) ? 0 : 1) : null,
        'sched_on' => empty($in['sched_on']) ? 0 : 1,
        'sched_start' => $minutes($in['sched_start'] ?? null, 22 * 60),
        'sched_end' => $minutes($in['sched_end'] ?? null, 7 * 60),
        'sched_days' => max(0, min(127, (int)($in['sched_days'] ?? 127))),
        'sched_times' => isset($in['sched_times']) ? times($in['sched_times']) : null,
    ];
}

/**
 * Heures jour par jour, « début-fin » de lundi à dimanche ; vide quand tous les jours ont les mêmes
 * (sched_start, sched_end) ou si la valeur est mal formée.
 */
function times($v): string {
    $m = '(?:1[0-3]\d\d|14[0-3]\d|[1-9]?\d{1,2})';
    return is_string($v) && preg_match('/^' . $m . '-' . $m . '(?:,' . $m . '-' . $m . '){6}$/D', $v) ? $v : '';
}

/**
 * Choix d'applis envoyé par l'appli : 'watched' (applis surveillées), 'all' (tout le téléphone) ou
 * 'some' (une sélection), avec les noms des applis concernées. null si l'appli ne l'envoie pas (version ancienne).
 */
function scope(array $in): ?array {
    $mode = $in['scope'] ?? null;
    if (!in_array($mode, ['watched', 'all', 'some'], true)) return null;
    $apps = [];
    if ($mode !== 'all' && is_array($in['apps'] ?? null)) {
        foreach ($in['apps'] as $a) {
            if (!is_string($a)) continue;
            $a = clean($a, 40);
            if ($a !== '' && !in_array($a, $apps, true)) $apps[] = $a;
            if (count($apps) >= 40) break;
        }
    }
    $json = json_encode($apps, JSON_UNESCAPED_UNICODE);
    while (strlen($json) > 2000) { array_pop($apps); $json = json_encode($apps, JSON_UNESCAPED_UNICODE); }
    return ['scope' => $mode, 'apps' => $json];
}

function saveScope(PDO $db, array $m, array $s): void {
    $db->prepare('UPDATE sn_members SET scope = ?, apps = ? WHERE token = ?')->execute([$s['scope'], $s['apps'], $m['token']]);
}

/** « Instagram, TikTok et 3 autres » pour l'historique, qui garde 160 caractères. */
function appList(array $apps): string {
    if (!$apps) return 'aucune appli';
    $shown = array_slice($apps, 0, 3);
    $rest = count($apps) - count($shown);
    return implode(', ', $shown) . ($rest > 0 ? ' et ' . $rest . ' autre' . ($rest > 1 ? 's' : '') : '');
}

function hhmm(int $m): string { return sprintf('%02d:%02d', intdiv($m, 60), $m % 60); }

function event(PDO $db, array $m, string $text): void {
    $db->prepare('INSERT INTO sn_events (id, group_code, member_id, name, text, created_at) VALUES (?, ?, ?, ?, ?, ?)')
       ->execute([rid(12), $m['group_code'], $m['id'], $m['name'], $text, time()]);
}

function status(PDO $db, array $m, string $day): array {
    $g = $db->prepare('SELECT code, name, limit_min, per_member, sched_on, sched_start, sched_end, sched_days, sched_times, invite, invite_until
        FROM sn_groups WHERE code = ?');
    $g->execute([$m['group_code']]);
    $group = $g->fetch();
    if (!$group) fail('Groupe introuvable', 404);
    foreach (['limit_min', 'per_member', 'sched_on', 'sched_start', 'sched_end', 'sched_days', 'invite_until'] as $k) $group[$k] = (int)$group[$k];
    // Code d'invitation en cours, visible par tous les membres ; vide s'il a expiré.
    if ($group['invite_until'] <= time()) { $group['invite'] = ''; $group['invite_until'] = 0; }

    $st = $db->prepare('SELECT m.id, m.name, m.scope, m.apps, COALESCE(u.minutes, 0) AS minutes, COALESCE(u.craved, 0) AS craved
        FROM sn_members m LEFT JOIN sn_usage u ON u.member_id = m.id AND u.day = ?
        WHERE m.group_code = ? ORDER BY m.joined_at, m.id');
    $st->execute([$day, $m['group_code']]);
    $members = array_map(function ($r) {
        $r['minutes'] = (int)$r['minutes'];
        $r['craved'] = (int)$r['craved'];
        $apps = json_decode((string)$r['apps'], true);
        $r['apps'] = is_array($apps) ? $apps : [];
        return $r;
    }, $st->fetchAll());

    $ev = $db->prepare('SELECT member_id AS member, name, text, created_at AS at FROM sn_events
        WHERE group_code = ? ORDER BY created_at DESC LIMIT 20');
    $ev->execute([$m['group_code']]);
    $events = array_map(function ($r) { $r['at'] = (int)$r['at']; return $r; }, $ev->fetchAll());

    return ['me' => $m['id'], 'admin' => eldest($db, $m['group_code']) === $m['id'], 'group' => $group, 'members' => $members, 'events' => $events];
}

$day = preg_match('/^\d{4}-\d{2}-\d{2}$/', $in['day'] ?? '') ? $in['day'] : date('Y-m-d');

switch ($action) {
    case 'create':
        $name = clean((string)($in['name'] ?? ''), 40);
        if ($name === '') fail('Prénom manquant');
        $creator = hash('sha256', 'create:' . ($_SERVER['REMOTE_ADDR'] ?? ''));
        $f = $db->prepare('SELECT COUNT(*) FROM sn_fails WHERE who = ?');
        $f->execute([$creator]);
        if ((int)$f->fetchColumn() >= MAX_CREATE_PER_HOUR) fail('Trop de groupes créés, réessaie dans une heure', 429);
        $db->prepare('INSERT INTO sn_fails (who, failed_at) VALUES (?, ?)')->execute([$creator, time()]);
        $code = rid(6);
        $r = rules($in);
        $db->prepare('INSERT INTO sn_groups (code, name, limit_min, per_member, sched_on, sched_start, sched_end, sched_days, sched_times, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)')
           ->execute([$code, clean((string)($in['group_name'] ?? 'Mon groupe'), 60) ?: 'Mon groupe',
               $r['limit_min'], $r['per_member'] ?? 0, $r['sched_on'], $r['sched_start'], $r['sched_end'], $r['sched_days'], $r['sched_times'] ?? '', time()]);
        $m = addMember($db, $code, $name);
        out(status($db, $m, $day) + ['token' => $m['token']]);

    case 'join':
        $name = clean((string)($in['name'] ?? ''), 40);
        if ($name === '') fail('Prénom manquant');
        $code = strtoupper(clean((string)($in['code'] ?? ''), 8));
        $f = $db->prepare('SELECT COUNT(*) FROM sn_fails WHERE who = ?');
        $f->execute([$who]);
        if ((int)$f->fetchColumn() >= 30) fail('Trop d\'essais, réessaie dans une heure', 429);
        // Seul un code d'invitation encore valable permet d'entrer ; le code du groupe ne sert plus.
        $g = $db->prepare("SELECT code FROM sn_groups WHERE invite = ? AND invite <> '' AND invite_until > ?");
        $g->execute([$code, time()]);
        $group = $g->fetch();
        if (!$group) {
            $db->prepare('INSERT INTO sn_fails (who, failed_at) VALUES (?, ?)')->execute([$who, time()]);
            fail('Code inconnu ou expiré. Demande un nouveau code à un membre du groupe.', 404);
        }
        $c = $db->prepare('SELECT COUNT(*) FROM sn_members WHERE group_code = ?');
        $c->execute([$group['code']]);
        if ((int)$c->fetchColumn() >= MAX_MEMBERS) fail('Ce groupe est complet', 403);
        $m = addMember($db, $group['code'], $name);
        out(status($db, $m, $day) + ['token' => $m['token']]);

    case 'report':
        // Le temps total du jour, le nombre de craquages et les noms des applis qui comptent : jamais le temps par appli.
        $m = member($db, $in);
        if ($s = scope($in)) saveScope($db, $m, $s);
        $minutes = max(0, min(24 * 60, (int)($in['minutes'] ?? 0)));
        $craved = max(0, min(999, (int)($in['craved'] ?? 0)));
        $db->prepare('DELETE FROM sn_usage WHERE member_id = ? AND day = ?')->execute([$m['id'], $day]);
        $db->prepare('INSERT INTO sn_usage (member_id, day, minutes, craved, updated_at) VALUES (?, ?, ?, ?, ?)')
           ->execute([$m['id'], $day, $minutes, $craved, time()]);
        out(status($db, $m, $day));

    case 'invite':
        // Nouveau code valable 12 h ; il remplace le précédent, qui cesse aussitôt de marcher.
        $m = member($db, $in);
        $invite = rid(6);
        $db->prepare('UPDATE sn_groups SET invite = ?, invite_until = ? WHERE code = ?')
           ->execute([$invite, time() + INVITE_TTL, $m['group_code']]);
        out(status($db, $m, $day));

    case 'status':
        out(status($db, member($db, $in), $day));

    case 'snitch':
        // Le nom de l'appli n'est ni demandé ni gardé, même si une ancienne version l'envoie.
        $m = member($db, $in);
        event($db, $m, 'a craqué');
        out(['ok' => true]);

    case 'rules':
        // N'importe quel membre peut changer les règles ; le groupe en est prévenu.
        $m = member($db, $in);
        $r = rules($in);
        // Une ancienne version de l'appli n'envoie pas per_member : on garde le choix du groupe.
        if ($r['per_member'] === null) {
            $q = $db->prepare('SELECT per_member FROM sn_groups WHERE code = ?');
            $q->execute([$m['group_code']]);
            $r['per_member'] = (int)$q->fetchColumn();
        }
        // De même pour les heures par jour : on les garde tant que cette ancienne version n'a pas touché à la plage.
        if ($r['sched_times'] === null) {
            $q = $db->prepare('SELECT sched_start, sched_end, sched_days, sched_times FROM sn_groups WHERE code = ?');
            $q->execute([$m['group_code']]);
            $old = $q->fetch();
            $same = $old && (int)$old['sched_start'] === $r['sched_start'] && (int)$old['sched_end'] === $r['sched_end']
                && (int)$old['sched_days'] === $r['sched_days'];
            $r['sched_times'] = $same ? (string)$old['sched_times'] : '';
        }
        $db->prepare('UPDATE sn_groups SET limit_min = ?, per_member = ?, sched_on = ?, sched_start = ?, sched_end = ?, sched_days = ?, sched_times = ? WHERE code = ?')
           ->execute([$r['limit_min'], $r['per_member'], $r['sched_on'], $r['sched_start'], $r['sched_end'], $r['sched_days'], $r['sched_times'], $m['group_code']]);
        $parts = [];
        if ($r['limit_min'] >= 0) $parts[] = $r['limit_min'] . ' min par jour' . ($r['per_member'] ? ' pour chacun' : ' en commun');
        if ($r['sched_on']) $parts[] = $r['sched_times'] !== '' ? 'plage bloquée, horaires selon le jour'
            : 'plage bloquée de ' . hhmm($r['sched_start']) . ' à ' . hhmm($r['sched_end']);
        $text = 'a changé les règles : ' . implode(', ', $parts);
        event($db, $m, $text);
        out(status($db, $m, $day));

    case 'scope':
        // Chacun choisit les applis qui comptent pour lui dans ce groupe ; le groupe en est prévenu.
        $m = member($db, $in);
        $s = scope($in);
        if (!$s) fail('Choix d\'applis manquant');
        saveScope($db, $m, $s);
        $apps = json_decode($s['apps'], true);
        if ($s['scope'] === 'all') $text = 'limite désormais tout son téléphone';
        elseif ($s['scope'] === 'watched') $text = 'limite désormais ses applis surveillées : ' . appList($apps);
        else $text = 'limite désormais : ' . appList($apps);
        event($db, $m, mb_substr($text, 0, 160));
        out(status($db, $m, $day));

    case 'icons_put':
        // Icônes (PNG en base64, 8 ko au plus) des applis que ce membre fait compter ; ce sont des icônes
        // publiques d'applis, rangées par nom et partagées dans le groupe.
        $m = member($db, $in);
        $n = 0;
        $count = $db->prepare('SELECT COUNT(*) FROM sn_icons WHERE group_code = ?');
        $known = $db->prepare('SELECT COUNT(*) FROM sn_icons WHERE group_code = ? AND name_key = ?');
        foreach ((array)($in['icons'] ?? []) as $name => $png) {
            if (++$n > 40) break;
            $key = mb_strtolower(clean((string)$name, 80));
            if ($key === '' || !is_string($png) || strlen($png) > 8000 || !preg_match('/^[A-Za-z0-9+\/=]+$/', $png)) continue;
            $known->execute([$m['group_code'], $key]);
            $count->execute([$m['group_code']]);
            if (!$known->fetchColumn() && (int)$count->fetchColumn() >= MAX_ICONS) continue;
            $db->prepare('DELETE FROM sn_icons WHERE group_code = ? AND name_key = ?')->execute([$m['group_code'], $key]);
            $db->prepare('INSERT INTO sn_icons (group_code, name_key, png, updated_at) VALUES (?, ?, ?, ?)')
               ->execute([$m['group_code'], $key, $png, time()]);
        }
        out(['ok' => true]);

    case 'icons_get':
        $m = member($db, $in);
        $icons = [];
        $q = $db->prepare('SELECT png FROM sn_icons WHERE group_code = ? AND name_key = ?');
        $n = 0;
        foreach ((array)($in['names'] ?? []) as $name) {
            if (++$n > 40) break;
            $key = mb_strtolower(clean((string)$name, 80));
            $q->execute([$m['group_code'], $key]);
            if ($png = $q->fetchColumn()) $icons[(string)$name] = $png;
        }
        out(['icons' => (object)$icons]);

    case 'leave':
        $m = member($db, $in);
        // Le prénom disparaît aussi de l'historique d'activité.
        dropMember($db, $m, ['name' => 'Un membre'] + $m, 'a quitté le groupe');
        // Plus personne : le groupe n'est plus joignable, on efface tout.
        if (eldest($db, $m['group_code']) === '') {
            foreach (['sn_events', 'sn_icons'] as $t) $db->prepare("DELETE FROM $t WHERE group_code = ?")->execute([$m['group_code']]);
            $db->prepare('DELETE FROM sn_groups WHERE code = ?')->execute([$m['group_code']]);
        }
        out(['ok' => true]);

    case 'kick':
        $m = member($db, $in);
        if (eldest($db, $m['group_code']) !== $m['id']) fail('Seul le membre le plus ancien peut retirer quelqu\'un', 403);
        $q = $db->prepare('SELECT * FROM sn_members WHERE group_code = ? AND id = ?');
        $q->execute([$m['group_code'], (string)($in['member'] ?? '')]);
        $other = $q->fetch();
        if (!$other || $other['id'] === $m['id']) fail('Membre introuvable', 404);
        $db->prepare('INSERT INTO sn_removed (token, removed_at) VALUES (?, ?)')->execute([$other['token'], time()]);
        dropMember($db, $other, $m, 'a retiré un membre');
        // La personne retirée connaît peut-être le code d'invitation en cours.
        $db->prepare("UPDATE sn_groups SET invite = '', invite_until = 0 WHERE code = ?")->execute([$m['group_code']]);
        out(status($db, $m, $day));

    default:
        fail('Action inconnue');
}
