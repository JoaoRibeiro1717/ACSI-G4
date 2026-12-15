package pt.uminho.pmpu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.apache.camel.test.spring.junit5.UseAdviceWith;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.CentralAvisos;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.ObservadorAvisos;
import pt.uminho.pmpu.avisos.Ocorrencia;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Sentido;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Testes das rotas Camel R2 e R3 sem Kafka nem Docker (base de dados H2 em memória, com a rede do rede.json).
 *
 * Com {@link AdviceWith} troca-se a entrada Kafka de cada rota por um {@code direct:} e todos os endpoints
 * {@code kafka:} por endpoints mock ({@code mock:kafka:<tópico>}), incluindo o do Dead Letter Channel.
 * Só arrancam as rotas R2 e R3 (route-filter), para nenhuma rota tentar ligar-se ao Kafka.
 */
@CamelSpringBootTest
@UseAdviceWith
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:rotas;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "camel.springboot.route-filter-include-pattern=R2-*,R3-*",
        "camel.component.kafka.lazy-start-producer=true" // os produtores Kafka reais nunca chegam a ser criados
})
class RotasCamelTest {

    private static final String AVISOS = "mock:kafka:pmpu.postes.avisos";
    private static final String ERROS = "mock:kafka:pmpu.erros";
    private static final String AUDITORIA = "mock:kafka:pmpu.auditoria";

    @Autowired CamelContext camel;
    @Autowired ProducerTemplate producer;
    @Autowired GeradorAvisos gerador;
    @Autowired CentralAvisos central;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparar() throws Exception {
        if (!camel.isStarted()) {
            AdviceWith.adviceWith(camel, "R2-gerar-avisos", r -> {
                r.replaceFromWith("direct:r2");
                r.mockEndpointsAndSkip("kafka:*");
            });
            AdviceWith.adviceWith(camel, "R3-entregar-avisos", r -> r.replaceFromWith("direct:r3"));
            camel.start();
        }
        MockEndpoint.resetMocks(camel);
    }

    @AfterEach
    void limpar() {
        MockEndpoint.resetMocks(camel);
    }

    /** a) Um EventoIncidente válido gera um AvisoPoste por poste afetado, com a chave posteId. */
    @Test
    void r2GeraUmAvisoPorPosteAfetadoComChavePosteId() throws Exception {
        EventoIncidente evento = eventoValido(UUID.randomUUID().toString());
        Set<String> esperados = postesAfetados(evento);
        assertTrue(esperados.size() > 1, "o imprevisto de teste devia afetar várias paragens");

        MockEndpoint avisos = camel.getEndpoint(AVISOS, MockEndpoint.class);
        MockEndpoint auditoria = camel.getEndpoint(AUDITORIA, MockEndpoint.class);
        MockEndpoint erros = camel.getEndpoint(ERROS, MockEndpoint.class);
        avisos.expectedMessageCount(esperados.size());
        auditoria.expectedMessageCount(1); // Wire Tap: AVISOS_GERADOS
        erros.expectedMessageCount(0);

        producer.sendBody("direct:r2", json.writeValueAsString(evento));

        MockEndpoint.assertIsSatisfied(camel, 5, TimeUnit.SECONDS);
        Set<String> postes = avisos.getReceivedExchanges().stream().map(ex -> {
            AvisoPoste a = ler(ex, AvisoPoste.class);
            assertEquals(a.posteId(), ex.getMessage().getHeader(KafkaConstants.KEY), "chave = posteId");
            assertEquals(evento.eventId(), a.eventId());
            assertEquals(AvisoPoste.ESQUEMA, a.esquema());
            assertEquals(AvisoPoste.VERSAO, a.versao());
            return a.posteId();
        }).collect(Collectors.toSet());
        assertEquals(esperados, postes);
        assertTrue(auditoria.getReceivedExchanges().get(0).getMessage().getBody(String.class)
                .contains("AVISOS_GERADOS"));
    }

    /** b) Uma linha que não existe vai para o canal de erros e não gera avisos. */
    @Test
    void r2EnviaEventoComLinhaDesconhecidaParaOCanalDeErros() throws Exception {
        EventoIncidente valido = eventoValido(UUID.randomUUID().toString());
        EventoIncidente invalido = new EventoIncidente(valido.eventId(), Acao.CRIADO, "INC-TESTE", "L9",
                Sentido.IDA, "POSTE-GMR-03", null, TipoIncidente.ATRASO, 15, null, Ambito.PERIODO, null, null,
                valido.inicio(), valido.fim(), "tecnico.braga", "Braga", System.currentTimeMillis());

        JsonNode erro = enviarParaErros(invalido);

        assertEquals("MENSAGEM_REJEITADA", erro.get("erro").asText());
        assertEquals("R2-gerar-avisos", erro.get("rotaOrigem").asText());
        assertEquals(invalido.eventId(), erro.get("eventId").asText());
        assertTrue(erro.get("motivo").asText().contains("L9"), erro.get("motivo").asText());
        assertTrue(erro.get("mensagemOriginal").asText().contains("\"L9\""));
    }

