-- PROPOSTA NON APPLICATA. File documentale fuori da db/migration: richiede gate schema esplicito.
CREATE TABLE gestionale_auto.tesoreria_partite (
  id BIGINT NOT NULL AUTO_INCREMENT,
  documento_id BIGINT NOT NULL,
  anagrafica_id BIGINT NOT NULL,
  tipo VARCHAR(16) NOT NULL,
  numero_rata INT NOT NULL DEFAULT 1,
  data_scadenza DATE NULL,
  importo_originario DECIMAL(15,2) NOT NULL,
  valuta CHAR(3) NOT NULL DEFAULT 'EUR',
  stato VARCHAR(16) NOT NULL DEFAULT 'APERTA',
  versione BIGINT NOT NULL DEFAULT 0,
  creato_il TIMESTAMP(6) NOT NULL,
  modificato_il TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_tesoreria_partita_documento_rata UNIQUE (documento_id, numero_rata),
  CONSTRAINT fk_tesoreria_partita_documento FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id),
  CONSTRAINT fk_tesoreria_partita_anagrafica FOREIGN KEY (anagrafica_id) REFERENCES gestionale_auto.admin_anagrafiche(id),
  INDEX idx_tesoreria_partita_scadenza (data_scadenza, stato),
  INDEX idx_tesoreria_partita_anagrafica (anagrafica_id, stato)
) ENGINE=InnoDB;

CREATE TABLE gestionale_auto.tesoreria_movimenti_finanziari (
  id BIGINT NOT NULL AUTO_INCREMENT,
  anagrafica_id BIGINT NOT NULL,
  tipo VARCHAR(16) NOT NULL,
  data_movimento DATE NOT NULL,
  importo DECIMAL(15,2) NOT NULL,
  valuta CHAR(3) NOT NULL DEFAULT 'EUR',
  riferimento VARCHAR(160) NULL,
  chiave_idempotenza VARCHAR(100) NOT NULL,
  stato VARCHAR(16) NOT NULL DEFAULT 'REGISTRATO',
  versione BIGINT NOT NULL DEFAULT 0,
  creato_il TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_tesoreria_movimento_idempotenza UNIQUE (chiave_idempotenza),
  CONSTRAINT fk_tesoreria_movimento_anagrafica FOREIGN KEY (anagrafica_id) REFERENCES gestionale_auto.admin_anagrafiche(id),
  INDEX idx_tesoreria_movimento_data (data_movimento, stato),
  INDEX idx_tesoreria_movimento_anagrafica (anagrafica_id)
) ENGINE=InnoDB;

CREATE TABLE gestionale_auto.tesoreria_allocazioni_pagamento (
  id BIGINT NOT NULL AUTO_INCREMENT,
  movimento_id BIGINT NOT NULL,
  partita_id BIGINT NOT NULL,
  importo DECIMAL(15,2) NOT NULL,
  chiave_idempotenza VARCHAR(100) NOT NULL,
  utente_creazione VARCHAR(100) NOT NULL,
  motivo VARCHAR(500) NULL,
  creato_il TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_tesoreria_allocazione_movimento_partita UNIQUE (movimento_id, partita_id),
  CONSTRAINT uk_tesoreria_allocazione_idempotenza UNIQUE (chiave_idempotenza),
  CONSTRAINT fk_tesoreria_allocazione_movimento FOREIGN KEY (movimento_id) REFERENCES gestionale_auto.tesoreria_movimenti_finanziari(id),
  CONSTRAINT fk_tesoreria_allocazione_partita FOREIGN KEY (partita_id) REFERENCES gestionale_auto.tesoreria_partite(id),
  INDEX idx_tesoreria_allocazione_partita (partita_id)
) ENGINE=InnoDB;
