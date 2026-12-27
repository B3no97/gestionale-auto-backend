package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** XML fixtures anonymized structurally from multi-line FatturaPA cases. */
class ClassificazioneEconomicaDocumentoFixtureTest {
    private ClassificazioneEconomicaPreview.EsitoDocumento classify(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        NodeList suppliers = document.getElementsByTagName("Denominazione");
        String supplier = suppliers.getLength() == 0 ? "" : suppliers.item(0).getTextContent();
        NodeList descriptionsXml = document.getElementsByTagName("Descrizione");
        StringBuilder descriptions = new StringBuilder();
        for (int i = 0; i < descriptionsXml.getLength(); i++)
            descriptions.append(' ').append(descriptionsXml.item(i).getTextContent());
        NodeList summaries = document.getElementsByTagName("DatiRiepilogo");
        List<String> natures = new ArrayList<>();
        for (int i = 0; i < summaries.getLength(); i++) {
            Element summary = (Element) summaries.item(i);
            NodeList nature = summary.getElementsByTagName("Natura");
            natures.add(nature.getLength() == 0 ? "" : nature.item(0).getTextContent());
        }
        return ClassificazioneEconomicaPreview.classificaDocumento(supplier, descriptions.toString(), natures);
    }

    @Test
    void praticaRestaUnaCategoriaConRigheN1N4E22() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Agenzia pratiche auto anonima</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Diritti PRA per voltura</Descrizione><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DettaglioLinee>
              <DettaglioLinee><Descrizione>Prestazione agenzia e gestione pratica</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Emolumenti Motorizzazione</Descrizione><AliquotaIVA>0.00</AliquotaIVA><Natura>N4</Natura></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DatiRiepilogo>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
              <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N4</Natura></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        var result = classify(xml);
        assertEquals("PRATICHE_TRASFERIMENTO", result.categoria());
        assertFalse(result.conflitto());
    }

    @Test
    void fatturaSubitoMultirigaRestaPubblicita() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Subito servizi digitali</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Pubblicazione annuncio auto</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Rinnovo visibilità annuncio</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Pacchetto inserzioni premium</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("PUBBLICITA_SUBITO", classify(xml).categoria());
    }

    @Test
    void fatturaCommercialistaConCassaMantieneCategoriaUnica() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Studio professionale anonimo</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiGenerali><DatiGeneraliDocumento>
              <DatiCassaPrevidenziale><TipoCassa>TC01</TipoCassa><AlCassa>4.00</AlCassa>
                <AliquotaIVA>22.00</AliquotaIVA><ImportoContributoCassa>42.00</ImportoContributoCassa>
              </DatiCassaPrevidenziale>
            </DatiGeneraliDocumento></DatiGenerali><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Consulenza fiscale periodica</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Contributo cassa previdenziale</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Tenuta contabilità e adempimenti</Descrizione><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
              <DatiRiepilogo><AliquotaIVA>0.00</AliquotaIVA><Natura>N1</Natura></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("COMMERCIALISTA", classify(xml).categoria());
    }

    @Test
    void termineGenericoAgenziaNonSovrascriveDescrittoreSpecifico() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Servizi agenzia anonima</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Stampante multifunzione e toner</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("STAMPANTE", classify(xml).categoria());
    }

    @Test
    void ricambiMaterialiEManodoperaSonoAggregatiNelDocumento() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Fornitore ricambi anonimo</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Filtro olio motore</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Pastiglie freno anteriori</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Manodopera officina</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>Pneumatici e montaggio</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DettaglioLinee><Descrizione>AdBlue e liquido refrigerante</Descrizione><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("RICAMBI_RIPARAZIONI", classify(xml).categoria());
    }

    @Test
    void segnaliFiscaliContabiliFortiPrevalgonoSuPraticaApertura() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Studio professionale anonimo</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Elaborazioni contabili e modello unico</Descrizione></DettaglioLinee>
              <DettaglioLinee><Descrizione>IRAP ISA e bilancio</Descrizione></DettaglioLinee>
              <DettaglioLinee><Descrizione>Modello 770 e spese art. 15</Descrizione></DettaglioLinee>
              <DettaglioLinee><Descrizione>PRATICA APERTURA UL</Descrizione></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("COMMERCIALISTA", classify(xml).categoria());
    }

    @Test
    void segnaliTecniciStampantePrevalgonoESonoRiconosciutiSenzaParolaStampante() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Fornitore tecnologico anonimo</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>EPSON MF.INKJET COL ADF WIFI WF-2930</Descrizione></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("STAMPANTE", classify(xml).categoria());
    }

    @Test
    void praticaGenericaSenzaSegnaliSpecificiRestaPratica() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Servizi amministrativi anonimi</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>Pratica apertura generica</Descrizione></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("PRATICHE_TRASFERIMENTO", classify(xml).categoria());
    }

    @Test
    void trasferimentoProprietaAbbreviatoConAssolvimentoVirtualeEPraticaSpecifico() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Servizi amministrativi anonimi</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>TRASF. DI PROPR. ART.56 targa XX000YY</Descrizione></DettaglioLinee>
              <DettaglioLinee><Descrizione>ASSOLVIMENTO VIRTUALE IMPOSTA DM 28/12/2018</Descrizione></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        var result = classify(xml);
        assertEquals("PRATICHE_TRASFERIMENTO", result.categoria());
        assertFalse(result.conflitto());
    }

    @Test
    void iconWashEUnSottogruppoLavaggiRiconosciuto() throws Exception {
        String xml = """
            <FatturaElettronica><FatturaElettronicaHeader><CedentePrestatore><DatiAnagrafici><Anagrafica>
              <Denominazione>Servizi veicoli anonimi</Denominazione>
            </Anagrafica></DatiAnagrafici></CedentePrestatore></FatturaElettronicaHeader>
            <FatturaElettronicaBody><DatiBeniServizi>
              <DettaglioLinee><Descrizione>ICON WASH ricarica servizi lavaggio</Descrizione></DettaglioLinee>
              <DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA></DatiRiepilogo>
            </DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>
            """;
        assertEquals("LAVAGGI_CARD", classify(xml).categoria());
    }
}
