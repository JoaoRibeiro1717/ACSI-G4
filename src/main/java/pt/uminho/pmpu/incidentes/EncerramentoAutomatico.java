package pt.uminho.pmpu.incidentes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Encerra sozinho os imprevistos cujo fim já passou: fim do período, ou chegada da viagem ao fim da linha.
 * Usa o serviço real (sem o Protection Proxy) porque não é um técnico a agir: é o sistema, e fica na
 * auditoria com o autor "sistema". O encerramento segue o caminho normal (evento ENCERRADO → R2 → postes),
 * por isso os ecrãs voltam ao normal até ~15 s depois do fim.
 */
@Component
public class EncerramentoAutomatico {

    private static final Logger log = LoggerFactory.getLogger(EncerramentoAutomatico.class);

    private final IncidenteRepository repositorio;
    private final IncidenteServiceImpl servicoReal;
    private final Clock relogio;

    public EncerramentoAutomatico(IncidenteRepository repositorio, IncidenteServiceImpl servicoReal, Clock relogio) {
        this.repositorio = repositorio;
        this.servicoReal = servicoReal;
        this.relogio = relogio;
    }

    @Scheduled(fixedRate = 15_000)
    public void encerrarTerminados() {
        for (Incidente i : repositorio.findByAtivoTrueAndFimLessThanEqual(relogio.millis())) {
            log.info("Imprevisto {} terminou ({}): a encerrar automaticamente", i.getId(), i.getAmbito());
            servicoReal.encerrar(i.getId(), IncidenteServiceImpl.SISTEMA);
        }
    }
}
