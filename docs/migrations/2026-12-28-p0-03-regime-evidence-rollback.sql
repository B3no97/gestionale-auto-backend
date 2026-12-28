-- Rollback P0.3 evidence columns.
-- Export evidence first: dropping these columns deletes their persisted values.
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN attestazione;
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN riferimento_prova;
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN tipologia_cedente;
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN mancata_detraibilita_documentata;
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN provenienza_verificata;
ALTER TABLE gestionale_auto.iva_regimi_veicoli DROP COLUMN identita_veicolo_verificata;
