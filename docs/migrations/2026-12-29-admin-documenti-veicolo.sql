-- Optional link from administrative documents to inventory vehicles.
-- MySQL 8 / TiDB MySQL-compatible DDL. Execute only after backup and schema review.
ALTER TABLE gestionale_auto.admin_documenti
    ADD COLUMN veicolo_id BIGINT NULL;

ALTER TABLE gestionale_auto.admin_documenti
    ADD CONSTRAINT fk_admin_documenti_veicolo
    FOREIGN KEY (veicolo_id) REFERENCES gestionale_auto.auto(id);

CREATE INDEX idx_admin_documenti_veicolo
    ON gestionale_auto.admin_documenti (veicolo_id);
