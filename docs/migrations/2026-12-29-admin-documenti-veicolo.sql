-- Optional link from administrative documents to inventory vehicles.
-- MySQL 8.0+ (InnoDB) compatible.
-- TiDB: FOREIGN KEY enforcement is GA from v8.5.0; on earlier versions it is
-- experimental (v6.6-v8.4) or ineffective (before v6.6). Verify cluster version
-- before applying. This migration has NOT been executed against any database.
-- The referenced auto.id is BIGINT; keep veicolo_id nullable for existing documents.
ALTER TABLE gestionale_auto.admin_documenti
    ADD COLUMN veicolo_id BIGINT NULL;

CREATE INDEX idx_admin_documenti_veicolo
    ON gestionale_auto.admin_documenti (veicolo_id);

ALTER TABLE gestionale_auto.admin_documenti
    ADD CONSTRAINT fk_admin_documenti_veicolo
    FOREIGN KEY (veicolo_id) REFERENCES gestionale_auto.auto(id);
