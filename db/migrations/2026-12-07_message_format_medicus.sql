-- VHP DDS UI: add MEDICUSCSV (Medicus IM1 bulk data extract, first version) to an existing message format list.
--
-- Run against the config database (the one CONFIG_JDBC_URL points at), after 2026-11-25_message_formats.sql:
--   mysql -h <host> -u <user> -p config < 2026-12-07_message_format_medicus.sql
--
-- 2026-11-25_message_formats.sql now includes MEDICUSCSV, but it only inserts the row when there is none, so a config
-- DB set up before 2026-12-07 needs this. Safe to re-run: it does nothing if MEDICUSCSV is already in the list.
-- MySQL rewrites the JSON in its own layout; the content is unchanged apart from the new entry.

UPDATE config
SET config_data = JSON_ARRAY_APPEND(config_data, '$', JSON_OBJECT(
        'format', 'MEDICUSCSV',
        'description', 'Medicus IM1 bulk data extract (first version, 2026-12-07)',
        'sftpReader', TRUE,
        'transform', TRUE))
WHERE app_id = 'global'
  AND config_id = 'message_formats'
  AND NOT JSON_CONTAINS(config_data, JSON_OBJECT('format', 'MEDICUSCSV'));

-- Check:
--   SELECT config_data FROM config WHERE app_id = 'global' AND config_id = 'message_formats';
