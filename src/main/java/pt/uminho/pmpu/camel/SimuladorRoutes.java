package pt.uminho.pmpu.camel;

import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.simulador.CachePosicoes;
import pt.uminho.pmpu.simulador.PosicaoAutocarro;
import pt.uminho.pmpu.simulador.SimuladorService;

/**
 * Pipeline Apache Camel do componente (P3) Simulador Sintético:
 *
 * <pre>
 *  [timer configurável / pmpu.incidentes] → S1 → (pmpu.autocarros.posicoes, chave=autocarroId)
 *                                         → S2 → CachePosicoes (ConcurrentHashMap + SSE /api/simulador/stream)
 * </pre>
 *
 * EIP usados: Polling/Timer Producer, Splitter (lista de autocarros → 1 mensagem por autocarro),
 * Message Translator (JSON) e Message Channel (tópico Kafka {@code pmpu.autocarros.posicoes}).
 */
@Component
public class SimuladorRoutes extends RouteBuilder {

    private final SimuladorService simulador;
    private final CachePosicoes cache;

    @Value("${pmpu.topicos.posicoes:pmpu.autocarros.posicoes}")
    private String topicoPosicoes;

    @Value("${pmpu.topicos.incidentes:pmpu.incidentes}")
    private String topicoIncidentes;

    @Value("${pmpu.simulador.intervalo-ms:15000}")
    private long intervaloMs;

    public SimuladorRoutes(SimuladorService simulador, CachePosicoes cache) {
        this.simulador = simulador;
        this.cache = cache;
    }

    @Override
    public void configure() {
        // S1a – Temporizador periódico (15 000 ms por defeito para cumprir RNF03; 3 000 ms em modo demo)
        from("timer:simulador?delay=2000&period=" + intervaloMs)
                .routeId("S1-timer-simulador")
                .to("direct:simular-posicoes");

        // S1b – Recalcula posições via SimuladorService (Strategy) e publica cada autocarro no Kafka
        from("direct:simular-posicoes")
                .routeId("S1-publicar-posicoes")
                .bean(simulador, "calcularPosicoes")
                .split(body())
                    .process(ex -> ex.getMessage().setHeader(KafkaConstants.KEY,
                            ex.getMessage().getBody(PosicaoAutocarro.class).autocarroId()))
                    .marshal().json(JsonLibrary.Jackson)
                    .to("kafka:" + topicoPosicoes)
                .end();

        // S2 – Consome posições do Kafka, atualiza a cache em memória e difunde via SSE
        from("kafka:" + topicoPosicoes + "?groupId=pmpu-simulador-mapa&autoOffsetReset=latest")
                .routeId("S2-consumir-posicoes")
                .unmarshal().json(JsonLibrary.Jackson, PosicaoAutocarro.class)
                .bean(cache, "atualizar");

        // S3 – Reage imediatamente a novos imprevistos (ou encerramentos) para atualizar o mapa sem esperar pelo timer
        from("kafka:" + topicoIncidentes + "?groupId=pmpu-simulador-incidentes&autoOffsetReset=latest")
                .routeId("S3-reagir-incidente")
                .log("S3: imprevisto detetado em " + topicoIncidentes + " – a recalcular posições da frota")
                .to("direct:simular-posicoes");
    }
}
