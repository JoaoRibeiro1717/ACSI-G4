package pt.uminho.pmpu.camel;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.apache.camel.support.processor.idempotent.MemoryIdempotentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.auditoria.EventoAuditoria;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.CentralAvisos;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Pipeline do cenário (Pipes and Filters): imprevisto → avisos → ecrãs dos postes.
 *
 * <pre>
 *  [Painel técnico] → R1 → (pmpu.incidentes, chave=linhaId) → R2 → (pmpu.postes.avisos, chave=posteId) → R3 → CentralAvisos → Ecrãs
 *                                                              R2 ─Wire Tap→ (pmpu.auditoria)
 *  qualquer rota, depois de 2 tentativas falhadas ─Dead Letter Channel (E1)→ (pmpu.erros)
 * </pre>
 *
 * As rotas só comunicam por tópicos Kafka: nenhuma rota envia para um {@code direct:} de outra rota.
 * A R1 começa em {@code direct:publicar-incidente}, mas quem lá escreve é só o serviço Java
 * {@code IncidenteServiceImpl} (ProducerTemplate), não outra rota.
 *
 * EIP usados: Message Channel (tópicos Kafka), Message Translator (JSON), Idempotent Consumer (repetidos),
 * Splitter (1 imprevisto → N postes), Wire Tap (auditoria) e Dead Letter Channel (pmpu.erros).
 *
 * Rastreio: cada rota escreve uma linha no log por passo importante, sempre com o nome da rota e o
 * eventId (ou o avisoId), para se seguir um imprevisto desde o painel até ao poste.
 */
@Component
public class IncidentesRoutes extends RouteBuilder {

    private final GeradorAvisos gerador;
    private final CentralAvisos central;
    private final ValidadorEsquema validadorEsquema;
    private final ObjectMapper json;

    @Value("${pmpu.topicos.incidentes}")
    private String topicoIncidentes;

    @Value("${pmpu.topicos.avisos}")
    private String topicoAvisos;

    /** Entrada da R3: pmpu.postes.avisos, ou pmpu.postes.avisos.filtrados se o teste de recombinação estiver ligado. */
    @Value("#{${pmpu.recombinacao.ativo:false} ? '${pmpu.topicos.avisos-filtrados}' : '${pmpu.topicos.avisos}'}")
    private String topicoEntradaR3;

    @Value("${pmpu.topicos.auditoria}")
    private String topicoAuditoria;

    @Value("${pmpu.topicos.erros}")
    private String topicoErros;

    /** Réplicas da R2: consumidores no mesmo grupo (pmpu-gerador-avisos). Vem do application.yml. */
    @Value("${pmpu.r2.consumidores:3}")
    private int consumidoresR2;

    public IncidentesRoutes(GeradorAvisos gerador, CentralAvisos central, ValidadorEsquema validadorEsquema,
                            ObjectMapper json) {
        this.gerador = gerador;
        this.central = central;
        this.validadorEsquema = validadorEsquema;
        this.json = json;
    }

    @Override
    public void configure() {
        // E1 – Dead Letter Channel: as mensagens que falham (depois de 2 novas tentativas) são publicadas
        // diretamente no tópico pmpu.erros, com a mensagem original, o motivo, o componente e o instante.
        errorHandler(deadLetterChannel("kafka:" + topicoErros)
                .maximumRedeliveries(2)
                .redeliveryDelay(500)
                .useOriginalMessage()
                .onPrepareFailure(this::prepararRejeicao));

        // R1 – Publicar imprevisto: recebe o evento do IncidenteServiceImpl e publica-o no Kafka
        from("direct:publicar-incidente").routeId("R1-publicar-incidente")
                .process(ex -> {
                    EventoIncidente e = ex.getMessage().getBody(EventoIncidente.class);
                    ex.getMessage().setHeader(KafkaConstants.KEY, e.linhaId()); // mesma linha → mesma partição → ordem garantida
                    ex.setProperty("eventId", e.eventId());
                    ex.setProperty("resumo", e.acao() + " " + e.incidenteId() + " na linha " + e.linhaId());
                })
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoIncidentes)
                .log("${routeId} | eventId=${exchangeProperty.eventId} | ${exchangeProperty.resumo}"
                        + " publicado em " + topicoIncidentes);

