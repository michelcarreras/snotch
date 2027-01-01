<?php
/*
 * Snotch – ouverture de la base et mise à jour du schéma, partagées par api.php et stats.php.
 * Définit $config, $dsn et $db.
 */

$configFile = __DIR__ . '/config.php';
$config = file_exists($configFile) ? require $configFile : [];
// Base créée quand l'appli s'appelait TP Tempus Fugit : reprise si elle existe déjà.
$oldDb = __DIR__ . '/data/tempus-fugit.sqlite';
$defaultDb = file_exists($oldDb) ? $oldDb : __DIR__ . '/data/snotch.sqlite';
$dsn = $config['dsn'] ?? ('sqlite:' . $defaultDb);

if (strpos($dsn, 'sqlite:') === 0) {
    $dir = dirname(substr($dsn, 7));
    if (!is_dir($dir)) mkdir($dir, 0755, true);
}
// Lève une exception si la base est injoignable : à l'appelant de répondre.
$db = new PDO($dsn, $config['user'] ?? null, $config['pass'] ?? null, [
    PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
    PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
]);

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

// Heures de la plage jour par jour, quand elles diffèrent (« début-fin » de lundi à dimanche).
try {
    $db->query('SELECT sched_times FROM sn_groups LIMIT 1');
} catch (Exception $e) {
    $db->exec("ALTER TABLE sn_groups ADD COLUMN sched_times VARCHAR(100) NOT NULL DEFAULT ''");
}

// 1.5 : on ne rejoint plus qu'avec un code d'invitation valable 12 h, et le groupe ne voit plus
// que le temps total et le nombre de craquages de chacun, jamais le nom d'une appli.
try {
    $db->query('SELECT invite FROM sn_groups LIMIT 1');
} catch (Exception $e) {
    $db->exec("ALTER TABLE sn_groups ADD COLUMN invite VARCHAR(8) NOT NULL DEFAULT ''");
    $db->exec('ALTER TABLE sn_groups ADD COLUMN invite_until INT NOT NULL DEFAULT 0');
}
try {
    $db->query('SELECT craved FROM sn_usage LIMIT 1');
} catch (Exception $e) {
    $db->exec('ALTER TABLE sn_usage ADD COLUMN craved INT NOT NULL DEFAULT 0');
    // Les noms d'applis déjà enregistrés disparaissent de l'historique.
    $db->exec("UPDATE sn_events SET text = 'a craqué' WHERE text LIKE 'a craqué%'");
}

// 1.6 : chaque membre choisit les applis qui comptent dans le groupe (ses applis surveillées, tout
// le téléphone ou une sélection). Les autres voient ce choix et les noms de ces applis, jamais le temps par appli.
try {
    $db->query('SELECT scope FROM sn_members LIMIT 1');
} catch (Exception $e) {
    $db->exec("ALTER TABLE sn_members ADD COLUMN scope VARCHAR(10) NOT NULL DEFAULT ''");
    $db->exec("ALTER TABLE sn_members ADD COLUMN apps VARCHAR(2000) NOT NULL DEFAULT ''");
}

// 1.8 : la limite du groupe est soit un temps commun (0), soit la même limite pour chaque membre (1).
try {
    $db->query('SELECT per_member FROM sn_groups LIMIT 1');
} catch (Exception $e) {
    $db->exec('ALTER TABLE sn_groups ADD COLUMN per_member INT NOT NULL DEFAULT 0');
}

// 1.7 : icônes des applis choisies, envoyées par le téléphone de chaque membre (petits PNG), pour que
// les autres les voient même s'ils n'ont pas l'appli. Rangées par groupe et par nom d'appli.
$db->exec('CREATE TABLE IF NOT EXISTS sn_icons (
    group_code VARCHAR(8) NOT NULL, name_key VARCHAR(80) NOT NULL, png TEXT NOT NULL, updated_at INT NOT NULL,
    PRIMARY KEY (group_code, name_key))');

// Membres retirés par le plus ancien du groupe : leur appli doit l'apprendre pour oublier le groupe et ses règles.
$db->exec('CREATE TABLE IF NOT EXISTS sn_removed (token VARCHAR(40) PRIMARY KEY, removed_at INT NOT NULL)');
