-- VECTO approved additive schema. Current JDBC catalog is selected by the connection.
-- No schema prefix; no data rewrite. Existing core tables are FK prerequisites.
-- @column iva_registrazioni data_ricezione
ALTER TABLE `iva_registrazioni` ADD COLUMN `data_ricezione` DATE NULL;
-- @column iva_registrazioni data_competenza_detrazione
ALTER TABLE `iva_registrazioni` ADD COLUMN `data_competenza_detrazione` DATE NULL;
-- @column iva_regimi_veicoli identita_veicolo_verificata
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `identita_veicolo_verificata` BOOLEAN NOT NULL DEFAULT FALSE;
-- @column iva_regimi_veicoli provenienza_verificata
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `provenienza_verificata` BOOLEAN NOT NULL DEFAULT FALSE;
-- @column iva_regimi_veicoli mancata_detraibilita_documentata
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `mancata_detraibilita_documentata` BOOLEAN NOT NULL DEFAULT FALSE;
-- @column iva_regimi_veicoli tipologia_cedente
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `tipologia_cedente` VARCHAR(50) NULL;
-- @column iva_regimi_veicoli riferimento_prova
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `riferimento_prova` VARCHAR(500) NULL;
-- @column iva_regimi_veicoli attestazione
ALTER TABLE `iva_regimi_veicoli` ADD COLUMN `attestazione` VARCHAR(1000) NULL;

CREATE TABLE IF NOT EXISTS `iva_operazioni_idempotenti` (
 `id` BIGINT NOT NULL AUTO_INCREMENT,
 `ambito` VARCHAR(120) NOT NULL,
 `chiave` VARCHAR(128) NOT NULL,
 `hash_richiesta` CHAR(64) NOT NULL,
 `stato` VARCHAR(20) NOT NULL,
 `tipo_risposta` VARCHAR(255) NULL,
 `risposta_json` LONGTEXT NULL,
 `creata_il` TIMESTAMP NOT NULL,
 `completata_il` TIMESTAMP NULL,
 PRIMARY KEY (`id`),
 CONSTRAINT `uk_iva_idempotenza_ambito_chiave` UNIQUE (`ambito`,`chiave`)
);
-- @index iva_operazioni_idempotenti idx_iva_idempotenza_creata
CREATE INDEX `idx_iva_idempotenza_creata` ON `iva_operazioni_idempotenti` (`creata_il`);
CREATE TABLE IF NOT EXISTS `iva_prove_pagamento_documento` (
 `id` BIGINT NOT NULL AUTO_INCREMENT,
 `documento_id` BIGINT NOT NULL,
 `data_pagamento` DATE NOT NULL,
 `riferimento_transazione` VARCHAR(160) NOT NULL,
 `sha256_prova` CHAR(64) NOT NULL,
 `percorso_prova` VARCHAR(500) NOT NULL,
 `operatore` VARCHAR(150) NOT NULL,
 `creata_il` DATETIME(6) NOT NULL,
 PRIMARY KEY (`id`)
);
-- @index iva_prove_pagamento_documento idx_iva_prova_pagamento_doc
CREATE INDEX `idx_iva_prova_pagamento_doc` ON `iva_prove_pagamento_documento` (`documento_id`,`data_pagamento`);
CREATE TABLE IF NOT EXISTS `importazioni_zip_orphan_scan` (
 `id` BIGINT NOT NULL AUTO_INCREMENT,
 `operatore` VARCHAR(150) NOT NULL,
 `creata_il` DATETIME(6) NOT NULL,
 `oggetti_scansionati` INT NOT NULL,
 `riferimenti_db` INT NOT NULL,
 `candidati_orfani` INT NOT NULL,
 `report_sha256` CHAR(64) NOT NULL,
 `report_json` LONGTEXT NOT NULL,
 PRIMARY KEY (`id`)
);

