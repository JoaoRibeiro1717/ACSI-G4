package pt.uminho.pmpu.camel;

import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.auditoria.EventoAuditoria;
import pt.uminho.pmpu.auditoria.RegistoAuditoria;
import pt.uminho.pmpu.auditoria.RegistoAuditoriaRepository;
import pt.uminho.pmpu.avisos.AvisoPoste;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Rotas de suporte: auditoria (tópico pmpu.auditoria → tabela "auditoria") e
 * Dead Letter Channel (tópico pmpu.erros). Ficam num RouteBuilder separado,
 * com o tratamento de erros por defeito, para um erro aqui não voltar ao DLC.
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
        // A1 – Publicar evento de auditoria
        from("direct:auditoria").routeId("A1-publicar-auditoria")
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoAuditoria);

        // A2 – Guardar auditoria (único escritor da tabela "auditoria")
        from("kafka:" + topicoAuditoria + "?groupId=pmpu-auditoria&autoOffsetReset=earliest")
                .routeId("A2-guardar-auditoria")
                .unmarshal().json(JsonLibrary.Jackson, EventoAuditoria.class)
                .process(ex -> repositorio.save(new RegistoAuditoria(ex.getMessage().getBody(EventoAuditoria.class))));

        // Wire Tap da R2: regista na auditoria que avisos foram gerados
        from("direct:auditar-avisos").routeId("A3-auditar-avisos")
                .process(ex -> {
                    @SuppressWarnings("unchecked")
                    List<AvisoPoste> avisos = ex.getMessage().getBody(List.class);
                    if (avisos == null || avisos.isEmpty()) {
                        ex.setRouteStop(true);
                        return;
                    }
                    AvisoPoste a = avisos.get(0);
                    String postes = avisos.stream().map(AvisoPoste::posteId).collect(Collectors.joining(", "));
                    ex.getMessage().setBody(new EventoAuditoria("AVISOS_GERADOS", "sistema", "-", a.linhaId(),
                            "SUCESSO", a.incidenteId() + " " + a.acao() + " → " + postes, System.currentTimeMillis()));
                })
                .to("direct:auditoria");

        // E1 – Dead Letter Channel: guarda no tópico pmpu.erros a mensagem original e o motivo
        from("direct:erro").routeId("E1-dead-letter")
                .process(ex -> {
                    Exception erro = ex.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    Object corpo = ex.getMessage().getBody();
                    String original = corpo instanceof byte[] b ? new String(b, StandardCharsets.UTF_8) : String.valueOf(corpo);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("erro", "MENSAGEM_REJEITADA");
                    m.put("motivo", erro == null ? "desconhecido" : erro.getMessage());
                    m.put("rotaOrigem", String.valueOf(ex.getProperty(Exchange.FAILURE_ROUTE_ID)));
                    m.put("mensagemOriginal", original);
                    m.put("timestamp", System.currentTimeMillis());
                    ex.getMessage().setBody(m);
                })
                .log("DLC: mensagem rejeitada – ${body[motivo]}")
                .marshal().json(JsonLibrary.Jackson)
                .to("kafka:" + topicoErros);

        // E2 – Registar na auditoria os erros que chegam ao DLC
        from("kafka:" + topicoErros + "?groupId=pmpu-erros&autoOffsetReset=earliest")
                .routeId("E2-registar-erros")
                .unmarshal().json(JsonLibrary.Jackson, Map.class)
                .process(ex -> {
                    Map<?, ?> m = ex.getMessage().getBody(Map.class);
                    ex.getMessage().setBody(new EventoAuditoria("DLQ_ERRO", "sistema", "-",
                            String.valueOf(m.get("rotaOrigem")), "ERRO", String.valueOf(m.get("motivo")),
                            System.currentTimeMillis()));
                })
                .to("direct:auditoria");
    }
}
