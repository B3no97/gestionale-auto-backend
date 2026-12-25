package com.example.gestionale_auto.iva.model;

public enum TipoOperazioneMargineIva {
    ACQUISTO,
    VENDITA,
    RIPARAZIONE,
    SPESA_ACCESSORIA_ACQUISTO,
    /**
     * Valore legacy non più validabile: va riclassificato come spesa inerente all'acquisto
     * oppure registrato tra i costi ordinari, se riferito alla vendita o all'attività generale.
     */
    SPESA_ACCESSORIA,
    RETTIFICA_ACQUISTO,
    RETTIFICA_VENDITA
}
