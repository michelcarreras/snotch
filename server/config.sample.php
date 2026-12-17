<?php
// Copie ce fichier en config.php (il n'est pas versionné) et garde seulement ce qui te sert.
return [
    // MySQL : sans ces trois lignes, le serveur crée une base SQLite dans data/.
    'dsn'  => 'mysql:host=xxxxx.mysql.db;dbname=xxxxx;charset=utf8mb4',
    'user' => 'xxxxx',
    'pass' => 'xxxxx',
    // Mot de passe de la page stats.php (10 caractères au moins). Sans lui, la page reste fermée.
    'stats_password' => 'xxxxx',
];
