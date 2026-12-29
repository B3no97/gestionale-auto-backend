-- Rollback for admin_documenti.veicolo_id.
ALTER TABLE gestionale_auto.admin_documenti
    DROP FOREIGN KEY fk_admin_documenti_veicolo;

DROP INDEX idx_admin_documenti_veicolo
    ON gestionale_auto.admin_documenti;

ALTER TABLE gestionale_auto.admin_documenti
    DROP COLUMN veicolo_id;
