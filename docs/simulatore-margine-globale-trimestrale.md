# Simulatore margine globale trimestrale – PR 1

## Perimetro e sicurezza
Endpoint stateless `POST /api/contabilita/simulazioni/margine-globale-trimestrale`. Non usa repository, entity JPA, transazioni o storage. Non crea conti, causali, periodi o prima nota. Tutte le causali restituite sono bozze con `autocontabilizza=false`. Input esclusivamente sintetico.

## Ipotesi tecniche
- Tutte le vetture incluse sono già state classificate come ammissibili al regime del margine globale.
- La scrittura acquisto propone provvisoriamente Dare stock veicoli; questa scelta presuppone inventario permanente ed è solo un modello di anteprima finché il commercialista non decide tra inventario permanente/periodico e criterio di valutazione.
- Trimestre solare; importi lordi a centesimi; aliquota passata esplicitamente, senza default.
- Margine = vendite lorde - acquisti lordi ammessi - spese di riparazione/accessorie ammesse nel trimestre.
- Le spese ammesse richiedono tipo RIPARAZIONE/ACCESSORIA, flag esplicito e veicolo collegato. Altre spese escluse dal calcolo e segnalate.
- Margine negativo: riporto positivo al trimestre successivo. Margine positivo dopo il riporto: IVA inclusa = margine × aliquota / (100 + aliquota); imponibile = margine - IVA.
- Vendite contabilizzate al lordo; assestamento trimestrale: Dare ricavi per l'IVA inclusa nel margine, Avere IVA margine.
- Note credito riducono la massa acquisti/vendite; note debito la incrementano.
- L'importo spese in scrittura è lordo; detraibilità IVA delle spese non determinata.
- Conti e periodi sono oggetti di input sintetici, validati in memoria; il flag periodoAperto è un'attestazione del chiamante, non una lettura di un periodo persistito.

## Test
Coperti margine positivo/negativo, riporto, acquisti senza vendite, vendite senza acquisti, spese ammesse/escluse, nota credito, duplicati, periodo chiuso, quadratura e batch sintetico 50. Non è introdotto H2 perché il percorso non deve avere persistenza: i test unitari dimostrano l'assenza di repository e scritture. Non è stata modificata la UI in questa PR.

## Limiti
Non calcola liquidazione IVA completa, esportazioni/cessioni assimilate, rettifiche complesse, detraibilità delle spese, scarico magazzino o saldi iniziali. L'ammissibilità legale delle spese e delle vetture, aliquota e metodo di riporto devono essere confermati dal commercialista.
