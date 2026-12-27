# Collaudo end-to-end IVA TEST — H2 isolato

## Sicurezza e perimetro

Questa suite è un collaudo di servizi reali su H2 (`create-drop`) e transazione di test con rollback. Non usa `DATABASE_URL`, TiDB, Render, storage, credenziali runtime o dati delle 50 fatture. Non introduce tabelle o colonne: Hibernate crea lo schema effimero H2 dal modello già esistente.

Ogni documento ha numero `TEST-` e descrizione di test. Il test verifica i conteggi iniziali a zero e, dopo il rollback, verifica di nuovo a zero documenti, veicoli, regimi veicolo, configurazione, registrazioni ed eventi, operazioni margine ed eventi, liquidazioni, F24, esempi di apprendimento e prima nota.

La conferma campione scrive esclusivamente nella tabella già esistente degli esempi di apprendimento H2 e mantiene `applicato=false`. Non attiva regole, non modifica documenti, veicoli o movimenti. La fixture di collaudo preimposta `liquidazioneAggregataApprovata=true` sui documenti del percorso principale per esercitare i servizi a valle; una regressione separata verifica che senza quel flag la validazione venga bloccata.

## Percorso coperto

1. Crea fixture sintetiche strutturate (snapshot equivalente a XML) per acquisto N5, riparazione, vendita N5, Subito, commercialista e carburante.
2. Crea veicolo TEST e regime margine globale con documento di acquisto collegato.
3. Conferma un campione N5 come `admin` con attestazioni sintetiche, verifica fingerprint idempotente e non-applicazione.
4. Genera bozze IVA dai riepiloghi e classifica esplicitamente ogni riga; valida le registrazioni TEST e verifica progressivi acquisti/vendite.
5. Crea e valida operazioni margine ACQUISTO, RIPARAZIONE e VENDITA; verifica progressivi separati e duplicato bloccato.
6. Verifica registro ordinario: base acquisti €400, IVA acquisti €88, detraibile €74,80.
7. Calcola e conferma la liquidazione margine TEST: corrispettivi €5.000 - acquisti €3.600 - riparazioni €300 = margine €1.100; IVA inclusa nel margine al 22% €198,36.
8. Crea e conferma la liquidazione IVA T3 TEST con credito iniziale €50: saldo €73,56.
9. Crea e annulla un movimento F24 TEST con codice 6033, solo dopo liquidazione TEST confermata; nessuna trasmissione o pagamento.
10. Verifica duplicati, periodo chiuso, annullamento bozza, storno registrazione e operazione, archiviazione soft di documenti TEST non più collegati ad attività attive.
11. Verifica esplicitamente che una registrazione con righe IVA e senza `liquidazioneAggregataApprovata=true` non possa essere validata.

## Numeri attesi

| Voce | Importo |
|---|---:|
| Margine lordo sintetico | €1.100,00 |
| IVA margine 22% | €198,36 |
| IVA acquisti ordinari | €88,00 |
| IVA detraibile (Subito 100%, commercialista 100%, carburante 40%) | €74,80 |
| Credito iniziale TEST | €50,00 |
| Saldo bozza T3 | €73,56 |
| Maggiorazione 1% sul debito netto | €0,74 |
| F24 proposto T3 | Codice 6033 · €74,30 |

Le percentuali 100%/40% sono ipotesi di fixture esclusivamente sintetiche per verificare la matematica e i controlli; non costituiscono classificazione o detraibilità suggerita per documenti reali. Il calcolo 6033/1% è già coperto anche dalla suite frontend `iva-f24-proposta.spec.ts` e viene richiamato nello scenario UI TEST.

## Limiti dichiarati

- Il test usa snapshot sintetici già strutturati: non simula l'OCR/estrazione da file XML reale né l'upload Storage.
- Il test usa i servizi reali e i repository H2, non l'intero stack HTTP/MockMvc né il runtime Render.
- Il pannello UI TEST è un simulatore client-side in memoria: zero chiamate API e zero scritture.
- Le liquidazioni e l'F24 del test sono record H2 reversibili; nessun adempimento reale è confermato.
- Non è autorizzata alcuna operazione sulle 50 fatture reali finché Muse non conclude la verifica del campione e degli scarti.
