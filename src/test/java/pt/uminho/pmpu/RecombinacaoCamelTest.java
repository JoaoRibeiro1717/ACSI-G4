package pt.uminho.pmpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.model.ModelCamelContext;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.apache.camel.test.spring.junit5.UseAdviceWith;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.Ocorrencia;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Sentido;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Teste de recombinação do pipeline: a rota nova R2b (filter entre a R2 e a R3), sem Kafka nem Docker.
 *
 * Liga o interruptor ({@code pmpu.recombinacao.ativo=true}) e verifica que:
 * <ul>
 *   <li>a R2b publica o AvisoPoste em pmpu.postes.avisos.filtrados exatamente como o recebeu, com a chave posteId;</li>
 *   <li>a R3 passa a ler pmpu.postes.avisos.filtrados (o tópico vem da configuração).</li>
 * </ul>
 * Só se carregam as rotas R2b e R3 (route-filter); com {@link AdviceWith} as entradas Kafka passam a
 * {@code direct:} e os endpoints {@code kafka:} passam a mock.
 */
@CamelSpringBootTest
@UseAdviceWith
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:recombinacao;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "camel.springboot.route-filter-include-pattern=R2b-*,R3-*",
        "camel.component.kafka.lazy-start-producer=true",
        "pmpu.recombinacao.ativo=true"
})
class RecombinacaoCamelTest {

    private static final String FILTRADOS = "mock:kafka:pmpu.postes.avisos.filtrados";

    @Autowired CamelContext camel;
    @Autowired ProducerTemplate producer;
    @Autowired GeradorAvisos gerador;
    @Autowired ObjectMapper json;

    /** Tópico que a R3 lia antes de o AdviceWith trocar a entrada por um direct:. */
    private static String entradaOriginalR3;

    @BeforeEach
    void preparar() throws Exception {
        if (!camel.isStarted()) {
            entradaOriginalR3 = ((ModelCamelContext) camel).getRouteDefinition("R3-entregar-avisos")
                    .getInput().getEndpointUri();
            AdviceWith.adviceWith(camel, "R2b-monitorizar-avisos", r -> {
                r.replaceFromWith("direct:r2b");
                r.mockEndpointsAndSkip("kafka:*");
            });
            AdviceWith.adviceWith(camel, "R3-entregar-avisos", r -> r.replaceFromWith("direct:r3"));
            camel.start();
        }
        MockEndpoint.resetMocks(camel);
    }

    /** Um AvisoPoste entra na R2b e sai igual, com a mesma chave posteId, no tópico novo. */
    @Test
    void r2bReencaminhaOAvisoSemAlteracoesComChavePosteId() throws Exception {
        AvisoPoste aviso = gerador.gerar(eventoValido(UUID.randomUUID().toString())).get(0);
        String mensagem = json.writeValueAsString(aviso);

        MockEndpoint filtrados = camel.getEndpoint(FILTRADOS, MockEndpoint.class);
        filtrados.expectedMessageCount(1);

        producer.sendBody("direct:r2b", mensagem);

        MockEndpoint.assertIsSatisfied(camel, 5, TimeUnit.SECONDS);
        Exchange saida = filtrados.getReceivedExchanges().get(0);
        assertEquals(mensagem, saida.getMessage().getBody(String.class), "o aviso não pode ser alterado");
        assertEquals(aviso, json.readValue(saida.getMessage().getBody(String.class), AvisoPoste.class));
        assertEquals(aviso.posteId(), saida.getMessage().getHeader(KafkaConstants.KEY), "chave = posteId");
    }

    /** Com o interruptor ligado, a R3 lê o tópico novo. */
    @Test
    void r3LeOTopicoFiltradoComOInterruptorLigado() {
        assertTrue(entradaOriginalR3.startsWith("kafka:pmpu.postes.avisos.filtrados?"), entradaOriginalR3);
    }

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
}
