-- VECTO - Diagnostica read-only dei movimenti veicolo orfani
-- Database atteso: gestionale-auto-prod
-- Preparato il: 26/12/2026
--
-- SCOPO
-- Identificare i record di movimenti_veicolo il cui veicolo_id non esiste
-- in auto, verificare gli eventuali riferimenti residui nelle permute e
-- confrontare la targa storica con le targhe attuali.
--
-- SICUREZZA
-- Tutte le istruzioni sono SELECT. Non eseguire UPDATE, DELETE, INSERT,
-- ALTER o altre operazioni di modifica durante questa diagnosi.
-- Eseguire prima in un client collegato al catalogo corretto e verificare
-- che il risultato di DATABASE() sia gestionale-auto-prod.
--
-- Nota: i confronti per targa sono solo indizi. Una targa può essere stata
-- modificata/riassegnata e non costituisce una chiave primaria affidabile.

-- 0. Verifica del catalogo selezionato.
SELECT DATABASE() AS database_corrente;

-- 1. Conteggio complessivo e dettaglio dei movimenti senza auto.
-- I campi selezionati sono quelli presenti nel DDL dell'inventario.
SELECT
    m.id,
    m.veicolo_id,
    m.veicolo_targa,
    m.tipo,
    m.categoria,
    m.data_movimento,
    m.importo,
    m.descrizione,
    m.fattura_id,
    m.stato,
    m.created_at
FROM movimenti_veicolo m
LEFT JOIN auto a
    ON a.id = m.veicolo_id
WHERE a.id IS NULL
ORDER BY m.id;

-- 2. Conteggio riepilogativo, per controllare che il numero corrisponda
-- ai cinque record rilevati nell'inventario iniziale.
SELECT COUNT(*) AS totale_movimenti_orfani
FROM movimenti_veicolo m
LEFT JOIN auto a
    ON a.id = m.veicolo_id
WHERE a.id IS NULL;

-- 3. Verifica se un movimento orfano è ancora referenziato da una permuta.
-- La relazione movimento di vendita è movimento_vendita_id.
SELECT
    m.id AS movimento_id,
    m.veicolo_id,
    m.veicolo_targa,
    m.tipo,
    m.categoria,
    m.data_movimento,
    m.importo,
    tp.id AS permuta_id,
    tp.auto_venduta_id,
    tp.auto_ricevuta_id,
    tp.movimento_vendita_id
FROM movimenti_veicolo m
LEFT JOIN auto a
    ON a.id = m.veicolo_id
LEFT JOIN transazioni_permuta tp
    ON tp.movimento_vendita_id = m.id
WHERE a.id IS NULL
ORDER BY m.id, tp.id;

-- 4. Ricerca di auto con targa uguale alla targa storica del movimento.
-- Un risultato è un possibile indizio di collegamento storico, non una
-- prova sufficiente per riallineare automaticamente veicolo_id.
SELECT
    m.id AS movimento_id,
    m.veicolo_id AS veicolo_id_orfano,
    m.veicolo_targa AS targa_storica_movimento,
    a.id AS possibile_auto_id,
    a.targa AS targa_auto_attuale
FROM movimenti_veicolo m
LEFT JOIN auto a_orfana
    ON a_orfana.id = m.veicolo_id
JOIN auto a
    ON UPPER(TRIM(a.targa)) = UPPER(TRIM(m.veicolo_targa))
WHERE a_orfana.id IS NULL
ORDER BY m.id, a.id;

-- 5. Riepilogo dei movimenti orfani per tipo/categoria.
-- Utile per distinguere movimenti di acquisto, vendita, costi e rettifiche.
SELECT
    m.tipo,
    m.categoria,
    COUNT(*) AS numero_movimenti,
    SUM(m.importo) AS importo_totale
FROM movimenti_veicolo m
LEFT JOIN auto a
    ON a.id = m.veicolo_id
WHERE a.id IS NULL
GROUP BY m.tipo, m.categoria
ORDER BY m.tipo, m.categoria;

-- 6. Verifica eventuali riferimenti a permute tramite auto venduta/ricevuta.
-- Mostra le permute che citano l'ID veicolo orfano in uno dei due ruoli.
SELECT
    m.id AS movimento_id,
    m.veicolo_id AS veicolo_id_orfano,
    m.veicolo_targa,
    tp.id AS permuta_id,
    tp.auto_venduta_id,
    tp.auto_ricevuta_id,
    tp.movimento_vendita_id
FROM movimenti_veicolo m
LEFT JOIN auto a
    ON a.id = m.veicolo_id
JOIN transazioni_permuta tp
    ON tp.auto_venduta_id = m.veicolo_id
    OR tp.auto_ricevuta_id = m.veicolo_id
WHERE a.id IS NULL
ORDER BY m.id, tp.id;

-- FINE: nessuna query di correzione è inclusa intenzionalmente.
-- Prima di qualsiasi intervento occorre classificare manualmente ogni
-- record, verificare documenti e cronologia e definire una strategia
-- esplicita di conservazione/rettifica.
