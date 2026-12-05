<?php
/**
 * Copy this file to config.php and fill in Agora credentials
 * (same App ID / Certificate as chatroom Call API settings).
 */
return [
    // Agora App ID and App Certificate from Agora Console / chatroom admin
    'agora_app_id' => 'YOUR_AGORA_APP_ID',
    'agora_app_certificate' => 'YOUR_AGORA_APP_CERTIFICATE',

    // Public base URL of this fczcaster folder (no trailing slash required)
    // Example: https://www.friendchatzone.com/fczcaster
    'public_base_url' => 'https://www.friendchatzone.com/fczcaster',

    // Invite lifetime in seconds (default 2 hours)
    'invite_ttl_seconds' => 7200,

    // Agora token lifetime in seconds
    'token_ttl_seconds' => 7200,

    // Max concurrent guests in one invite room (1 = classic 1-to-1, 5 = group).
    // Dropped guests free a slot so another person can join (up to this cap).
    'max_guests' => 5,

    // Abuse protection for "create" (each create mints an Agora host token on your bill).
    'create_window_seconds' => 600,
    'create_max_per_window' => 20,

    // Optional shared secret the app must send as "appKey" on create ('' = off).
    'app_key' => '',
];
