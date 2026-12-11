package pt.uminho.pmpu;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Poste;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;
import pt.uminho.pmpu.simulador.CalculadorPosicaoStrategy;
import pt.uminho.pmpu.simulador.EstadoAutocarro;
import pt.uminho.pmpu.simulador.PosicaoAutocarro;
import pt.uminho.pmpu.simulador.PosicaoGpsRealStrategy;
import pt.uminho.pmpu.simulador.PosicaoSimuladaStrategy;
import pt.uminho.pmpu.simulador.SimuladorService;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Testes unitários do componente (P3) Simulador Sintético:
 * interpolação linear entre paragens, impacto de imprevistos (viagem e período) e padrão Strategy.
 */
@RedeDeTeste
class PosicaoSimuladaStrategyTest {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");

    @Autowired RedeService rede;
    @Autowired IncidenteRepository incidentes;

    private Clock relogio;
    private PosicaoSimuladaStrategy estrategiaSimulada;

    @BeforeEach
    void preparar() {
        relogio = Clock.fixed(instante(10, 5), LISBOA);
        estrategiaSimulada = new PosicaoSimuladaStrategy(rede, incidentes, relogio);
    }

    private static Instant instante(int hora, int minuto) {
        return LocalDateTime.of(2026, 12, 17, hora, minuto).atZone(LISBOA).toInstant();
    }