    /** b) Uma versão do esquema que não é suportada também vai para o canal de erros. */
    @Test
    void r2EnviaVersaoDesconhecidaParaOCanalDeErros() throws Exception {
        EventoIncidente v = eventoValido(UUID.randomUUID().toString());
        EventoIncidente versao99 = new EventoIncidente(EventoIncidente.ESQUEMA, 99, v.eventId(), v.acao(),
                v.incidenteId(), v.linhaId(), v.sentido(), v.posteId(), v.posteFimId(), v.tipo(), v.atrasoMin(),
                v.descricao(), v.ambito(), v.partida(), v.autocarro(), v.inicio(), v.fim(), v.tecnico(),
                v.municipio(), v.criadoEm());

        JsonNode erro = enviarParaErros(versao99);

        assertTrue(erro.get("motivo").asText().contains("Versão não suportada"), erro.get("motivo").asText());
        assertEquals("MensagemRejeitada", erro.get("esquema").asText());
        assertEquals(1, erro.get("versao").asInt());
    }

    /** c) O mesmo eventId duas vezes só gera avisos uma vez (Idempotent Consumer). */
    @Test
    void r2IgnoraEventoRepetido() throws Exception {
        EventoIncidente evento = eventoValido(UUID.randomUUID().toString());
        int n = postesAfetados(evento).size();

        MockEndpoint avisos = camel.getEndpoint(AVISOS, MockEndpoint.class);
        avisos.expectedMessageCount(n);

        String mensagem = json.writeValueAsString(evento);
        producer.sendBody("direct:r2", mensagem);
        producer.sendBody("direct:r2", mensagem);

        avisos.assertIsSatisfied(5000);
        Thread.sleep(500); // dá tempo a chegar algum aviso a mais
        assertEquals(n, avisos.getReceivedCounter(), "o repetido não pode gerar avisos");
    }

    /** d) A R3 entrega o AvisoPoste à CentralAvisos, que notifica os observadores (Observer). */
    @Test
    void r3EntregaOAvisoACentralAvisos() throws Exception {
        AvisoPoste aviso = gerador.gerar(eventoValido(UUID.randomUUID().toString())).get(0);
        List<AvisoPoste> recebidos = new CopyOnWriteArrayList<>();
        ObservadorAvisos observador = new ObservadorAvisos() {
            @Override public String posteObservado() { return aviso.posteId(); }
            @Override public void atualizar(AvisoPoste a) { recebidos.add(a); }
        };
        central.registar(observador);
        try {
            producer.sendBody("direct:r3", json.writeValueAsString(aviso));

            assertEquals(1, recebidos.size());
            assertEquals(aviso.avisoId(), recebidos.get(0).avisoId());
            assertEquals(aviso.passagens(), recebidos.get(0).passagens());
        } finally {
            central.remover(observador);
        }
    }

    // ---------- Auxiliares ----------

    /** Atraso de 15 min a partir de Caldas das Taipas (L1, IDA) durante as próximas 2 horas. */
    private EventoIncidente eventoValido(String eventId) {
        long agora = System.currentTimeMillis();
        PedidoIncidente pedido = new PedidoIncidente("tecnico.braga", "L1", Sentido.IDA, "POSTE-GMR-03", null,
                TipoIncidente.ATRASO, 15, "teste", Ambito.PERIODO, null, null, agora, agora + 2 * 3_600_000L, null);
        Ocorrencia o = gerador.ocorrencia(pedido);
        return new EventoIncidente(eventId, Acao.CRIADO, "INC-TESTE", o.linhaId(), o.sentido(), o.posteId(),
                o.posteFimId(), o.tipo(), o.atrasoMin(), o.descricao(), o.ambito(), o.partida(), o.autocarro(),
                o.inicio(), o.fim(), "tecnico.braga", "Braga", agora);
    }

    /** O que a R2 deve gerar: a mesma regra do GeradorAvisos, chamada diretamente. */
    private Set<String> postesAfetados(EventoIncidente e) {
        return gerador.gerar(e).stream().map(AvisoPoste::posteId).collect(Collectors.toSet());
    }

    /** Envia para a R2 uma mensagem que deve falhar e devolve a mensagem que chegou a pmpu.erros. */
    private JsonNode enviarParaErros(EventoIncidente evento) throws Exception {
        MockEndpoint avisos = camel.getEndpoint(AVISOS, MockEndpoint.class);
        MockEndpoint erros = camel.getEndpoint(ERROS, MockEndpoint.class);
        avisos.expectedMessageCount(0);
        erros.expectedMessageCount(1);

        producer.sendBody("direct:r2", json.writeValueAsString(evento));

        MockEndpoint.assertIsSatisfied(camel, 5, TimeUnit.SECONDS);
        return json.readTree(erros.getReceivedExchanges().get(0).getMessage().getBody(String.class));
    }

    private <T> T ler(Exchange ex, Class<T> tipo) {
        try {
            return json.readValue(ex.getMessage().getBody(String.class), tipo);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
