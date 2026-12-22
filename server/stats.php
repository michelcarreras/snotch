<?php
/*
 * Snotch – statistiques anonymes du mode groupe, pour l'éditeur.
 * Seulement des chiffres agrégés tirés de la base des groupes : aucun prénom, aucun code, aucun nom de groupe.
 * Protégé par le mot de passe 'stats_password' de config.php (fichier non versionné).
 */

header('Content-Type: text/html; charset=utf-8');
header('X-Robots-Tag: noindex');
header('Cache-Control: no-store');

function h($s): string { return htmlspecialchars((string)$s, ENT_QUOTES, 'UTF-8'); }

function page(string $body): void {
    echo '<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8">'
        . '<meta name="viewport" content="width=device-width, initial-scale=1">'
        . '<meta name="robots" content="noindex"><title>Snotch – statistiques</title><style>'
        . 'body{font:16px/1.5 -apple-system,"Segoe UI",Roboto,sans-serif;color:#1c1b18;background:#f4f1ea;margin:0}'
        . 'main{max-width:760px;margin:0 auto;padding:28px 20px 60px}'
        . 'h1{font:700 30px Georgia,serif;margin:0 0 4px}h2{font-size:13px;letter-spacing:.08em;text-transform:uppercase;color:#77736a;margin:34px 0 8px}'
        . 'p.note{color:#77736a;margin:0}table{border-collapse:collapse;width:100%}'
        . 'td,th{text-align:left;padding:6px 10px 6px 0;border-bottom:1px solid #d9d4c7;font-variant-numeric:tabular-nums}'
        . 'td:first-child{white-space:nowrap}th{font-weight:600}td.n,th.n{text-align:right}'
        . '.big{display:flex;flex-wrap:wrap;gap:28px}.big div{min-width:120px}.big b{display:block;font:700 34px Georgia,serif}'
        . 'form{margin-top:24px}input{font:inherit;padding:10px;border:1px solid #d9d4c7;background:#fff}'
        . 'button{font:inherit;padding:10px 18px;border:0;background:#e4572e;color:#fff;cursor:pointer}'
        . '.err{color:#e4572e}</style></head><body><main>' . $body . '</main></body></html>';
    exit;
}

try {
    require __DIR__ . '/db.php';
} catch (Exception $e) {
    http_response_code(500);
    page('<h1>Statistiques</h1><p class="err">Base de données indisponible.</p>');
}

$password = (string)($config['stats_password'] ?? '');
if (strlen($password) < 10) {
    http_response_code(403);
    page('<h1>Statistiques</h1><p>Page désactivée. Pour l\'ouvrir, ajoute dans <code>config.php</code> une ligne '
        . '<code>\'stats_password\' => \'…\'</code> (10 caractères au moins).</p>');
}

// Connexion par mot de passe, gardée en session. 10 essais ratés par heure et par adresse.
session_name('snotch_stats');
session_set_cookie_params(['httponly' => true, 'samesite' => 'Strict', 'secure' => !empty($_SERVER['HTTPS'])]);
session_start();
$who = hash('sha256', 'stats:' . ($_SERVER['REMOTE_ADDR'] ?? ''));
$db->prepare('DELETE FROM sn_fails WHERE failed_at < ?')->execute([time() - 3600]);
$error = '';
if (isset($_POST['logout'])) {
    $_SESSION = [];
    session_destroy();
    header('Location: ' . strtok($_SERVER['REQUEST_URI'], '?'));
    exit;
}
if (isset($_POST['password'])) {
    $f = $db->prepare('SELECT COUNT(*) FROM sn_fails WHERE who = ?');
    $f->execute([$who]);
    if ((int)$f->fetchColumn() >= 10) {
        $error = 'Trop d\'essais. Réessaie dans une heure.';
    } elseif (hash_equals($password, (string)$_POST['password'])) {
        session_regenerate_id(true);
        $_SESSION['ok'] = true;
        header('Location: ' . strtok($_SERVER['REQUEST_URI'], '?'));
        exit;
    } else {
        $db->prepare('INSERT INTO sn_fails (who, failed_at) VALUES (?, ?)')->execute([$who, time()]);
        $error = 'Mot de passe incorrect.';
    }
}
if (empty($_SESSION['ok'])) {
    page('<h1>Statistiques</h1><form method="post"><input type="password" name="password" placeholder="Mot de passe" autofocus required> '
        . '<button>Entrer</button>' . ($error ? '<p class="err">' . h($error) . '</p>' : '') . '</form>');
}

// ---------- chiffres ----------

