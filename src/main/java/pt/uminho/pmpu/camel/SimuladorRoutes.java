package pt.uminho.pmpu.camel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.model.RouteDefinition;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.simulador.CachePosicoes;
import pt.uminho.pmpu.simulador.PosicaoAutocarro;
import pt.uminho.pmpu.simulador.SimuladorService;

import java.util.List;

/**
 * Pipeline Apache Camel do componente (P3) Simulador Sintético:
 *
 * <pre>
 *  [timer configurável] → S1 ─┐
 *  [pmpu.incidentes]    → S3 ─┴→ (pmpu.autocarros.posicoes, chave=autocarroId)
 *                                → S2 → CachePosicoes (ConcurrentHashMap + SSE /api/simulador/stream)
 * </pre>
 *
 * As rotas só comunicam por tópicos Kafka: o temporizador e o cálculo das posições ficam na mesma rota (S1),
 * e a S3 faz o mesmo cálculo em vez de chamar a S1. Os passos comuns estão em {@link #calcularEPublicar}
 * (reutilização de código Java na definição das rotas, não uma rota a chamar outra).
 *
 * EIP usados: Polling/Timer Producer, Splitter (lista de autocarros → 1 mensagem por autocarro),
 * Message Translator (JSON) e Message Channel (tópico Kafka {@code pmpu.autocarros.posicoes}).
 */
@Component
public class SimuladorRoutes extends RouteBuilder {

    private final SimuladorService simulador;
    private final CachePosicoes cache;
    private final ObjectMapper json;

    @Value("${pmpu.topicos.posicoes:pmpu.autocarros.posicoes}")
    private String topicoPosicoes;

    @Value("${pmpu.topicos.incidentes:pmpu.incidentes}")
    private String topicoIncidentes;

    @Value("${pmpu.simulador.intervalo-ms:15000}")
    private long intervaloMs;

    public SimuladorRoutes(SimuladorService simulador, CachePosicoes cache, ObjectMapper json) {
        this.simulador = simulador;
        this.cache = cache;
        this.json = json;
    }

    @Override
    public void configure() {
        // S1 – Temporizador periódico (15 000 ms por defeito para cumprir RNF03; 3 000 ms em modo demo):
        //      recalcula as posições via SimuladorService (Strategy) e publica cada autocarro no Kafka
        calcularEPublicar(from("timer:simulador?delay=2000&period=" + intervaloMs)
                .routeId("S1-publicar-posicoes"));

        // S2 – Consome posições do Kafka, atualiza a cache em memória e difunde via SSE
        //      (uma linha de log por posição, só em DEBUG, para não encher o log)
        from("kafka:" + topicoPosicoes + "?groupId=pmpu-simulador-mapa&autoOffsetReset=latest")
                .routeId("S2-consumir-posicoes")
                .unmarshal().json(JsonLibrary.Jackson, PosicaoAutocarro.class)
                .process(ex -> ex.setProperty("autocarroId",
                        ex.getMessage().getBody(PosicaoAutocarro.class).autocarroId()))
                .bean(cache, "atualizar")
                .log(LoggingLevel.DEBUG, "${routeId} | autocarroId=${exchangeProperty.autocarroId} | posição na cache");

        // S3 – Reage imediatamente a novos imprevistos (ou encerramentos): recalcula e publica as posições
        //      sem esperar pelo temporizador
        calcularEPublicar(from("kafka:" + topicoIncidentes + "?groupId=pmpu-simulador-incidentes&autoOffsetReset=latest")
                .routeId("S3-reagir-incidente")
                .process(ex -> ex.setProperty("eventId", eventId(ex.getMessage().getBody(String.class))))
                .log("${routeId} | eventId=${exchangeProperty.eventId} | imprevisto detetado em " + topicoIncidentes
                        + " – a recalcular posições da frota"));
    }

    /** Lê o eventId só para o log; a S3 não valida o evento (isso é na R2) e aceita qualquer mensagem. */
    private String eventId(String mensagem) {
        try {
            JsonNode no = json.readTree(mensagem);
            return no.hasNonNull("eventId") ? no.get("eventId").asText() : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    /** Passos comuns da S1 e da S3: calcular as posições e publicar uma mensagem por autocarro. */
    private void calcularEPublicar(RouteDefinition rota) {
        rota.bean(simulador, "calcularPosicoes")
                .process(ex -> ex.setProperty("numAutocarros", ex.getMessage().getBody(List.class).size()))
                .split(body())
                    .process(ex -> {
                        String id = ex.getMessage().getBody(PosicaoAutocarro.class).autocarroId();
                        ex.getMessage().setHeader(KafkaConstants.KEY, id);
                        ex.setProperty("autocarroId", id);
                    })
                    .log(LoggingLevel.DEBUG, "${routeId} | autocarroId=${exchangeProperty.autocarroId} | posição publicada")
                    .marshal().json(JsonLibrary.Jackson)
                    .to("kafka:" + topicoPosicoes)
                .end()
                .log(LoggingLevel.DEBUG, "${routeId} | ${exchangeProperty.numAutocarros} posições publicadas em "
                        + topicoPosicoes);
    }
}