        // R2 – Gerar avisos: valida, ignora repetidos e cria um aviso por cada poste afetado.
        //
        // Réplicas: a R2 tem "consumersCount" consumidores no mesmo grupo (pmpu-gerador-avisos). O tópico
        // pmpu.incidentes tem 3 partições e o Kafka dá a cada consumidor do grupo partições diferentes, por isso
        // com 3 consumidores cada um fica com uma partição e o trabalho divide-se entre eles.
        // A ordem por linha mantém-se: a R1 publica com chave = linhaId, todos os eventos da mesma linha vão para
        // a mesma partição e uma partição só é lida por um consumidor do grupo, um evento de cada vez.
        // Assim um ENCERRADO nunca é tratado antes do CRIADO da mesma linha. Linhas diferentes podem ser tratadas
        // em paralelo, o que não faz mal porque não afetam os mesmos avisos.
        from("kafka:" + topicoIncidentes + "?groupId=pmpu-gerador-avisos&autoOffsetReset=earliest"
                + "&consumersCount=" + consumidoresR2)
                .routeId("R2-gerar-avisos")
                .unmarshal().json(JsonLibrary.Jackson, EventoIncidente.class)
                .process(ex -> {
                    EventoIncidente e = ex.getMessage().getBody(EventoIncidente.class);
                    ex.setProperty("eventId", e.eventId());
                    ex.setProperty("linhaId", e.linhaId());
                    ex.setProperty("particao", ex.getMessage().getHeader(KafkaConstants.PARTITION));
                    ex.setProperty("consumidor", Thread.currentThread().getName());
                })
                .log("${routeId} | eventId=${exchangeProperty.eventId} | recebido (linha ${exchangeProperty.linhaId},"
                        + " partição ${exchangeProperty.particao}, consumidor \"${exchangeProperty.consumidor}\")")
                .bean(validadorEsquema, "validar")   // esquema e versão conhecidos?
                .bean(gerador, "validarEvento")      // linha, sentido, paragem, âmbito válidos?
                .idempotentConsumer(exchangeProperty("eventId"),
                        MemoryIdempotentRepository.memoryIdempotentRepository(1000))
                        .skipDuplicate(false)
                    .filter(exchangeProperty(Exchange.DUPLICATE_MESSAGE).isEqualTo(true))
                        .log("${routeId} | eventId=${exchangeProperty.eventId} | repetido: ignorado")
                        .stop()
                    .end()
                    .bean(gerador, "gerar")
                    .process(ex -> {
                        @SuppressWarnings("unchecked")
                        List<AvisoPoste> avisos = ex.getMessage().getBody(List.class);
                        ex.setProperty("postes", avisos.stream().map(AvisoPoste::posteId)
                                .collect(Collectors.joining(", ")));
                        ex.setProperty("numAvisos", avisos.size());
                    })
                    .log("${routeId} | eventId=${exchangeProperty.eventId} | ${exchangeProperty.numAvisos} avisos"
                            + " gerados -> [${exchangeProperty.postes}]")
                    .filter(ex -> !ex.getMessage().getBody(List.class).isEmpty()) // há postes afetados?
                        // Wire Tap: uma cópia vai diretamente para pmpu.auditoria ("AVISOS_GERADOS")
                        .wireTap("kafka:" + topicoAuditoria).onPrepare(this::eventoAvisosGerados)
                        // Splitter: um aviso por poste afetado
                        .split(body())
                            .process(ex -> ex.getMessage().setHeader(KafkaConstants.KEY,
                                    ex.getMessage().getBody(AvisoPoste.class).posteId())) // mesmo poste → mesma partição
                            .marshal().json(JsonLibrary.Jackson)
                            .to("kafka:" + topicoAvisos)
                        .end()   // fim do split
                    .end()       // fim do filter
                .end();          // fim do idempotentConsumer

