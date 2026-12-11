package pt.uminho.pmpu.simulador;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>ConcreteStrategy</b> preparada para extensibilidade futura com telemetria GPS real
 * (equipamentos embarcados OBU dos autocarros, via MQTT/REST).
 *
 * <p>No protótipo M3 não existem autocarros físicos ligados; a classe mantém uma cache de leituras
 * GPS recebidas e devolve apenas as posições recentes (últimos 5 minutos), marcadas com
 * {@code fonteCalculo = "GPS_REAL"}. Para ativar esta estratégia basta configurar
 * {@code pmpu.simulador.estrategia=gpsReal} em {@code application.yml}.</p>
 */
@Component("gpsReal")
public class PosicaoGpsRealStrategy implements CalculadorPosicaoStrategy {

    public static final String FONTE = "GPS_REAL";
    private static final long VALIDADE_TELEMETRIA_MS = 5 * 60_000L;

    private final Map<String, PosicaoAutocarro> ultimasLeituras = new ConcurrentHashMap<>();

    @Override
    public String fonteCalculo() {
        return FONTE;
    }

    /** Regista uma leitura recebida de uma unidade GPS real a bordo de um autocarro. */
    public void registarTelemetria(PosicaoAutocarro leitura) {
        if (leitura == null || leitura.autocarroId() == null) {
            return;
        }
        PosicaoAutocarro normalizada = new PosicaoAutocarro(
                leitura.autocarroId(), leitura.linhaId(), leitura.sentido(), leitura.destino(),
                leitura.partida(), leitura.latitude(), leitura.longitude(), leitura.progresso(),
                leitura.velocidadeKmh(), leitura.proximaParagemId(), leitura.proximaParagemNome(),
                leitura.atrasoMinutos(), leitura.estado(), leitura.incidenteId(), leitura.detalheEstado(),
                FONTE, leitura.timestamp());
        ultimasLeituras.put(normalizada.autocarroId(), normalizada);
    }

    @Override
    public List<PosicaoAutocarro> calcularPosicoes(Instant instante) {
        long limite = instante.toEpochMilli() - VALIDADE_TELEMETRIA_MS;
        return ultimasLeituras.values().stream()
                .filter(p -> p.timestamp() >= limite)
                .sorted(Comparator.comparing(PosicaoAutocarro::linhaId)
                        .thenComparing(PosicaoAutocarro::autocarroId))
                .toList();
    }
}
