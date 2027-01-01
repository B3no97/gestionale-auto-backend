package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiPreviewRequest;
import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ArchiviazioneDocumentiGuardsTest {
 @Mock private DocumentoAmministrativoRepository documenti;
 @Mock private ImportazioneDocumentaleRepository importazioni;
 @Mock private AllegatoAmministrativoRepository allegati;
 @Mock private RegistrazioneIvaRepository registrazioni;
 @Mock private OperazioneMargineIvaRepository margine;
 @Mock private PrimaNotaRepository primeNote;
 @Mock private PlatformTransactionManager transactionManager;
 @org.mockito.Spy private ObjectMapper mapper = new ObjectMapper();
 @InjectMocks private ArchiviazioneDocumentiService service;

 private DocumentoAmministrativo documento;
 private ImportazioneDocumentale queue;

 @BeforeEach void setup() {
  documento = new DocumentoAmministrativo();
  documento.setId(7L); documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
  documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
  documento.setDataDocumento(LocalDate.of(2026, 6, 1));
  documento.setDatiEstratti("{}");
  queue = new ImportazioneDocumentale(); queue.setId(70L); queue.setDocumentoId(7L);
  queue.setStato(ImportazioneDocumentale.Stato.REGISTRATA); queue.setSha256("a".repeat(64));
  when(documenti.findById(7L)).thenReturn(Optional.of(documento));
  when(importazioni.findAllByDocumentoId(7L)).thenReturn(List.of(queue));
  when(allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(7L)).thenReturn(List.of());
  when(registrazioni.findByDocumentoId(7L)).thenReturn(Optional.empty());
  when(margine.findAllByDocumentoId(7L)).thenReturn(List.of());
  when(primeNote.findAllByDocumentoId(7L)).thenReturn(List.of());
 }

 private List<String> blockers() {
  return service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(7L), null))
      .elementi().get(0).blocchi();
 }

 @Test void consenteArchiviazioneSenzaRegistrazioneIvaSeAllegatoOriginaleEConservato() {
  when(importazioni.findAllByDocumentoId(7L)).thenReturn(List.of());
  AllegatoAmministrativo originale = new AllegatoAmministrativo();
  when(allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(7L)).thenReturn(List.of(originale));

  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(7L), null));

  assertEquals(1, preview.archiviabili());
  assertTrue(preview.elementi().get(0).blocchi().isEmpty());
  assertTrue(preview.elementi().get(0).avvisi().stream()
      .anyMatch(x -> x.contains("Documento senza elemento di coda")));
  verify(registrazioni).findByDocumentoId(7L);
 }

 @Test void bloccaSnapshotIvaConfermata() {
  documento.setDatiEstratti("{\"revisioneIva\":{\"stato\":\"CONFERMATA_STAGING\"}}");
  assertTrue(blockers().stream().anyMatch(x -> x.contains("Revisione IVA confermata")));
 }

 @Test void bloccaRegistrazioneIvaNonStornata() {
  RegistrazioneIva iva = new RegistrazioneIva(); iva.setStato(StatoRegistrazioneIva.VALIDATA);
  when(registrazioni.findByDocumentoId(7L)).thenReturn(Optional.of(iva));
  assertTrue(blockers().stream().anyMatch(x -> x.contains("registrazione IVA non stornata")));
 }

 @Test void bloccaOperazioneMargineNonStornata() {
  OperazioneMargineIva op = new OperazioneMargineIva(); op.setStato(StatoOperazioneMargineIva.DA_VERIFICARE);
  when(margine.findAllByDocumentoId(7L)).thenReturn(List.of(op));
  assertTrue(blockers().stream().anyMatch(x -> x.contains("operazione margine non stornata")));
 }

 @Test void bloccaPrimaNotaInBozza() {
  PrimaNota nota = new PrimaNota(); nota.setStato(StatoPrimaNota.BOZZA);
  when(primeNote.findAllByDocumentoId(7L)).thenReturn(List.of(nota));
  assertTrue(blockers().stream().anyMatch(x -> x.contains("prima nota in bozza o contabilizzata")));
 }

 @Test void scadenzaDocumentaleNonVieneSpacciataPerResiduoMaSegnalata() {
  documento.setDataScadenza(LocalDate.now().plusDays(20));
  var elemento = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(7L), null)).elementi().get(0);
  assertTrue(elemento.blocchi().isEmpty());
  assertTrue(elemento.avvisi().stream().anyMatch(x -> x.contains("non equivale a una partita o a un residuo certo")));
 }
}
