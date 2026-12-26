-- VECTO / TiDB: inventario READ-ONLY dello schema gestionale_auto
-- Non esegue modifiche. Usare un account con soli privilegi SELECT.
-- Eseguire in un client SQL collegato al database di produzione in sola lettura.
-- Non condividere credenziali, URL con password, token o righe contenenti dati personali.

SELECT DATABASE() AS database_corrente;

-- 1) Tabelle e viste, dimensioni indicative e motore.
SELECT TABLE_NAME, TABLE_TYPE, ENGINE, TABLE_ROWS,
       DATA_LENGTH, INDEX_LENGTH, CREATE_TIME, UPDATE_TIME
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = 'gestionale_auto'
ORDER BY TABLE_TYPE, TABLE_NAME;

-- 2) Colonne, tipi, nullability, default ed extra.
SELECT TABLE_NAME, ORDINAL_POSITION, COLUMN_NAME, COLUMN_TYPE,
       IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = 'gestionale_auto'
ORDER BY TABLE_NAME, ORDINAL_POSITION;

-- 3) Primary key, unique key e foreign key dichiarate.
SELECT tc.TABLE_NAME, tc.CONSTRAINT_NAME, tc.CONSTRAINT_TYPE,
       kcu.COLUMN_NAME, kcu.ORDINAL_POSITION,
       kcu.REFERENCED_TABLE_NAME, kcu.REFERENCED_COLUMN_NAME
FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
LEFT JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
  ON kcu.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA
 AND kcu.TABLE_NAME = tc.TABLE_NAME
 AND kcu.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
WHERE tc.TABLE_SCHEMA = 'gestionale_auto'
ORDER BY tc.TABLE_NAME, tc.CONSTRAINT_TYPE, tc.CONSTRAINT_NAME, kcu.ORDINAL_POSITION;

-- 4) Indici.
SELECT TABLE_NAME, INDEX_NAME, NON_UNIQUE, SEQ_IN_INDEX,
       COLUMN_NAME, COLLATION, CARDINALITY, INDEX_TYPE
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = 'gestionale_auto'
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;

-- 5) Genera una SELECT COUNT(*) esatta per ogni tabella base.
-- Copiare ed eseguire le query restituite; non esegue SQL dinamico.
SELECT CONCAT(
  'SELECT ''', REPLACE(TABLE_NAME, '''', ''''''),
  ''' AS nome_tabella, COUNT(*) AS righe_esatte FROM `gestionale_auto`.`',
  REPLACE(TABLE_NAME, '`', '``'), '`;'
) AS query_count_da_eseguire
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = 'gestionale_auto'
  AND TABLE_TYPE = 'BASE TABLE'
ORDER BY TABLE_NAME;

-- 6) Genera SHOW CREATE TABLE per ottenere il DDL effettivo.
-- Copiare ed eseguire le istruzioni restituite; non esegue SQL dinamico.
SELECT CONCAT(
  'SHOW CREATE TABLE `gestionale_auto`.`',
  REPLACE(TABLE_NAME, '`', '``'), '`;'
) AS query_ddl_da_eseguire
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = 'gestionale_auto'
  AND TABLE_TYPE = 'BASE TABLE'
ORDER BY TABLE_NAME;

-- 7) Verifica di integrità: questa query restituisce solo il numero di allegati
-- con documento mancante, se le colonne/tabelle esistono come da mapping JPA.
SELECT COUNT(*) AS allegati_senza_documento
FROM `gestionale_auto`.`admin_documenti_allegati` a
LEFT JOIN `gestionale_auto`.`admin_documenti` d ON d.id = a.documento_id
WHERE d.id IS NULL;

-- 8) Importazioni che dichiarano stato REGISTRATA ma non hanno documento collegato.
SELECT COUNT(*) AS importazioni_registrate_senza_documento
FROM `gestionale_auto`.`importazioni_documentali` i
LEFT JOIN `gestionale_auto`.`admin_documenti` d ON d.id = i.documento_id
WHERE i.stato = 'REGISTRATA' AND d.id IS NULL;

-- 9) Hash duplicati già presenti nella coda (da valutare, non cancellare).
SELECT sha256, COUNT(*) AS occorrenze
FROM `gestionale_auto`.`importazioni_documentali`
WHERE sha256 IS NOT NULL AND sha256 <> ''
GROUP BY sha256
HAVING COUNT(*) > 1
ORDER BY occorrenze DESC;

-- 10) Movimenti veicolo non collegati a un'auto esistente.
-- Il mapping attuale usa veicolo_id come campo scalare, non una FK JPA.
SELECT COUNT(*) AS movimenti_senza_auto
FROM `gestionale_auto`.`movimenti_veicolo` m
LEFT JOIN `gestionale_auto`.`auto` a ON a.id = m.veicolo_id
WHERE a.id IS NULL;
