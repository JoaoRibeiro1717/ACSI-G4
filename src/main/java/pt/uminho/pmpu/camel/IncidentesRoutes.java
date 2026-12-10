package pt.uminho.pmpu.camel;

import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.apache.camel.support.processor.idempotent.MemoryIdempotentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.CentralAvisos;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;

/**
 * Pipeline do cenário (Pipes and Filters): imprevisto → avisos → ecrãs dos postes.
 *
 * <pre>
 *  [Painel técnico] → R1 → (pmpu.incidentes, chave=linhaId) → R2 → (pmpu.postes.avisos, chave=posteId) → R3 → CentralAvisos → Ecrãs
 * </pre>
 *
 * EIP usados: Message Channel (tópicos Kafka), Message Translator (JSON), Idempotent Consumer (repetidos),
 * Splitter (1 imprevisto → N postes), Wire Tap (auditoria) e Dead Letter Channel (pmpu.erros).
 */
@Component
public class IncidentesRoutes extends RouteBuilder {

    private final GeradorAvisos gerador;
    private final CentralAvisos central;

    @Value("${pmpu.topicos.incidentes}")
    private String topicoIncidentes;

    @Value("${pmpu.topicos.avisos}")
    private String topicoAvisos;

    public IncidentesRoutes(GeradorAvisos gerador, CentralAvisos central) {
        this.gerador = gerador;
        this.central = central;
    }

    @Override
    public void configure() {
        // Mensagens que falham (depois de 2 tentativas) vão para o Dead Letter Channel (ver ErrosRoutes)
        errorHandler(deadLetterChannel("direct:erro")
                .maximumRedeliveries(2)
                .redeliveryDelay(500)
                .useOriginalMessage());

        // R1 – Publicar imprevisto: recebe o evento do IncidenteServiceImpl e publica-o no Kafka
        from("direct:publicar-incidente").routeId("R1-publicar-incidente")
                .process(ex -> {
                    EventoIncidente e = ex.getMessage().getBody(EventoIncidente.class);
                    ex.getMessage().setHeader(KafkaConstants.KEY, e.linhaId()); // mesma linha → mesma partição → ordem garantida
                    ex.getMessage().setHeader("eventId", e.eventId());
                })
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoIncidentes)
                .log("R1: imprevisto publicado em " + topicoIncidentes + " (linha ${header." + KafkaConstants.KEY + "})");

        // R2 – Gerar avisos: valida, ignora repetidos e cria um aviso por cada poste afetado
        from("kafka:" + topicoIncidentes + "?groupId=pmpu-gerador-avisos&autoOffsetReset=earliest")
                .routeId("R2-gerar-avisos")
                .unmarshal().json(JsonLibrary.Jackson, EventoIncidente.class)
                .bean(gerador, "validarEvento")
                .process(ex -> ex.setProperty("eventId", ex.getMessage().getBody(EventoIncidente.class).eventId()))
                .idempotentConsumer(exchangeProperty("eventId"),
                        MemoryIdempotentRepository.memoryIdempotentRepository(1000))
                    .bean(gerador, "gerar")
                    .wireTap("direct:auditar-avisos")
                    .split(body())
                        .process(ex -> ex.getMessage().setHeader(KafkaConstants.KEY,
                                ex.getMessage().getBody(AvisoPoste.class).posteId())) // mesmo poste → mesma partição
                        .marshal().json(JsonLibrary.Jackson)
                        .to("kafka:" + topicoAvisos)
                    .end()
                .end()
                .log("R2: avisos gerados para o imprevisto ${exchangeProperty.eventId}");

        // R3 – Entregar avisos: lê os avisos e notifica os observadores (Observer)
        from("kafka:" + topicoAvisos + "?groupId=pmpu-central-avisos&autoOffsetReset=earliest")
                .routeId("R3-entregar-avisos")
                .unmarshal().json(JsonLibrary.Jackson, AvisoPoste.class)
                .bean(central, "notificar");
    }
}
