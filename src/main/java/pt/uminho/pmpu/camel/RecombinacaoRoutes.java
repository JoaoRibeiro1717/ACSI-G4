package pt.uminho.pmpu.camel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Teste de recombinação do pipeline (propriedade 5 do Pipes and Filters do M2): um filter novo, a R2b,
 * inserido entre a R2 e a R3 sem alterar a lógica das rotas existentes.
 *
 * <pre>
 *  interruptor desligado (por defeito):  R2 → (pmpu.postes.avisos) → R3
 *  interruptor ligado:                   R2 → (pmpu.postes.avisos) → R2b → (pmpu.postes.avisos.filtrados) → R3
 * </pre>
 *
 * A R2b lê os avisos que a R2 publica, conta os avisos de cada poste, escreve-os no log e volta a publicá-los
 * SEM os alterar num tópico novo, com a mesma chave (posteId), para a ordem por poste se manter.
 * O interruptor é {@code pmpu.recombinacao.ativo} (application.yml): com {@code false} esta rota não arranca e
 * a R3 lê {@code pmpu.postes.avisos} como sempre; com {@code true} a rota arranca e a R3 passa a ler
 * {@code pmpu.postes.avisos.filtrados} (o tópico de entrada da R3 vem da configuração, ver {@link IncidentesRoutes}).
 */
@Component
public class RecombinacaoRoutes extends RouteBuilder {

    private final ObjectMapper json;

    /** Contagem de avisos por poste desde que a aplicação arrancou. */
    private final Map<String, Long> avisosPorPoste = new ConcurrentHashMap<>();

    @Value("${pmpu.recombinacao.ativo:false}")
    private boolean ativo;

    /** Entrada da R2b: o mesmo tópico onde a R2 publica. */
    @Value("${pmpu.topicos.avisos}")
    private String topicoAvisos;

    /** Saída da R2b: o tópico novo que a R3 lê quando o interruptor está ligado. */
    @Value("${pmpu.topicos.avisos-filtrados}")
    private String topicoAvisosFiltrados;

    public RecombinacaoRoutes(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void configure() {
        // R2b – Monitorizar avisos: consumidor de um grupo próprio (pmpu-monitor-avisos), por isso não tira
        // mensagens à R3 nem a outros consumidores de pmpu.postes.avisos.
        // autoOffsetReset=latest: na primeira vez que se liga o interruptor, a R2b começa nos avisos novos e não
        // reenvia para os ecrãs os avisos do último dia que ainda estão no tópico.
        from("kafka:" + topicoAvisos + "?groupId=pmpu-monitor-avisos&autoOffsetReset=latest")
                .routeId("R2b-monitorizar-avisos")
                .autoStartup(ativo) // desligado por defeito: a rota existe mas não arranca
                .process(ex -> {
                    // Lê só uma cópia do JSON para o log e para a chave; o corpo da mensagem não é alterado.
                    JsonNode aviso = json.readTree(ex.getMessage().getBody(String.class));
                    String posteId = aviso.path("posteId").asText();
                    ex.setProperty("eventId", aviso.path("eventId").asText());
                    ex.setProperty("avisoId", aviso.path("avisoId").asText());
                    ex.setProperty("posteId", posteId);
                    ex.setProperty("contagem", avisosPorPoste.merge(posteId, 1L, Long::sum));
                    ex.getMessage().setHeader(KafkaConstants.KEY, posteId); // mesma chave: mesmo poste → mesma partição
                })
                .log("${routeId} | eventId=${exchangeProperty.eventId} avisoId=${exchangeProperty.avisoId}"
                        + " | ${exchangeProperty.contagem}.º aviso do ${exchangeProperty.posteId},"
                        + " reencaminhado sem alterações para " + topicoAvisosFiltrados)
                .to("kafka:" + topicoAvisosFiltrados);
    }
}
