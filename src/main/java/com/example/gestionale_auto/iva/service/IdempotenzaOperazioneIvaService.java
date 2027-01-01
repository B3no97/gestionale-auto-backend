package com.example.gestionale_auto.iva.service;
import com.example.gestionale_auto.iva.model.OperazioneIdempotenteIva;
import com.example.gestionale_auto.iva.repository.OperazioneIdempotenteIvaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.function.Supplier;
@Service @RequiredArgsConstructor
public class IdempotenzaOperazioneIvaService {
    private static final String COMPLETATA = "COMPLETATA";
    private final OperazioneIdempotenteIvaRepository repository;
    private final ObjectMapper mapper;
    @Transactional
    public <T> T esegui(String ambito, String chiave, Object richiesta, Class<T> tipoRisposta, Supplier<T> operazione) {
        if (ambito == null || ambito.isBlank() || ambito.length() > 120 || chiave == null || chiave.isBlank() || chiave.length() > 128)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ambito e chiave idempotenza sono obbligatori e devono rispettare le lunghezze previste.");
        String hash = hash(richiesta);
        var esistente = repository.findByAmbitoAndChiave(ambito, chiave);
        if (esistente.isPresent()) {
            OperazioneIdempotenteIva record = esistente.get();
            if (!record.getHashRichiesta().equals(hash))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Chiave idempotenza già utilizzata con un payload differente.");
            if (!COMPLETATA.equals(record.getStato()) || record.getRispostaJson() == null)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Operazione con questa chiave già in corso; riprovare.");
            if (!tipoRisposta.getName().equals(record.getTipoRisposta()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La chiave idempotenza è associata a un diverso tipo di risposta.");
            try { return mapper.readValue(record.getRispostaJson(), tipoRisposta); }
            catch (JsonProcessingException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Risposta idempotente non deserializzabile."); }
        }
        OperazioneIdempotenteIva record = new OperazioneIdempotenteIva();
        record.setAmbito(ambito); record.setChiave(chiave); record.setHashRichiesta(hash);
        record.setStato("IN_CORSO"); record.setCreataIl(Instant.now());
        try {
            repository.saveAndFlush(record);
        } catch (DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Richiesta concorrente con la stessa chiave idempotenza; ripetere per recuperare l'esito.", duplicate);
        }
        T risposta = operazione.get();
        try {
            record.setTipoRisposta(tipoRisposta.getName());
            record.setRispostaJson(mapper.writeValueAsString(risposta));
            record.setStato(COMPLETATA); record.setCompletataIl(Instant.now());
            repository.save(record);
            return risposta;
        } catch (JsonProcessingException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Impossibile serializzare la risposta idempotente."); }
    }
    private String hash(Object richiesta) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(richiesta))); }
        catch (JsonProcessingException | NoSuchAlgorithmException e) { throw new IllegalArgumentException("Payload non serializzabile per idempotenza.", e); }
    }
}