-- P0.3: additive evidence columns for vehicle margin regime.
-- Apply exactly once to isolated staging/future MySQL-TiDB schema after backup.
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN identita_veicolo_verificata BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN provenienza_verificata BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN mancata_detraibilita_documentata BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN tipologia_cedente VARCHAR(50) NULL;
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN riferimento_prova VARCHAR(500) NULL;
ALTER TABLE gestionale_auto.iva_regimi_veicoli
    ADD COLUMN attestazione VARCHAR(1000) NULL;
