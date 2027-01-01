package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ImportazioneDocumentoServiceTest {
    private final ImportazioneDocumentoService service =
        new ImportazioneDocumentoService(mock(AmministrazioneService.class));

    @Test
    void leggeCampiPrincipaliERigheDaFatturaPaXml() throws Exception {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:FatturaElettronica xmlns:p="http://ivaservizi.agenziaentrate.gov.it/docs/xsd/fatture/v1.2">
              <FatturaElettronicaHeader>
                <CedentePrestatore>
                  <DatiAnagrafici>
                    <IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>01234567890</IdCodice></IdFiscaleIVA>
                    <Anagrafica><Denominazione>Fornitore Test</Denominazione></Anagrafica>
                  </DatiAnagrafici>
                  <Sede><Indirizzo>Via Roma</Indirizzo><CAP>38062</CAP><Comune>Arco</Comune><Provincia>TN</Provincia><Nazione>IT</Nazione></Sede>
                </CedentePrestatore>
                <CessionarioCommittente>
                  <DatiAnagrafici><Anagrafica><Denominazione>Cliente Test</Denominazione></Anagrafica></DatiAnagrafici>
                  <Sede><Indirizzo>Via Verdi</Indirizzo><CAP>38100</CAP><Comune>Trento</Comune><Nazione>IT</Nazione></Sede>
                </CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento>
                  <TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-12-24</Data>
                  <Numero>15/2026</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento>
                  <Causale>Test fattura</Causale>
                </DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Ricambio auto</Descrizione>
                    <Quantita>2.00</Quantita><PrezzoUnitario>50.00</PrezzoUnitario><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA>
                  </DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo>
                </DatiBeniServizi>
                <DatiPagamento><DettaglioPagamento><ModalitaPagamento>MP05</ModalitaPagamento>
                  <DataScadenzaPagamento>2027-01-24</DataScadenzaPagamento><ImportoPagamento>122.00</ImportoPagamento>
                </DettaglioPagamento></DatiPagamento>
              </FatturaElettronicaBody>
            </p:FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "fattura.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        ImportazionePreview preview = service.analizza(file);

        assertEquals("XML_FATTURAPA", preview.formato());
        assertEquals("15/2026", preview.campiDocumento().get("numero"));
        assertEquals("2026-12-24", preview.campiDocumento().get("data"));
        assertEquals("Fornitore Test", preview.cedentePrestatore().get("denominazione"));
        assertEquals("01234567890", preview.cedentePrestatore().get("partitaIva"));
        assertEquals("100.00", preview.campiDocumento().get("imponibile"));
        assertEquals("22.00", preview.campiDocumento().get("imposta"));
        assertEquals("122.00", preview.campiDocumento().get("totale"));
        assertEquals(1, preview.righe().size());
        assertEquals("Ricambio auto", preview.righe().get(0).get("descrizione"));
        assertEquals("100.00", preview.riepiloghiIva().get(0).get("imponibile"));
        assertEquals("122.00", preview.pagamenti().get(0).get("importo"));
        assertEquals("DA_VERIFICARE", preview.campiDocumento().get("direzioneSuggerita"));
        assertTrue(preview.campiDocumento().containsKey("xmlCompleto"));
        assertFalse(preview.avvisi().stream().anyMatch(a -> a.contains("namespace FatturaPA")));
    }


    @Test
    void leggeFatturaPaConNamespaceDefaultSenzaWarning() throws Exception {
        String xml = """
            <FatturaElettronica xmlns="http://ivaservizi.agenziaentrate.gov.it/docs/xsd/fatture/v1.2">
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>01234567890</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>Prova Default</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><Anagrafica><Denominazione>Cliente</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2027-01-01</Data><Numero>PROVA-DEFAULT</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        ImportazionePreview preview = service.analizza(new MockMultipartFile("file", "default.xml", "application/xml",
            xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals("PROVA-DEFAULT", preview.campiDocumento().get("numero"));
        assertEquals("Prova Default", preview.cedentePrestatore().get("denominazione"));
        assertEquals("01234567890", preview.cedentePrestatore().get("partitaIva"));
        assertEquals("100.00", preview.campiDocumento().get("imponibile"));
        assertEquals("22.00", preview.campiDocumento().get("imposta"));
        assertEquals("122.00", preview.campiDocumento().get("totale"));
        assertFalse(preview.avvisi().stream().anyMatch(a -> a.contains("namespace FatturaPA")));
    }

    @Test
    void namespaceAssenteRestaEsplicitamenteSegnalatoMaIValoriSonoEstratti() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader>
              <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>01234567890</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>Prova Senza Namespace</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
            </FatturaElettronicaHeader><FatturaElettronicaBody>
              <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2027-01-01</Data><Numero>PROVA-NO-NS</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
              <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo>
              </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        ImportazionePreview preview = service.analizza(new MockMultipartFile("file", "no-namespace.xml", "application/xml",
            xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals("PROVA-NO-NS", preview.campiDocumento().get("numero"));
        assertEquals("Prova Senza Namespace", preview.cedentePrestatore().get("denominazione"));
        assertEquals("01234567890", preview.cedentePrestatore().get("partitaIva"));
        assertEquals("100.00", preview.campiDocumento().get("imponibile"));
        assertEquals("22.00", preview.campiDocumento().get("imposta"));
        assertEquals("122.00", preview.campiDocumento().get("totale"));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("namespace FatturaPA")));
    }

    @Test
    void riconosceLaDirezioneConLaPartitaIvaDiMcAuto() throws Exception {
        String xml = """
            <FatturaElettronica>
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>02774460204</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>M&amp;C Auto SNC</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>01234567890</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>Cliente</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody><DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-12-24</Data><Numero>V-1</Numero></DatiGeneraliDocumento></DatiGenerali>
              <DatiBeniServizi><DatiRiepilogo><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi></FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "vendita.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview preview = service.analizza(file);
        assertEquals("VENDITA", preview.campiDocumento().get("direzioneSuggerita"));
        assertEquals("FATTURA_VENDITA", preview.tipoSuggerito());
    }

    @Test
    void generaPdfDiVerificaConPaginePerXmlOriginale() throws Exception {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12">
              <FatturaElettronicaHeader>
                <CedentePrestatore><Denominazione>Società di prova €</Denominazione></CedentePrestatore>
              </FatturaElettronicaHeader>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "fattura.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        byte[] pdfBytes = service.generaPdfVerificaXml(file);

        assertTrue(pdfBytes.length > 100);
        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            assertEquals(1, pdf.getNumberOfPages());
            assertEquals("Copia di consultazione XML FatturaPA", pdf.getDocumentInformation().getTitle());
        }
    }

    @Test
    void pdfRiportaValoriEsattiECampiNonPrevisti() throws Exception {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12">
              <FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Numero>15/A</Numero></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><PrezzoUnitario>250.00000000</PrezzoUnitario><CampoNuovo>XYZ123</CampoNuovo></DettaglioLinee></DatiBeniServizi>
              </FatturaElettronicaBody>
              <Extra><Nota>ABC987</Nota></Extra>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "fattura.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        try (PDDocument pdf = Loader.loadPDF(service.generaPdfVerificaXml(file))) {
            String testo = new PDFTextStripper().getText(pdf);
            for (String atteso : new String[]{"15/A", "250.00000000", "XYZ123", "ABC987"}) {
                assertTrue(testo.contains(atteso), atteso);
            }
            assertFalse(testo.contains("<"));
        }
    }

    @Test
    void estraeScontiTotaliERitenuteDaUnSoloBody() throws Exception {
        String corpo = """
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-12-01</Data><Numero>%s</Numero>
                  <DatiRitenuta><ImportoRitenuta>20.00</ImportoRitenuta></DatiRitenuta></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DettaglioLinee><Descrizione>Voce</Descrizione>
                    <ScontoMaggiorazione><Tipo>SC</Tipo><Percentuale>10.00</Percentuale></ScontoMaggiorazione></DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>0.10</ImponibileImporto><Imposta>0.02</Imposta><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                  <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N5</Natura><ImponibileImporto>0.20</ImponibileImporto><Imposta>0.00</Imposta><EsigibilitaIVA>I</EsigibilitaIVA><RiferimentoNormativo>Regime del margine</RiferimentoNormativo></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            """;
        String xml = "<FatturaElettronica><FatturaElettronicaHeader/>" + corpo.formatted("1") + "</FatturaElettronica>";
        MockMultipartFile file = new MockMultipartFile("file", "lotto.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        ImportazionePreview preview = service.analizza(file);

        assertEquals("Sconto 10.00%", preview.righe().get(0).get("scontoMaggiorazione"));
        assertEquals(1, preview.righe().size());
        assertEquals("0.30", preview.campiDocumento().get("imponibile"));
        assertFalse(preview.campiDocumento().containsKey("totale"));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("non viene ricostruito")));
        assertEquals(2, preview.riepiloghiIva().size());
        assertEquals("22.00", preview.riepiloghiIva().get(0).get("aliquotaIva"));
        assertEquals("I", preview.riepiloghiIva().get(0).get("esigibilitaIva"));
        assertEquals("N5", preview.riepiloghiIva().get(1).get("natura"));
        assertEquals("Regime del margine", preview.riepiloghiIva().get(1).get("riferimentoNormativo"));
        assertEquals("20.00", preview.campiDocumento().get("ritenute"));
        assertEquals("true", preview.campiDocumento().get("ritenutePresenti"));
        assertFalse(preview.avvisi().stream().anyMatch(a -> a.contains("lotto di")));
    }

    @Test
    void rifiutaXmlConPiuFatturaElettronicaBodyPerNonImportareSoloLaPrima() {
        String body = """
            <FatturaElettronicaBody>
              <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-07-01</Data><Numero>%s</Numero></DatiGeneraliDocumento></DatiGenerali>
              <DatiBeniServizi><DettaglioLinee><PrezzoTotale>10.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>10.00</ImponibileImporto><Imposta>2.20</Imposta></DatiRiepilogo>
              </DatiBeniServizi>
            </FatturaElettronicaBody>
            """;
        String xml = "<FatturaElettronica><FatturaElettronicaHeader/>"
            + body.formatted("1") + body.formatted("2") + "</FatturaElettronica>";
        MockMultipartFile file = new MockMultipartFile("file", "lotto.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> service.analizza(file));
        assertEquals(422, error.getStatusCode().value());
        assertTrue(error.getReason().contains("contiene 2 FatturaElettronicaBody"));
    }

    @Test
    void nonRicostruisceIlTotaleENonSommaRiepiloghiIvaIncompleti() throws Exception {
        String xml = """
            <FatturaElettronica>
              <FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento>
                  <TipoDocumento>TD01</TipoDocumento><Data>2026-12-01</Data><Numero>1</Numero>
                  <ImportoTotaleDocumento>totale-errato</ImportoTotaleDocumento>
                </DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DatiRiepilogo><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo>
                  <DatiRiepilogo><ImponibileImporto>non-numerico</ImponibileImporto></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "incompleta.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        ImportazionePreview preview = service.analizza(file);

        assertFalse(preview.campiDocumento().containsKey("imponibile"));
        assertFalse(preview.campiDocumento().containsKey("imposta"));
        assertFalse(preview.campiDocumento().containsKey("totale"));
        assertEquals("totale-errato", preview.campiDocumento().get("importoTotaleDocumento"));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("imponibili validi")));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("non è numerico")));
    }

    @Test
    void conservaLaPresenzaDellaRitenutaQuandoIlRelativoImportoNonEValido() throws Exception {
        String xml = """
            <FatturaElettronica>
              <FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento>
                  <TipoDocumento>TD01</TipoDocumento><Data>2026-12-01</Data><Numero>2</Numero>
                  <ImportoTotaleDocumento>122.00</ImportoTotaleDocumento>
                  <DatiRitenuta><ImportoRitenuta>non-numerico</ImportoRitenuta></DatiRitenuta>
                </DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DatiRiepilogo><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "ritenuta.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));

        ImportazionePreview preview = service.analizza(file);

        assertEquals("true", preview.campiDocumento().get("ritenutePresenti"));
        assertFalse(preview.campiDocumento().containsKey("ritenute"));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("almeno un importo manca o non è valido")));
    }

    @Test
    void rifiutaPdfVerificaPerFileNonXml() {
        MockMultipartFile file = new MockMultipartFile("file", "fattura.pdf", "application/pdf", new byte[]{1, 2, 3});
        assertThrows(ResponseStatusException.class, () -> service.generaPdfVerificaXml(file));
    }

    @Test
    void rifiutaXmlConDoctype() {
        String xml = """
            <?xml version="1.0"?>
            <!DOCTYPE FatturaElettronica [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <FatturaElettronica><FatturaElettronicaHeader>&xxe;</FatturaElettronicaHeader></FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "malevolo.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        assertThrows(ResponseStatusException.class, () -> service.analizza(file));
    }

    @Test
    void riconciliaOgniDatiRiepilogoConDettaglioLineeEComponentiEsplicite() throws Exception {
        String xml = """
            <FatturaElettronica>
              <FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento>
                  <TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-07-03</Data>
                  <Numero>SYN-001</Numero><DatiBollo><BolloVirtuale>SI</BolloVirtuale><ImportoBollo>2.00</ImportoBollo></DatiBollo><ImportoTotaleDocumento>248.01</ImportoTotaleDocumento>
                </DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DettaglioLinee><NumeroLinea>1</NumeroLinea><Quantita>2.00</Quantita><PrezzoUnitario>55.00</PrezzoUnitario><ScontoMaggiorazione><Tipo>SC</Tipo><Importo>10.00</Importo></ScontoMaggiorazione><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                  <DettaglioLinee><NumeroLinea>2</NumeroLinea><Quantita>1.00</Quantita><PrezzoUnitario>15.00</PrezzoUnitario><PrezzoTotale>15.00</PrezzoTotale><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DettaglioLinee>
                  <DettaglioLinee><NumeroLinea>3</NumeroLinea><Quantita>1.00</Quantita><PrezzoUnitario>10.40</PrezzoUnitario><PrezzoTotale>10.40</PrezzoTotale><AliquotaIVA>0.00</AliquotaIVA><Natura>N4</Natura></DettaglioLinee>
                  <DettaglioLinee><NumeroLinea>4</NumeroLinea><Quantita>1.00</Quantita><PrezzoUnitario>50.00</PrezzoUnitario><PrezzoTotale>50.00</PrezzoTotale><AliquotaIVA>0.00</AliquotaIVA><Natura>N5</Natura></DettaglioLinee>
                  <DettaglioLinee><NumeroLinea>5</NumeroLinea><Quantita>1.00</Quantita><PrezzoUnitario>39.64</PrezzoUnitario><PrezzoTotale>39.64</PrezzoTotale><AliquotaIVA>10.00</AliquotaIVA></DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta><Arrotondamento>0.01</Arrotondamento><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                  <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura><ImponibileImporto>20.00</ImponibileImporto><Imposta>0.00</Imposta><SpeseAccessorie>5.00</SpeseAccessorie><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                  <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N4</Natura><ImponibileImporto>10.40</ImponibileImporto><Imposta>0.00</Imposta><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                  <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N5</Natura><ImponibileImporto>50.00</ImponibileImporto><Imposta>0.00</Imposta><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                  <DatiRiepilogo><AliquotaIVA>10.00</AliquotaIVA><ImponibileImporto>39.64</ImponibileImporto><Imposta>3.96</Imposta><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "multi-codice.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview preview = service.analizza(file);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> q = (java.util.Map<String, Object>) preview.campiDocumento().get("quadraturaIva");

        assertEquals(5, preview.riepiloghiIva().size());
        assertEquals(5, preview.righe().size());
        assertEquals(4, preview.campiDocumento().get("versioneParserIva"));
        assertEquals(true, q.get("coerente"));
        assertEquals(true, q.get("coerenteRigheRiepiloghi"));
        assertEquals(true, q.get("coerenteTotaleDocumento"));
        assertEquals(new java.math.BigDecimal("220.04"), q.get("imponibileRiepiloghi"));
        assertEquals(new java.math.BigDecimal("25.96"), q.get("impostaRiepiloghi"));
        assertEquals(new java.math.BigDecimal("248.01"), q.get("totaleCalcolato"));
        assertEquals(new java.math.BigDecimal("0.01"), q.get("arrotondamentoRiepiloghi"));
        assertEquals(new java.math.BigDecimal("2.00"), q.get("bolloEsplicito"));
        assertTrue(preview.avvisi().stream().noneMatch(a -> a.contains("diverso da imponibile + imposta")));
    }

    @Test
    void conservaComponentiFatturaPaESpiegazioneRitenutaEScontiSenzaAlterareTotale() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento>
                  <TipoDocumento>TD01</TipoDocumento><Data>2026-07-03</Data><Numero>SYN-COMP</Numero>
                  <ImportoTotaleDocumento>124.00</ImportoTotaleDocumento>
                  <ScontoMaggiorazione><Tipo>SC</Tipo><Importo>5.00</Importo></ScontoMaggiorazione>
                  <DatiRitenuta><TipoRitenuta>RT01</TipoRitenuta><ImportoRitenuta>20.00</ImportoRitenuta></DatiRitenuta>
                  <DatiBollo><BolloVirtuale>SI</BolloVirtuale><ImportoBollo>2.00</ImportoBollo></DatiBollo>
                  <DatiCassaPrevidenziale><TipoCassa>TC01</TipoCassa><AlCassa>4.00</AlCassa><AliquotaIVA>22.00</AliquotaIVA><ImportoContributoCassa>2.00</ImportoContributoCassa></DatiCassaPrevidenziale>
                </DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Servizio</Descrizione>
                    <Quantita>1.00</Quantita><PrezzoUnitario>100.00</PrezzoUnitario>
                    <ScontoMaggiorazione><Tipo>SC</Tipo><Percentuale>10.00</Percentuale></ScontoMaggiorazione>
                    <PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA>
                    <TipoCessionePrestazione>AC</TipoCessionePrestazione><RiferimentoAmministrazione>RIF-1</RiferimentoAmministrazione>
                  </DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta><SpeseAccessorie>0.00</SpeseAccessorie><Arrotondamento>0.00</Arrotondamento></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "componenti.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview preview = service.analizza(file);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> q = (java.util.Map<String, Object>) preview.campiDocumento().get("quadraturaIva");
        assertEquals(1, ((java.util.List<?>) preview.righe().get(0).get("scontiMaggiorazioniCompleti")).size());
        assertTrue(preview.righe().get(0).containsKey("dettaglioXmlOriginale"));
        assertEquals("AC", preview.righe().get(0).get("tipoCessionePrestazione"));
        assertEquals("RIF-1", preview.righe().get(0).get("riferimentoAmministrazione"));
        assertEquals(1, ((java.util.List<?>) preview.campiDocumento().get("scontiMaggiorazioniDocumento")).size());
        assertEquals(new java.math.BigDecimal("20.00"), q.get("ritenute"));
        assertEquals(new java.math.BigDecimal("104.00"), q.get("nettoDaPagareStimato"));
        assertEquals(new java.math.BigDecimal("2.00"), q.get("bolloEsplicito"));
        assertEquals(new java.math.BigDecimal("2.00"), q.get("cassaEsplicita"));
        assertEquals("COERENTE", q.get("statoQuadratura"));
        assertTrue(q.get("formulaTotale").toString().contains("DatiRitenuta"));
        assertEquals(true, ((java.util.Map<?, ?>)((java.util.List<?>)q.get("righeConTipoCessionePrestazione")).get(0)).get("inclusaNelCalcolo"));
    }

    @Test
    void bloccaQuadraturaSePrezzoTotaleRigaNonCoincideESenzaPrezzoTotaleNonRicostruisceDaUnitario() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader/>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-07-03</Data><Numero>SYN-002</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi>
                  <DettaglioLinee><NumeroLinea>1</NumeroLinea><Quantita>2.00</Quantita><PrezzoUnitario>50.00</PrezzoUnitario><PrezzoTotale>99.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                  <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta><EsigibilitaIVA>I</EsigibilitaIVA></DatiRiepilogo>
                </DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        MockMultipartFile file = new MockMultipartFile("file", "non-quadra.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview preview = service.analizza(file);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> q = (java.util.Map<String, Object>) preview.campiDocumento().get("quadraturaIva");
        assertEquals(false, q.get("coerente"));
        assertTrue(preview.avvisi().stream().anyMatch(a -> a.contains("QUADRATURA IVA BLOCCANTE")));

        String senzaPrezzoTotale = xml.replace("<PrezzoTotale>99.00</PrezzoTotale>", "");
        MockMultipartFile incomplete = new MockMultipartFile("file", "senza-prezzo-totale.xml", "application/xml",
            senzaPrezzoTotale.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview incompletePreview = service.analizza(incomplete);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> incompleteQ = (java.util.Map<String, Object>) incompletePreview.campiDocumento().get("quadraturaIva");
        assertEquals(false, incompleteQ.get("coerente"));
        assertTrue(incompleteQ.toString().contains("PrezzoTotale"));

        String wrongDocumentTotal = xml
            .replace("<PrezzoTotale>99.00</PrezzoTotale>", "<PrezzoTotale>100.00</PrezzoTotale>")
            .replace("<ImportoTotaleDocumento>122.00</ImportoTotaleDocumento>", "<ImportoTotaleDocumento>123.00</ImportoTotaleDocumento>");
        MockMultipartFile totalMismatch = new MockMultipartFile("file", "totale-non-quadra.xml", "application/xml",
            wrongDocumentTotal.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview totalMismatchPreview = service.analizza(totalMismatch);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> totalMismatchQ = (java.util.Map<String, Object>) totalMismatchPreview.campiDocumento().get("quadraturaIva");
        assertEquals(false, totalMismatchQ.get("coerente"));
        assertEquals(true, totalMismatchQ.get("coerenteRigheRiepiloghi"));
        assertEquals(false, totalMismatchQ.get("coerenteTotaleDocumento"));
    }


    private String fatturaCassa(String line22, String summary22, String cassaImporto, String cassaAliquota,
            String cassaNatura, String totale, boolean duplicata, boolean bolloRitenuta) {
        String component = "<DatiCassaPrevidenziale><TipoCassa>TC01</TipoCassa><AlCassa>4.00</AlCassa>"
            + (cassaAliquota == null ? "" : "<AliquotaIVA>" + cassaAliquota + "</AliquotaIVA>")
            + (cassaNatura == null ? "" : "<Natura>" + cassaNatura + "</Natura>")
            + "<ImportoContributoCassa>" + cassaImporto + "</ImportoContributoCassa></DatiCassaPrevidenziale>";
        String general = component + (duplicata ? component : "")
            + (bolloRitenuta ? "<DatiBollo><BolloVirtuale>SI</BolloVirtuale><ImportoBollo>2.00</ImportoBollo></DatiBollo>"
                + "<DatiRitenuta><TipoRitenuta>RT01</TipoRitenuta><ImportoRitenuta>20.00</ImportoRitenuta></DatiRitenuta>" : "");
        String line = "<DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Servizio imponibile</Descrizione>"
            + "<Quantita>1.00</Quantita><PrezzoUnitario>" + line22 + "</PrezzoUnitario><PrezzoTotale>" + line22
            + "</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>";
        String lineZero = "<DettaglioLinee><NumeroLinea>2</NumeroLinea><Descrizione>Operazione N1</Descrizione>"
            + "<Quantita>1.00</Quantita><PrezzoUnitario>56.50</PrezzoUnitario><PrezzoTotale>56.50</PrezzoTotale>"
            + "<AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DettaglioLinee>";
        String summary = "<DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>" + summary22
            + "</ImponibileImporto><Imposta>" + (new java.math.BigDecimal(summary22).multiply(new java.math.BigDecimal("0.22"))
                .setScale(2, java.math.RoundingMode.HALF_UP).toPlainString())
            + "</Imposta></DatiRiepilogo>"
            + "<DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura>"
            + "<ImponibileImporto>56.50</ImponibileImporto><Imposta>0.00</Imposta></DatiRiepilogo>";
        return "<FatturaElettronica><FatturaElettronicaHeader/><FatturaElettronicaBody>"
            + "<DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-12-01</Data>"
            + "<Numero>SYN-CASSA</Numero><ImportoTotaleDocumento>" + totale + "</ImportoTotaleDocumento>"
            + general + "</DatiGeneraliDocumento></DatiGenerali><DatiBeniServizi>" + line + lineZero + summary
            + "</DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>";
    }

    @SuppressWarnings("unchecked")
    private java.util.Map<String, Object> quadratura(String xml) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "cassa.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        ImportazionePreview preview = service.analizza(file);
        return (java.util.Map<String, Object>) preview.campiDocumento().get("quadraturaIva");
    }

    @Test
    void attribuisceCassaAlGruppoIvaEQuadraIlCasoCommercialistaSintetico() throws Exception {
        var q = quadratura(fatturaCassa("1050.00", "1092.00", "42.00", "22.00", null,
            "1388.74", false, false));
        assertEquals(true, q.get("coerenteRigheRiepiloghi"));
        assertEquals(true, q.get("coerenteTotaleDocumento"));
        assertEquals("COERENTE", q.get("statoQuadratura"));
        assertEquals(new java.math.BigDecimal("42.00"), q.get("cassaEsplicita"));
        assertEquals(true, q.get("cassaPrevidenzialeAttribuzioneCompleta"));
        java.util.Map<String, Object> group = ((java.util.List<java.util.Map<String, Object>>) q.get("gruppi")).stream()
            .filter(g -> "22|NATURA_ASSENTE".equals(g.get("chiaveAliquotaNatura"))).findFirst().orElseThrow();
        assertEquals(new java.math.BigDecimal("42.00"), group.get("cassaPrevidenzialeDaAggiungere"));
        assertEquals(new java.math.BigDecimal("1388.74"), q.get("totaleCalcolato"));
    }

    @Test
    void nonDuplicaCassaGiaCompresaNelleRighe() throws Exception {
        var q = quadratura(fatturaCassa("1092.00", "1092.00", "42.00", "22.00", null,
            "1388.74", false, false));
        assertEquals(true, q.get("coerente"));
        java.util.Map<String, Object> group = ((java.util.List<java.util.Map<String, Object>>) q.get("gruppi")).stream()
            .filter(g -> "22|NATURA_ASSENTE".equals(g.get("chiaveAliquotaNatura"))).findFirst().orElseThrow();
        assertEquals(true, group.get("cassaPrevidenzialeGiaInclusaNelleRighe"));
        assertEquals(java.math.BigDecimal.ZERO, group.get("cassaPrevidenzialeDaAggiungere"));
    }

    @Test
    void attribuisceCassaAdAliquotaDiversaSenzaSpostarlaNelGruppoVentidue() throws Exception {
        String xml = fatturaCassa("1050.00", "1050.00", "42.00", "10.00", null,
            "1383.70", false, false)
            .replace("</DatiBeniServizi>", "<DatiRiepilogo><AliquotaIVA>10.00</AliquotaIVA><ImponibileImporto>42.00</ImponibileImporto><Imposta>4.20</Imposta></DatiRiepilogo></DatiBeniServizi>");
        var q = quadratura(xml);
        assertEquals(true, q.get("coerenteRigheRiepiloghi"));
        java.util.Map<String, Object> group = ((java.util.List<java.util.Map<String, Object>>) q.get("gruppi")).stream()
            .filter(g -> "10|NATURA_ASSENTE".equals(g.get("chiaveAliquotaNatura"))).findFirst().orElseThrow();
        assertEquals(new java.math.BigDecimal("42.00"), group.get("cassaPrevidenzialeDaAggiungere"));
    }

    @Test
    void bloccaCassaSenzaAliquotaONaturaObbligatoria() throws Exception {
        var q = quadratura(fatturaCassa("1050.00", "1092.00", "42.00", null, null,
            "1388.74", false, false));
        assertEquals(false, q.get("coerenteRigheRiepiloghi"));
        assertEquals(false, q.get("cassaPrevidenzialeAttribuzioneCompleta"));
    }

    @Test
    void bloccaCassaDuplicataONonNumerica() throws Exception {
        var duplicate = quadratura(fatturaCassa("1050.00", "1092.00", "42.00", "22.00", null,
            "1388.74", true, false));
        assertEquals(false, duplicate.get("coerenteRigheRiepiloghi"));
        assertTrue(duplicate.get("anomalie").toString().contains("duplicato"));
        var invalid = quadratura(fatturaCassa("1050.00", "1092.00", "non-numerico", "22.00", null,
            "1388.74", false, false));
        assertEquals(false, invalid.get("coerenteRigheRiepiloghi"));
        assertFalse((Boolean) invalid.get("cassaPrevidenzialeAttribuzioneCompleta"));
    }

    @Test
    void mantieneBolloERitenutaFuoriDallaRiconciliazioneImponibile() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader/><FatturaElettronicaBody>
              <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Data>2026-12-01</Data>
                <Numero>SYN-BOLLO</Numero><ImportoTotaleDocumento>124.00</ImportoTotaleDocumento>
                <DatiBollo><BolloVirtuale>SI</BolloVirtuale><ImportoBollo>2.00</ImportoBollo></DatiBollo>
                <DatiRitenuta><TipoRitenuta>RT01</TipoRitenuta><ImportoRitenuta>20.00</ImportoRitenuta></DatiRitenuta>
              </DatiGeneraliDocumento></DatiGenerali>
              <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
                <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo>
              </DatiBeniServizi>
            </FatturaElettronicaBody></FatturaElettronica>
            """;
        var q = quadratura(xml);
        assertEquals(true, q.get("coerente"));
        assertEquals(new java.math.BigDecimal("124.00"), q.get("totaleCalcolato"));
        assertEquals(new java.math.BigDecimal("104.00"), q.get("nettoDaPagareStimato"));
    }

}
