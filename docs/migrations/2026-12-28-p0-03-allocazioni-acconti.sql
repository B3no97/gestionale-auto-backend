-- P0.3 — immutable allocation ledger for TD02/TD03 advance invoice rows.
-- Documentation only: not executed on TiDB or any production database.
CREATE TABLE gestionale_auto.iva_riconciliazioni_acconti (
    id BIGINT NOT NULL AUTO_INCREMENT,
    riga_acconto_id BIGINT NOT NULL,
    riga_finale_id BIGINT NOT NULL,
    veicolo_id BIGINT NOT NULL,
    imponibile_allocato DECIMAL(15,2) NOT NULL,
    imposta_allocata DECIMAL(15,2) NOT NULL,
    hash_operazione CHAR(64) NOT NULL,
    creata_da VARCHAR(150) NOT NULL,
    creata_il TIMESTAMP NOT NULL,
    CONSTRAINT pk_iva_riconciliazioni_acconti PRIMARY KEY (id),
    CONSTRAINT uk_iva_acconto_riga_finale UNIQUE (riga_acconto_id,riga_finale_id),
    CONSTRAINT uk_iva_acconto_hash UNIQUE (hash_operazione),
    CONSTRAINT fk_iva_acconto_riga FOREIGN KEY (riga_acconto_id) REFERENCES gestionale_auto.iva_registrazioni_righe(id),
    CONSTRAINT fk_iva_finale_riga FOREIGN KEY (riga_finale_id) REFERENCES gestionale_auto.iva_registrazioni_righe(id)
);
CREATE INDEX idx_iva_acconto_veicolo ON gestionale_auto.iva_riconciliazioni_acconti(veicolo_id);
CREATE INDEX idx_iva_acconto_finale ON gestionale_auto.iva_riconciliazioni_acconti(riga_finale_id);
