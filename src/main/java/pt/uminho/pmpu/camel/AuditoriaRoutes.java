package pt.uminho.pmpu.camel;

import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.auditoria.EventoAuditoria;
import pt.uminho.pmpu.auditoria.RegistoAuditoria;
import pt.uminho.pmpu.auditoria.RegistoAuditoriaRepository;

/**
 * Rotas de suporte do (P7): auditoria (tópico pmpu.auditoria → tabela "auditoria") e registo dos erros
 * que chegam ao tópico pmpu.erros. Ficam num RouteBuilder separado, com o tratamento de erros por defeito,
 * para um erro aqui não voltar ao Dead Letter Channel.
 *
 * As rotas só comunicam por tópicos Kafka. A A1 começa em {@code direct:auditoria}, mas quem lá escreve é só
 * o serviço Java {@code AuditoriaService} (ProducerTemplate), não outra rota.
 * O Wire Tap da R2 (antiga A3) e o Dead Letter Channel (E1) publicam diretamente nos tópicos:
 * ver {@link IncidentesRoutes}.
 */
@Component
public class AuditoriaRoutes extends RouteBuilder {

    private final RegistoAuditoriaRepository repositorio;

    @Value("${pmpu.topicos.auditoria}")
    private String topicoAuditoria;

    @Value("${pmpu.topicos.erros}")
    private String topicoErros;

    public AuditoriaRoutes(RegistoAuditoriaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    public void configure() {
        // A1 – Publicar evento de auditoria (entrada do AuditoriaService)
        from("direct:auditoria").routeId("A1-publicar-auditoria")
                .process(ex -> {
                    EventoAuditoria e = ex.getMessage().getBody(EventoAuditoria.class);
                    ex.setProperty("resumo", e.acao() + " " + e.alvo() + " por " + e.autor());
                })
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoAuditoria)
                .log("${routeId} | ${exchangeProperty.resumo} publicado em " + topicoAuditoria);

        // A2 – Guardar auditoria (único escritor da tabela "auditoria")
        from("kafka:" + topicoAuditoria + "?groupId=pmpu-auditoria&autoOffsetReset=earliest")
                .routeId("A2-guardar-auditoria")
                .unmarshal().json(JsonLibrary.Jackson, EventoAuditoria.class)
                .process(ex -> {
                    EventoAuditoria e = ex.getMessage().getBody(EventoAuditoria.class);
                    repositorio.save(new RegistoAuditoria(e));
                    ex.setProperty("resumo", e.acao() + " " + e.alvo() + " (" + e.resultado() + ")");
                })
                .log("${routeId} | auditoria guardada: ${exchangeProperty.resumo}");

        // E2 – Registar na auditoria os erros que chegam ao DLC: lê pmpu.erros e publica em pmpu.auditoria
        from("kafka:" + topicoErros + "?groupId=pmpu-erros&autoOffsetReset=earliest")
                .routeId("E2-registar-erros")
                .unmarshal().json(JsonLibrary.Jackson, MensagemRejeitada.class)
                .process(ex -> {
                    MensagemRejeitada m = ex.getMessage().getBody(MensagemRejeitada.class);
                    ex.setProperty("eventId", m.eventId());
                    ex.getMessage().setBody(new EventoAuditoria("DLQ_ERRO", "sistema", "-",
                            String.valueOf(m.rotaOrigem()), "ERRO", String.valueOf(m.motivo()),
                            System.currentTimeMillis()));
                })
                .log("${routeId} | eventId=${exchangeProperty.eventId} | erro registado na auditoria")
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoAuditoria);
    }
}