function one(PDO $db, string $sql, array $args = []) {
    $st = $db->prepare($sql);
    $st->execute($args);
    return $st->fetchColumn();
}
function median(array $v) {
    if (!$v) return null;
    sort($v);
    $n = count($v);
    return $n % 2 ? $v[intdiv($n, 2)] : ($v[$n / 2 - 1] + $v[$n / 2]) / 2;
}
function dur($min): string {
    if ($min === null) return '–';
    $min = (int)round($min);
    return $min < 60 ? "$min min" : intdiv($min, 60) . ' h ' . sprintf('%02d', $min % 60);
}
function hhmm(int $m): string { return sprintf('%02d:%02d', intdiv($m, 60), $m % 60); }
function bucket(array $values, array $edges): array {
    // $edges : [libellé => borne haute incluse] ; la dernière borne vaut null (sans limite).
    $out = array_fill_keys(array_keys($edges), 0);
    foreach ($values as $v) foreach ($edges as $label => $max) {
        if ($max === null || $v <= $max) { $out[$label]++; break; }
    }
    return $out;
}
function rows(array $counts, int $total): string {
    $html = '';
    foreach ($counts as $label => $n) {
        $pct = $total ? round(100 * $n / $total) . ' %' : '–';
        $html .= '<tr><td>' . h($label) . '</td><td class="n">' . $n . '</td><td class="n">' . $pct . '</td></tr>';
    }
    return $html;
}