CREATE TABLE IF NOT EXISTS `iva_riconciliazioni_acconti` (
 `id` BIGINT NOT NULL AUTO_INCREMENT,
 `riga_acconto_id` BIGINT NOT NULL, `riga_finale_id` BIGINT NOT NULL, `veicolo_id` BIGINT NOT NULL,
 `imponibile_allocato` DECIMAL(15,2) NOT NULL, `imposta_allocata` DECIMAL(15,2) NOT NULL,
 `hash_operazione` CHAR(64) NOT NULL, `creata_da` VARCHAR(150) NOT NULL, `creata_il` TIMESTAMP NOT NULL,
 PRIMARY KEY (`id`),
 CONSTRAINT `uk_iva_acconto_riga_finale` UNIQUE (`riga_acconto_id`,`riga_finale_id`),
 CONSTRAINT `uk_iva_acconto_hash` UNIQUE (`hash_operazione`),
 CONSTRAINT `fk_iva_acconto_riga` FOREIGN KEY (`riga_acconto_id`) REFERENCES `iva_registrazioni_righe`(`id`),
 CONSTRAINT `fk_iva_finale_riga` FOREIGN KEY (`riga_finale_id`) REFERENCES `iva_registrazioni_righe`(`id`)
);
-- @index iva_riconciliazioni_acconti idx_iva_acconto_veicolo
CREATE INDEX `idx_iva_acconto_veicolo` ON `iva_riconciliazioni_acconti` (`veicolo_id`);
-- @index iva_riconciliazioni_acconti idx_iva_acconto_finale
CREATE INDEX `idx_iva_acconto_finale` ON `iva_riconciliazioni_acconti` (`riga_finale_id`);

CREATE TABLE IF NOT EXISTS `iva_liquidazioni_rettifiche` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `liquidazione_id` BIGINT NOT NULL, `versione` INT NOT NULL,
 `periodo_dal` DATE NOT NULL, `periodo_al` DATE NOT NULL,
 `credito_precedente` DECIMAL(15,2) NOT NULL, `saldo` DECIMAL(15,2) NOT NULL,
 `importo_da_versare` DECIMAL(15,2) NOT NULL, `credito_da_riportare` DECIMAL(15,2) NOT NULL,
 `dati_snapshot` LONGTEXT NOT NULL, `hash_snapshot` CHAR(64) NOT NULL,
 `motivo` VARCHAR(1000) NOT NULL, `creata_da` VARCHAR(150) NOT NULL, `creata_il` TIMESTAMP NOT NULL,
 PRIMARY KEY (`id`),
 CONSTRAINT `fk_iva_liq_rettifica_base` FOREIGN KEY (`liquidazione_id`) REFERENCES `iva_liquidazioni_periodiche`(`id`),
 CONSTRAINT `uk_iva_liq_rettifica_versione` UNIQUE (`liquidazione_id`,`versione`)
);
-- @index iva_liquidazioni_rettifiche idx_iva_liq_rettifica_periodo
CREATE INDEX `idx_iva_liq_rettifica_periodo` ON `iva_liquidazioni_rettifiche` (`periodo_dal`,`periodo_al`);

CREATE TABLE IF NOT EXISTS `iva_differimenti_trimestrali` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `liquidazione_id` BIGINT NOT NULL, `liquidazione_riscossione_id` BIGINT NULL,
 `anno` INT NOT NULL, `trimestre` INT NOT NULL, `importo_periodo` DECIMAL(15,2) NOT NULL,
 `importo_riportato` DECIMAL(15,2) NOT NULL, `importo_aggregato` DECIMAL(15,2) NOT NULL,
 `importo_da_versare` DECIMAL(15,2) NOT NULL, `stato` VARCHAR(40) NOT NULL,
 `codice_tributo` VARCHAR(4) NULL, `scadenza` DATE NULL, `liquidazioni_origine_json` TEXT NULL,
 `hash_snapshot` CHAR(64) NOT NULL, `creato_da` VARCHAR(150) NOT NULL,
 `creato_il` TIMESTAMP NOT NULL, `modificato_il` TIMESTAMP NOT NULL, `versione` BIGINT NULL,
 PRIMARY KEY (`id`), CONSTRAINT `uk_iva_differimento_liquidazione` UNIQUE (`liquidazione_id`),
 CONSTRAINT `fk_iva_differimento_liquidazione` FOREIGN KEY (`liquidazione_id`) REFERENCES `iva_liquidazioni_periodiche`(`id`),
 CONSTRAINT `fk_iva_differimento_riscossione` FOREIGN KEY (`liquidazione_riscossione_id`) REFERENCES `iva_liquidazioni_periodiche`(`id`)
);
-- @index iva_differimenti_trimestrali idx_iva_differimento_anno_trimestre
CREATE INDEX `idx_iva_differimento_anno_trimestre` ON `iva_differimenti_trimestrali` (`anno`,`trimestre`);
-- @index iva_differimenti_trimestrali idx_iva_differimento_stato_scadenza
CREATE INDEX `idx_iva_differimento_stato_scadenza` ON `iva_differimenti_trimestrali` (`stato`,`scadenza`);

