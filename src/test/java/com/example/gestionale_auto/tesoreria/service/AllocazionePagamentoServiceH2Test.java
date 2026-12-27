package com.example.gestionale_auto.tesoreria.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.tesoreria.model.*;
import com.example.gestionale_auto.tesoreria.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
 "spring.datasource.url=jdbc:h2:mem:tesoreria-partite-e2e;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
 "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.datasource.driver-class-name=org.h2.Driver", "spring.jpa.hibernate.ddl-auto=create-drop",
 "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AllocazionePagamentoService.class)
class AllocazionePagamentoServiceH2Test {
 @Autowired private AllocazionePagamentoService service;
 @Autowired private AnagraficaAmministrativaRepository anagrafiche;
 @Autowired private DocumentoAmministrativoRepository documenti;
 @Autowired private PartitaContabileRepository partite;
 @Autowired private MovimentoFinanziarioRepository movimenti;
 @Autowired private AllocazionePagamentoRepository allocazioni;
 private AnagraficaAmministrativa cliente;
 private PartitaContabile partita;
 private MovimentoFinanziario movimento;

 @BeforeEach void setup() {
  allocazioni.deleteAll(); partite.deleteAll(); movimenti.deleteAll(); documenti.deleteAll(); anagrafiche.deleteAll();
  cliente = new AnagraficaAmministrativa(); cliente.setDenominazione("Cliente H2"); cliente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE); cliente = anagrafiche.saveAndFlush(cliente);
  DocumentoAmministrativo documento = new DocumentoAmministrativo(); documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA); documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO); documento.setDataDocumento(LocalDate.of(2026, 6, 1)); documento.setNumeroDocumento("H2-1"); documento.setAnagrafica(cliente); documento = documenti.saveAndFlush(documento);
  partita = new PartitaContabile(); partita.setDocumento(documento); partita.setAnagrafica(cliente); partita.setTipo(PartitaContabile.Tipo.CLIENTE); partita.setNumeroRata(1); partita.setDataScadenza(LocalDate.of(2026, 6, 30)); partita.setImportoOriginario(new BigDecimal("100.00")); partita.setValuta("EUR"); partita = partite.saveAndFlush(partita);
  movimento = new MovimentoFinanziario(); movimento.setAnagrafica(cliente); movimento.setTipo(MovimentoFinanziario.Tipo.INCASSO); movimento.setDataMovimento(LocalDate.of(2026, 6, 15)); movimento.setImporto(new BigDecimal("100.00")); movimento.setValuta("EUR"); movimento.setChiaveIdempotenza("mov-h2-1"); movimento = movimenti.saveAndFlush(movimento);
 }

 @Test void allocaParzialePoiSaldoCompletoConRetryIdempotente() {
  var prima = service.alloca(movimento.getId(), partita.getId(), new BigDecimal("60.00"), "alloc-h2-1", "tester", "Incasso sintetico parziale");
  assertEquals(PartitaContabile.Stato.PARZIALE, partite.findById(partita.getId()).orElseThrow().getStato());
  var retry = service.alloca(movimento.getId(), partita.getId(), new BigDecimal("60.00"), "alloc-h2-1", "tester", "Retry identico");
  assertEquals(prima.getId(), retry.getId());
  var seconda = service.alloca(movimento.getId(), partita.getId(), new BigDecimal("40.00"), "alloc-h2-2", "tester", "Saldo sintetico");
  assertNotNull(seconda.getId());
  assertEquals(PartitaContabile.Stato.CHIUSA, partite.findById(partita.getId()).orElseThrow().getStato());
  assertEquals(new BigDecimal("100.00"), allocazioni.sommaPerPartita(partita.getId()));
  assertEquals(1, movimenti.count());
 }

 @Test void impedisceSovraAllocazioneEChiaviIdempotenzaRiutilizzate() {
  service.alloca(movimento.getId(), partita.getId(), new BigDecimal("60.00"), "alloc-h2-1", "tester", null);
  assertThrows(ResponseStatusException.class, () -> service.alloca(movimento.getId(), partita.getId(), new BigDecimal("50.00"), "alloc-h2-2", "tester", null));
  assertThrows(ResponseStatusException.class, () -> service.alloca(movimento.getId(), partita.getId(), new BigDecimal("60.00"), "alloc-h2-1", "tester", null));
  assertEquals(new BigDecimal("60.00"), allocazioni.sommaPerPartita(partita.getId()));
 }
}