$now = time();
$groups = $db->query('SELECT g.code, g.limit_min, g.per_member, g.sched_on, g.sched_start, g.sched_end, g.invite_until, g.created_at,
    (SELECT COUNT(*) FROM sn_members m WHERE m.group_code = g.code) AS members FROM sn_groups g')->fetchAll();
$nGroups = count($groups);
$sizes = array_map(function ($g) { return (int)$g['members']; }, $groups);
$nMembers = array_sum($sizes);
$empty = count(array_filter($sizes, function ($n) { return $n === 0; }));
$limits = array_map(function ($g) { return (int)$g['limit_min']; }, array_filter($groups, function ($g) { return $g['members'] > 0 && $g['limit_min'] >= 0; }));
$withSched = array_filter($groups, function ($g) { return $g['members'] > 0 && $g['sched_on']; });
$invites = count(array_filter($groups, function ($g) use ($now) { return (int)$g['invite_until'] > $now; }));
$newMembers7 = (int)one($db, 'SELECT COUNT(*) FROM sn_members WHERE joined_at > ?', [$now - 7 * 86400]);
$newGroups7 = count(array_filter($groups, function ($g) use ($now) { return (int)$g['created_at'] > $now - 7 * 86400; }));

// 14 derniers jours : membres qui ont envoyé leur temps, temps par membre, craquages, groupes au-delà de leur limite.
$days = [];
for ($i = 0; $i < 14; $i++) $days[] = date('Y-m-d', $now - $i * 86400);
$usage = $db->prepare('SELECT u.day, u.minutes, u.craved, m.group_code FROM sn_usage u
    JOIN sn_members m ON m.id = u.member_id WHERE u.day >= ?');
$usage->execute([end($days)]);
$byDay = [];
foreach ($usage->fetchAll() as $u) $byDay[$u['day']][] = $u;
$limitOf = [];
$each = [];
foreach ($groups as $g) { $limitOf[$g['code']] = (int)$g['limit_min']; $each[$g['code']] = (bool)$g['per_member']; }
$events = $db->prepare("SELECT created_at FROM sn_events WHERE text LIKE 'a craqué%' AND created_at >= ?");
$events->execute([strtotime(end($days))]);
$cravesByDay = [];
foreach ($events->fetchAll(PDO::FETCH_COLUMN) as $t) {
    $d = date('Y-m-d', (int)$t);
    $cravesByDay[$d] = ($cravesByDay[$d] ?? 0) + 1;
}
$daily = '';
$active7 = [];
foreach ($days as $i => $d) {
    $list = $byDay[$d] ?? [];
    $mins = array_map(function ($u) { return (int)$u['minutes']; }, $list);
    $perGroup = [];
    foreach ($list as $u) {
        $c = $u['group_code'];
        // Même limite pour chacun : c'est le plus gros consommateur qui dit si elle est dépassée.
        $perGroup[$c] = ($each[$c] ?? false) ? max($perGroup[$c] ?? 0, (int)$u['minutes']) : ($perGroup[$c] ?? 0) + (int)$u['minutes'];
    }
    $over = 0;
    foreach ($perGroup as $code => $total) if (isset($limitOf[$code]) && $limitOf[$code] >= 0 && $total >= $limitOf[$code]) $over++;
    // Craquages : le compteur envoyé par l'appli (1.5 et plus), sinon les événements « a craqué ».
    $craved = max(array_sum(array_map(function ($u) { return (int)$u['craved']; }, $list)), $cravesByDay[$d] ?? 0);
    if ($i < 7) $active7[] = count($list);
    $daily .= '<tr><td>' . h(strftime_fr($d)) . '</td><td class="n">' . count($list) . '</td>'
        . '<td class="n">' . ($mins ? dur(array_sum($mins) / count($mins)) : '–') . '</td>'
        . '<td class="n">' . dur(median($mins)) . '</td>'
        . '<td class="n">' . $craved . '</td>'
        . '<td class="n">' . ($perGroup ? $over . ' / ' . count($perGroup) : '–') . '</td></tr>';
}
function strftime_fr(string $day): string {
    $t = strtotime($day);
    $j = ['dim.', 'lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.'][(int)date('w', $t)];
    return $j . ' ' . date('d/m', $t);
}

$schedCounts = [];
foreach ($withSched as $g) {
    $k = hhmm((int)$g['sched_start']) . ' → ' . hhmm((int)$g['sched_end']);
    $schedCounts[$k] = ($schedCounts[$k] ?? 0) + 1;
}
arsort($schedCounts);
$active = count(array_filter($groups, function ($g) { return $g['members'] > 0; }));

// ---------- page ----------

$html = '<h1>Statistiques</h1><p class="note">Chiffres agrégés du mode groupe, sans prénom ni code. '
    . 'Mis à jour à chaque visite (' . date('d/m/Y H:i') . ').</p>';
$html .= '<div class="big" style="margin-top:22px">'
    . '<div><b>' . $nGroups . '</b>groupes' . ($empty ? " dont $empty vides" : '') . '</div>'
    . '<div><b>' . $nMembers . '</b>membres</div>'
    . '<div><b>' . ($active7 ? number_format(array_sum($active7) / 7, 1, ',', '') : 0) . '</b>membres actifs par jour (7 j)</div>'
    . '<div><b>' . $invites . '</b>invitations valables</div></div>';
$html .= '<p class="note" style="margin-top:14px">Sur 7 jours : ' . $newGroups7 . ' groupe(s) créé(s), ' . $newMembers7 . ' arrivée(s).</p>';

$html .= '<h2>Taille des groupes</h2><table><tr><th>Membres</th><th class="n">Groupes</th><th class="n">Part</th></tr>'
    . rows(bucket(array_filter($sizes), ['1' => 1, '2' => 2, '3 à 5' => 5, '6 à 10' => 10, 'plus de 10' => null]), $nGroups - $empty)
    . '</table><p class="note">Moyenne : ' . ($nGroups - $empty ? number_format($nMembers / ($nGroups - $empty), 1, ',', '') : '–') . ' membre(s) par groupe.</p>';

$html .= '<h2>Limite choisie</h2><table><tr><th>Limite par jour</th><th class="n">Groupes</th><th class="n">Part</th></tr>'
    . rows(bucket($limits, ['0 (tout bloqué)' => 0, '30 min ou moins' => 30, '31 min à 1 h' => 60, '1 h à 2 h' => 120, '2 h à 3 h' => 180, 'plus de 3 h' => null]), count($limits))
    . '</table><p class="note">Médiane : ' . dur(median($limits)) . '. Même limite pour chacun : '
    . count(array_filter($groups, function ($g) { return $g['members'] > 0 && $g['per_member']; })) . ' groupe(s) sur ' . $active . '.</p>';

$html .= '<h2>Plages horaires</h2><p>' . count($withSched) . ' groupe(s) sur ' . $active . ' ont une plage bloquée.</p>';
if ($schedCounts) {
    $html .= '<table><tr><th>Plage</th><th class="n">Groupes</th><th class="n">Part</th></tr>' . rows(array_slice($schedCounts, 0, 8, true), count($withSched)) . '</table>';
}

$html .= '<h2>14 derniers jours</h2><table><tr><th>Jour</th><th class="n">Membres actifs</th><th class="n">Temps moyen</th>'
    . '<th class="n">Temps médian</th><th class="n">Craquages</th><th class="n">Groupes au-delà de leur limite</th></tr>' . $daily . '</table>'
    . '<p class="note">Temps : total du jour sur les applis surveillées, par membre ayant envoyé son temps.</p>';

$html .= '<form method="post"><button name="logout" value="1" style="background:#1c1b18">Se déconnecter</button></form>';
page($html);