CREATE TABLE IF NOT EXISTS `iva_riconciliazioni_annuali` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `anno` INT NOT NULL,
 `saldo_dichiarazione` DECIMAL(15,2) NOT NULL, `acconto_dichiarato` DECIMAL(15,2) NOT NULL,
 `versamenti_periodici_dichiarati` DECIMAL(15,2) NOT NULL,
 `riferimento_dichiarazione` VARCHAR(500) NOT NULL, `hash_dichiarazione` CHAR(64) NOT NULL,
 `stato` VARCHAR(20) NOT NULL, `motivo_conferma` VARCHAR(1000) NULL,
 `confermata_da` VARCHAR(150) NULL, `confermata_il` TIMESTAMP NULL,
 `creata_da` VARCHAR(150) NOT NULL, `creata_il` TIMESTAMP NOT NULL, `modificata_il` TIMESTAMP NOT NULL,
 `versione` BIGINT NULL, `interessi_dichiarazione` DECIMAL(15,2) NULL,
 PRIMARY KEY (`id`), CONSTRAINT `uk_iva_riconciliazione_annuale_anno` UNIQUE (`anno`)
);
-- @index iva_riconciliazioni_annuali idx_iva_riconciliazione_annuale_stato
CREATE INDEX `idx_iva_riconciliazione_annuale_stato` ON `iva_riconciliazioni_annuali` (`stato`,`anno`);

CREATE TABLE IF NOT EXISTS `iva_proposte_f24` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `liquidazione_id` BIGINT NOT NULL,
 `chiave_idempotenza` VARCHAR(120) NOT NULL, `codice_tributo` VARCHAR(4) NOT NULL,
 `anno_riferimento` INT NOT NULL, `imposta_base` DECIMAL(15,2) NOT NULL, `interessi` DECIMAL(15,2) NOT NULL,
 `importo_totale` DECIMAL(15,2) NOT NULL, `hash_liquidazione` CHAR(64) NOT NULL,
 `creata_il` TIMESTAMP NOT NULL, `scadenza` DATE NULL,
 `acconto_6035_applicato` DECIMAL(15,2) NOT NULL DEFAULT 0.00,
 PRIMARY KEY (`id`), CONSTRAINT `fk_iva_proposte_f24_liquidazione` FOREIGN KEY (`liquidazione_id`) REFERENCES `iva_liquidazioni_periodiche`(`id`),
 CONSTRAINT `uk_iva_proposta_f24_idempotenza` UNIQUE (`chiave_idempotenza`)
);
-- @index iva_proposte_f24 idx_iva_proposta_f24_liquidazione
CREATE INDEX `idx_iva_proposta_f24_liquidazione` ON `iva_proposte_f24` (`liquidazione_id`);

