# P0.3 — allocazioni acconti TD02/TD03

La tabella additiva conserva le allocazioni per coppia riga-acconto/riga-fattura-finale,
veicolo, imponibile e imposta. Il vincolo univoco impedisce di duplicare la stessa coppia;
l'hash impedisce il replay della medesima operazione. La somma già allocata viene
verificata contro sia il residuo della riga sorgente sia quello della riga finale.
Più acconti possono confluire sulla stessa riga finale; una singola riga acconto può
essere allocata parzialmente su più righe finali.

L'endpoint richiede registrazioni validate/contabilizzate, direzione uguale, tipo
TD02/TD03 in sorgente e TD01/TD24/TD25 in destinazione, aliquota/Natura uguali,
veicolo uguale alla revisione confermata su entrambe le righe e regime veicolo validato.

IMPORTANTE: questo ledger è il livello di riconciliazione. Non rende ancora la fattura
finale liquidabile: il blocco TD02/TD03 resta attivo finché la sottrazione delle quote
allocate non è integrata nel calcolo del registro IVA e finché tutte le righe acconto
non sono riconciliate integralmente. Nessuna riga originaria viene sovrascritta.
