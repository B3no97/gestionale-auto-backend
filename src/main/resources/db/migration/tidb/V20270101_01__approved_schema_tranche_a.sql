-- Tranche A: approved additive objects only. No schema prefix: JDBC connection selects current catalog.
-- Existing tables are prerequisites; no existing data is rewritten.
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