CREATE TABLE IF NOT EXISTS `iva_proposte_f24_annuali` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `riconciliazione_annuale_id` BIGINT NULL,
 `anno_riferimento` INT NOT NULL, `anno_base_calcolo` INT NULL, `codice_tributo` VARCHAR(4) NOT NULL,
 `metodo_calcolo` VARCHAR(20) NOT NULL, `base_calcolo` DECIMAL(15,2) NOT NULL,
 `percentuale_calcolo` DECIMAL(5,2) NOT NULL, `importo_proposto` DECIMAL(15,2) NOT NULL,
 `importo_gia_versato` DECIMAL(15,2) NOT NULL, `riferimento_prova` VARCHAR(500) NOT NULL,
 `hash_prova` CHAR(64) NOT NULL, `chiave_idempotenza` VARCHAR(128) NOT NULL,
 `chiave_univoca_tributo` VARCHAR(32) NULL, `scadenza` DATE NOT NULL, `creata_il` TIMESTAMP NOT NULL,
 PRIMARY KEY (`id`), CONSTRAINT `uk_iva_proposta_f24_annuale_chiave` UNIQUE (`chiave_idempotenza`),
 CONSTRAINT `uk_iva_proposta_f24_annuale_tributo` UNIQUE (`chiave_univoca_tributo`),
 CONSTRAINT `fk_iva_proposta_f24_riconciliazione` FOREIGN KEY (`riconciliazione_annuale_id`) REFERENCES `iva_riconciliazioni_annuali`(`id`)
);
-- @index iva_proposte_f24_annuali idx_iva_proposta_f24_annuale_anno
CREATE INDEX `idx_iva_proposta_f24_annuale_anno` ON `iva_proposte_f24_annuali` (`anno_riferimento`,`codice_tributo`);

CREATE TABLE IF NOT EXISTS `importazioni_zip_batch` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `hash_archivio` CHAR(64) NOT NULL,
 `nome_originale` VARCHAR(255) NOT NULL, `dimensione_bytes` BIGINT NOT NULL,
 `percorso_archivio` VARCHAR(500) NOT NULL, `stato` VARCHAR(24) NOT NULL,
 `totale_voci` INT NOT NULL DEFAULT 0, `voci_completate` INT NOT NULL DEFAULT 0,
 `voci_errore` INT NOT NULL DEFAULT 0, `voci_ignorate` INT NOT NULL DEFAULT 0,
 `lease_token` CHAR(36) NULL, `lease_scade_il` TIMESTAMP NULL, `ultimo_errore` TEXT NULL,
 `creato_da` VARCHAR(150) NOT NULL, `creata_il` TIMESTAMP NOT NULL, `modificata_il` TIMESTAMP NOT NULL,
 `versione` BIGINT NULL, PRIMARY KEY (`id`),
 CONSTRAINT `uk_importazioni_zip_hash` UNIQUE (`hash_archivio`)
);
-- @index importazioni_zip_batch idx_importazioni_zip_stato
CREATE INDEX `idx_importazioni_zip_stato` ON `importazioni_zip_batch` (`stato`,`creata_il`);

CREATE TABLE IF NOT EXISTS `importazioni_zip_batch_voci` (
 `id` BIGINT NOT NULL AUTO_INCREMENT, `batch_id` BIGINT NOT NULL,
 `percorso_entry` VARCHAR(500) NOT NULL, `nome_originale` VARCHAR(255) NOT NULL,
 `sha256_entry` CHAR(64) NULL, `stato` VARCHAR(24) NOT NULL,
 `importazione_id` BIGINT NULL, `errore` TEXT NULL, `tentativi` INT NOT NULL DEFAULT 0,
 `creata_il` TIMESTAMP NOT NULL, `modificata_il` TIMESTAMP NOT NULL, `versione` BIGINT NULL,
 PRIMARY KEY (`id`), CONSTRAINT `uk_importazioni_zip_batch_percorso` UNIQUE (`batch_id`,`percorso_entry`),
 CONSTRAINT `fk_importazioni_zip_batch_voci_batch` FOREIGN KEY (`batch_id`) REFERENCES `importazioni_zip_batch`(`id`),
 CONSTRAINT `fk_importazioni_zip_batch_voci_importazione` FOREIGN KEY (`importazione_id`) REFERENCES `importazioni_documentali`(`id`)
);
-- @index importazioni_zip_batch_voci idx_importazioni_zip_voci_stato
CREATE INDEX `idx_importazioni_zip_voci_stato` ON `importazioni_zip_batch_voci` (`batch_id`,`stato`);