        // R3 – Entregar avisos: lê os avisos e notifica os observadores (Observer)
        from("kafka:" + topicoEntradaR3 + "?groupId=pmpu-central-avisos&autoOffsetReset=earliest")
                .routeId("R3-entregar-avisos")
                .unmarshal().json(JsonLibrary.Jackson, AvisoPoste.class)
                .process(ex -> {
                    AvisoPoste a = ex.getMessage().getBody(AvisoPoste.class);
                    ex.setProperty("eventId", a.eventId());
                    ex.setProperty("avisoId", a.avisoId());
                    ex.setProperty("resumo", a.acao() + " " + a.efeito() + " no " + a.posteId());
                })
                .bean(central, "notificar")
                .log("${routeId} | eventId=${exchangeProperty.eventId} avisoId=${exchangeProperty.avisoId}"
                        + " | entregue à CentralAvisos (${exchangeProperty.resumo})");
    }

    /** Wire Tap da R2: transforma a cópia da lista de avisos num EventoAuditoria (JSON) para pmpu.auditoria. */
    private void eventoAvisosGerados(Exchange ex) throws JsonProcessingException {
        @SuppressWarnings("unchecked")
        List<AvisoPoste> avisos = ex.getMessage().getBody(List.class);
        AvisoPoste a = avisos.get(0);
        String postes = avisos.stream().map(AvisoPoste::posteId).collect(Collectors.joining(", "));
        EventoAuditoria evento = new EventoAuditoria("AVISOS_GERADOS", "sistema", "-", a.linhaId(),
                "SUCESSO", a.incidenteId() + " " + a.acao() + " → " + postes, System.currentTimeMillis());
        ex.getMessage().setBody(json.writeValueAsString(evento));
        ex.getMessage().removeHeader(KafkaConstants.KEY);
    }

    /** Dead Letter Channel (E1): monta a MensagemRejeitada (JSON) que vai para pmpu.erros. */
    private void prepararRejeicao(Exchange ex) throws JsonProcessingException {
        Exception erro = ex.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        String rota = ex.getProperty(Exchange.FAILURE_ROUTE_ID, String.class);
        if (rota == null) {
            rota = ex.getFromRouteId();
        }
        String original = original(ex.getMessage().getBody());
        String eventId = eventId(original);
        MensagemRejeitada m = new MensagemRejeitada(
                erro == null ? "desconhecido" : erro.getMessage(), componente(rota), rota, eventId, original,
                System.currentTimeMillis());
        log.warn("E1-dead-letter | eventId={} | mensagem rejeitada na {} -> {}: {}", eventId, rota, topicoErros,
                m.motivo());
        ex.getMessage().setBody(json.writeValueAsString(m));
    }

    /** A mensagem original como texto: o JSON que veio do Kafka, ou o objeto convertido em JSON (R1). */
    private String original(Object corpo) throws JsonProcessingException {
        if (corpo instanceof byte[] b) {
            return new String(b, StandardCharsets.UTF_8);
        }
        if (corpo == null || corpo instanceof String) {
            return (String) corpo;
        }
        return json.writeValueAsString(corpo);
    }

    /** Tenta ler o eventId da mensagem original (pode não ser JSON válido). */
    private String eventId(String original) {
        try {
            JsonNode no = original == null ? null : json.readTree(original);
            return no != null && no.hasNonNull("eventId") ? no.get("eventId").asText() : null;
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /** Componente do deployment a que pertence cada rota (para a mensagem de erro). */
    private static String componente(String rota) {
        if (rota != null && rota.startsWith("R3")) {
            return "Painel Digital e Heartbeat {O3.2.2.i}";
        }
        return "(P4) Imprevistos e Postes {O3.2.1.c}";
    }
}