    private PosicaoAutocarro encontrar(List<PosicaoAutocarro> lista, String autocarroId) {
        return lista.stream()
                .filter(p -> p.autocarroId().equals(autocarroId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Autocarro não encontrado: " + autocarroId));
    }

    @Test
    void interpolaLinearmenteAMeioDoPrimeiroTrocoSemImprevistos() {
        // L1 IDA parte às 10:00 (Braga – Central = 0 min, Braga – Gualtar = 10 min, duração total = 40 min)
        // Às 10:05 o autocarro AA-11-BG está exatamente a 50% do troço Braga Central → Gualtar
        List<PosicaoAutocarro> posicoes = estrategiaSimulada.calcularPosicoes(instante(10, 5));

        assertEquals(12, posicoes.size()); // todos os 12 autocarros da rede em circulação

        PosicaoAutocarro bus = encontrar(posicoes, "AA-11-BG");
        Poste central = rede.poste("POSTE-BRG-01").orElseThrow();
        Poste gualtar = rede.poste("POSTE-BRG-02").orElseThrow();

        double latEsperada = (central.getLatitude() + gualtar.getLatitude()) / 2.0;
        double lonEsperada = (central.getLongitude() + gualtar.getLongitude()) / 2.0;

        assertEquals("L1", bus.linhaId());
        assertEquals(Sentido.IDA, bus.sentido());
        assertEquals("10:00", bus.partida());
        assertEquals(latEsperada, bus.latitude(), 0.0001);
        assertEquals(lonEsperada, bus.longitude(), 0.0001);
        assertEquals("POSTE-BRG-02", bus.proximaParagemId());
        assertEquals("Braga – Gualtar", bus.proximaParagemNome());
        assertEquals(0.125, bus.progresso(), 0.001); // 5 / 40 min
        assertEquals(0, bus.atrasoMinutos());
        assertEquals(EstadoAutocarro.NORMAL, bus.estado());
        assertEquals("SIMULADA", bus.fonteCalculo());
        assertNull(bus.incidenteId());
        assertTrue(bus.velocidadeKmh() > 0);
    }

    @Test
    void interpolaCorretamenteNumTrocoIntermedio() {
        // L1 IDA: Caldas das Taipas = 22 min, Azurém = 34 min → às 10:28 está exatamente a meio (6/12 min)
        List<PosicaoAutocarro> posicoes = estrategiaSimulada.calcularPosicoes(instante(10, 28));
        PosicaoAutocarro bus = encontrar(posicoes, "AA-11-BG");

        Poste taipas = rede.poste("POSTE-GMR-03").orElseThrow();
        Poste azurem = rede.poste("POSTE-GMR-02").orElseThrow();

        assertEquals((taipas.getLatitude() + azurem.getLatitude()) / 2.0, bus.latitude(), 0.0001);
        assertEquals((taipas.getLongitude() + azurem.getLongitude()) / 2.0, bus.longitude(), 0.0001);
        assertEquals("POSTE-GMR-02", bus.proximaParagemId());
        assertEquals(0.7, bus.progresso(), 0.001); // 28 / 40 min
        assertEquals(EstadoAutocarro.NORMAL, bus.estado());
    }

    @Test
    void imprevistoDeAtrasoEmViagemAtrasaAutocarroEMudaEstadoSemAfetarOutroSentido() {
        // Atraso de 15 min na viagem das 10:00 da L1 IDA (autocarro AA-11-BG)
        long inicio = instante(10, 0).toEpochMilli();
        long fim = instante(10, 55).toEpochMilli(); // 40 + 15 min
        Incidente atraso = new Incidente(
                "INC-ATR-01", "L1", Sentido.IDA, "POSTE-GMR-03", null,
                TipoIncidente.ATRASO, 15, "Trânsito intenso na EN101",
                Ambito.VIAGEM, "10:00", "AA-11-BG", inicio, fim,
                "tecnico.braga", "Braga", inicio);
        incidentes.save(atraso);

        // O atraso só conta a partir do local (Caldas das Taipas, min 22), como no GeradorAvisos:
        // as paragens antes do local mantêm a hora prevista.
        Poste gualtar = rede.poste("POSTE-BRG-02").orElseThrow();
        Poste taipas = rede.poste("POSTE-GMR-03").orElseThrow();
        Poste azurem = rede.poste("POSTE-GMR-02").orElseThrow();

        // Às 10:10 passa em Gualtar à hora prevista (paragem antes do local)
        PosicaoAutocarro emGualtar = encontrar(estrategiaSimulada.calcularPosicoes(instante(10, 10)), "AA-11-BG");
        assertEquals(gualtar.getLatitude(), emGualtar.latitude(), 0.0001);
        assertEquals(gualtar.getLongitude(), emGualtar.longitude(), 0.0001);
        assertEquals(0.25, emGualtar.progresso(), 0.001); // 10 / 40

        // Chega às Taipas às 10:37 (10:22 + 15 min): o troço Gualtar → Taipas é feito mais devagar
        PosicaoAutocarro emTaipas = encontrar(estrategiaSimulada.calcularPosicoes(instante(10, 37)), "AA-11-BG");
        assertEquals(taipas.getLatitude(), emTaipas.latitude(), 0.0001);
        assertEquals(taipas.getLongitude(), emTaipas.longitude(), 0.0001);
        assertEquals(0.55, emTaipas.progresso(), 0.001); // 22 / 40

        // Depois do local segue com +15 min: às 10:43 está a meio do troço Taipas → Azurém (min 28 previsto)
        List<PosicaoAutocarro> posicoes = estrategiaSimulada.calcularPosicoes(instante(10, 43));
        PosicaoAutocarro ida = encontrar(posicoes, "AA-11-BG");

        assertEquals(EstadoAutocarro.ATRASADO, ida.estado());
        assertEquals(15, ida.atrasoMinutos());
        assertEquals("INC-ATR-01", ida.incidenteId());
        assertNotNull(ida.detalheEstado());
        assertTrue(ida.detalheEstado().contains("15 min"));
        assertEquals((taipas.getLatitude() + azurem.getLatitude()) / 2.0, ida.latitude(), 0.0001);
        assertEquals((taipas.getLongitude() + azurem.getLongitude()) / 2.0, ida.longitude(), 0.0001);
        assertEquals("POSTE-GMR-02", ida.proximaParagemId());
        assertEquals(0.7, ida.progresso(), 0.001); // 28 / 40

        // O outro sentido da mesma linha (AA-12-BG, VOLTA) não muda
        PosicaoAutocarro volta = encontrar(posicoes, "AA-12-BG");
        assertEquals(Sentido.VOLTA, volta.sentido());
        assertEquals(EstadoAutocarro.NORMAL, volta.estado());
        assertEquals(0, volta.atrasoMinutos());
    }

    @Test
    void corteDeViaEmPeriodoMudaEstadoParaSuprimidoEAplicaAtraso() {
        // Corte de via entre Gualtar e Caldas das Taipas das 10:00 às 11:00 (+10 min)
        long inicio = instante(10, 0).toEpochMilli();
        long fim = instante(11, 0).toEpochMilli();
        Incidente corte = new Incidente(
                "INC-CRT-01", "L1", Sentido.IDA, "POSTE-BRG-02", "POSTE-GMR-03",
                TipoIncidente.CORTE_VIA, 10, "Obras na EN101",
                Ambito.PERIODO, null, null, inicio, fim,
                "tecnico.braga", "Braga", inicio);
        incidentes.save(corte);

        // Viagem das 10:00 passa em Gualtar às 10:10 (dentro do período 10:00–11:00)
        List<PosicaoAutocarro> posicoes = estrategiaSimulada.calcularPosicoes(instante(10, 20));
        PosicaoAutocarro busL1 = encontrar(posicoes, "AA-11-BG");
        PosicaoAutocarro busL2 = encontrar(posicoes, "AB-21-BG");

        assertEquals(EstadoAutocarro.SUPRIMIDO, busL1.estado());
        assertEquals(10, busL1.atrasoMinutos());
        assertEquals("INC-CRT-01", busL1.incidenteId());
        // O atraso conta a partir de Gualtar (local, min 10): chega lá às 10:20 em vez de 10:10
        assertEquals(0.25, busL1.progresso(), 0.001); // 10 / 40

        // Outras linhas não são afetadas
        assertEquals(EstadoAutocarro.NORMAL, busL2.estado());
        assertEquals(0, busL2.atrasoMinutos());
    }

    @Test
    void imprevistoEncerradoNaoAfetaAutocarro() {
        long inicio = instante(10, 0).toEpochMilli();
        long fim = instante(10, 55).toEpochMilli();
        Incidente encerrado = new Incidente(
                "INC-ENC-01", "L1", Sentido.IDA, "POSTE-BRG-02", null,
                TipoIncidente.ATRASO, 20, "Já resolvido",
                Ambito.VIAGEM, "10:00", "AA-11-BG", inicio, fim,
                "tecnico.braga", "Braga", inicio);
        encerrado.encerrar(instante(10, 4).toEpochMilli());
        incidentes.save(encerrado);

        PosicaoAutocarro bus = encontrar(estrategiaSimulada.calcularPosicoes(instante(10, 5)), "AA-11-BG");
        assertEquals(EstadoAutocarro.NORMAL, bus.estado());
        assertEquals(0, bus.atrasoMinutos());
        assertNull(bus.incidenteId());
    }

    @Test
    void simuladorServicePermiteTrocarEstrategiaParaGpsReal() {
        PosicaoGpsRealStrategy gpsReal = new PosicaoGpsRealStrategy();
        Map<String, CalculadorPosicaoStrategy> mapa = Map.of(
                "simulada", estrategiaSimulada,
                "gpsReal", gpsReal);
        SimuladorService servico = new SimuladorService(mapa, estrategiaSimulada, "simulada", relogio);

        // Por defeito usa a estratégia simulada
        assertEquals("SIMULADA", servico.estrategiaAtual().fonteCalculo());
        assertEquals(12, servico.calcularPosicoes().size());

        // Troca em tempo de execução para GPS real (padrão Strategy)
        long agoraMs = instante(10, 5).toEpochMilli();
        gpsReal.registarTelemetria(new PosicaoAutocarro(
                "AA-11-BG", "L1", Sentido.IDA, "Guimarães – Toural", "10:00",
                41.5580, -8.4100, 0.15, 42.0, "POSTE-BRG-02", "Braga – Gualtar",
                0, EstadoAutocarro.NORMAL, null, null, "GPS_REAL", agoraMs));

        servico.definirEstrategia(gpsReal);
        List<PosicaoAutocarro> reais = servico.calcularPosicoes();

        assertEquals("GPS_REAL", servico.estrategiaAtual().fonteCalculo());
        assertEquals(1, reais.size());
        assertEquals("GPS_REAL", reais.get(0).fonteCalculo());
        assertEquals(41.5580, reais.get(0).latitude(), 0.0001);
    }
}
