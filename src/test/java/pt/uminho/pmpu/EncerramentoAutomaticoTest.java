package pt.uminho.pmpu;

import org.junit.jupiter.api.Test;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.EncerramentoAutomatico;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.incidentes.IncidenteServiceImpl;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Sentido;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Testes do encerramento automático no fim do período (ou da viagem). */
class EncerramentoAutomaticoTest {

    private static final long AGORA = 1_800_000_000_000L;

    private final IncidenteRepository repositorio = mock(IncidenteRepository.class);
    private final IncidenteServiceImpl servicoReal = mock(IncidenteServiceImpl.class);
    private final EncerramentoAutomatico encerramento = new EncerramentoAutomatico(repositorio, servicoReal,
            Clock.fixed(Instant.ofEpochMilli(AGORA), ZoneId.of("Europe/Lisbon")));

    @Test
    void encerraComoSistemaOsImprevistosCujoFimJaPassou() {
        Incidente terminado = new Incidente("INC-1", "L1", Sentido.IDA, "POSTE-GMR-03", null,
                TipoIncidente.CORTE_VIA, 0, null, Ambito.PERIODO, null, null,
                AGORA - 3_600_000, AGORA - 1_000, "tecnico.braga", "Braga", AGORA - 3_600_000);
        when(repositorio.findByAtivoTrueAndFimLessThanEqual(AGORA)).thenReturn(List.of(terminado));

        encerramento.encerrarTerminados();

        verify(servicoReal).encerrar("INC-1", IncidenteServiceImpl.SISTEMA);
    }

    @Test
    void naoMexeQuandoNadaTerminou() {
        when(repositorio.findByAtivoTrueAndFimLessThanEqual(AGORA)).thenReturn(List.of());

        encerramento.encerrarTerminados();

        verify(servicoReal, never()).encerrar(anyString(), anyString());
    }
}
