package pt.uminho.pmpu.carga;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.Ocorrencia;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Linha;
import pt.uminho.pmpu.rede.LinhaParagem;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * FERRAMENTA DE TESTE (não faz parte do cenário): teste de elasticidade da rota R2.
 * Publica N imprevistos por segundo diretamente no tópico pmpu.incidentes (ProducerTemplate, chave = linhaId),
 * a rodar pelas 6 linhas para se espalharem pelas 3 partições. Depois lê-se o atraso em GET /api/metricas/latencia
 * (MedidorLatencia: criadoEm → entrega na CentralAvisos) e, no log da R2, que consumidor tratou cada evento.
 *
 * Só existe com pmpu.carga.ativo=true. Os eventos não ficam na tabela "incidentes" (não são imprevistos reais),
 * mas os avisos chegam aos ecrãs abertos: não usar durante a demo.
 *
 * <pre>
 *  mvn spring-boot:run "-Dspring-boot.run.arguments=--pmpu.carga.ativo=true --pmpu.r2.consumidores=1"
 *  curl -X POST "http://localhost:8080/api/teste/carga?porSegundo=20&amp;segundos=30"
 *  curl http://localhost:8080/api/metricas/latencia
 *  (reiniciar com --pmpu.r2.consumidores=3 e repetir)
 * </pre>
 */
@RestController
@RequestMapping("/api/teste/carga")
@ConditionalOnProperty(name = "pmpu.carga.ativo", havingValue = "true")
public class GeradorCargaController {

    private static final Logger log = LoggerFactory.getLogger(GeradorCargaController.class);

    private final ProducerTemplate producer;
    private final GeradorAvisos gerador;
    private final RedeService rede;
    private final ObjectMapper json;

    @Value("${pmpu.topicos.incidentes}")
    private String topicoIncidentes;

    public GeradorCargaController(ProducerTemplate producer, GeradorAvisos gerador, RedeService rede,
                                  ObjectMapper json) {
        this.producer = producer;
        this.gerador = gerador;
        this.rede = rede;
        this.json = json;
    }

    @PostMapping
    public Map<String, Object> gerar(@RequestParam(defaultValue = "10") int porSegundo,
                                     @RequestParam(defaultValue = "10") int segundos) {
        if (porSegundo < 1 || porSegundo > 500 || segundos < 1 || segundos > 300) {
            throw new IllegalArgumentException("porSegundo entre 1 e 500, segundos entre 1 e 300.");
        }
        List<Ocorrencia> locais = locais();
        Thread.ofVirtual().name("gerador-carga").start(() -> publicar(locais, porSegundo, segundos));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("porSegundo", porSegundo);
        r.put("segundos", segundos);
        r.put("total", porSegundo * segundos);
        r.put("resultado", "GET /api/metricas/latencia");
        return r;
    }

    /** Um local válido por linha: atraso de 5 min na paragem do meio (IDA), nos próximos 30 min. */
    private List<Ocorrencia> locais() {
        long agora = System.currentTimeMillis();
        List<Ocorrencia> r = new ArrayList<>();
        for (Linha l : rede.linhas()) {
            List<LinhaParagem> percurso = rede.percurso(l.getId(), Sentido.IDA);
            String poste = percurso.get(percurso.size() / 2).getPosteId();
            r.add(gerador.ocorrencia(new PedidoIncidente("carga", l.getId(), Sentido.IDA, poste, null,
                    TipoIncidente.ATRASO, 5, "teste de carga", Ambito.PERIODO, null, null,
                    agora, agora + 30 * 60_000L, null)));
        }
        return r;
    }

    private void publicar(List<Ocorrencia> locais, int porSegundo, int segundos) {
        long intervaloNs = 1_000_000_000L / porSegundo;
        long inicio = System.nanoTime();
        int total = porSegundo * segundos;
        log.info("Teste de carga: {} imprevistos ({} por segundo durante {} s)", total, porSegundo, segundos);
        for (int n = 0; n < total; n++) {
            long espera = inicio + n * intervaloNs - System.nanoTime();
            if (espera > 0) {
                try {
                    Thread.sleep(espera / 1_000_000, (int) (espera % 1_000_000));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            Ocorrencia o = locais.get(n % locais.size());
            EventoIncidente e = new EventoIncidente(UUID.randomUUID().toString(), Acao.CRIADO, "CARGA-" + n,
                    o.linhaId(), o.sentido(), o.posteId(), o.posteFimId(), o.tipo(), o.atrasoMin(), o.descricao(),
                    o.ambito(), o.partida(), o.autocarro(), o.inicio(), o.fim(), "carga", "-",
                    System.currentTimeMillis());
            producer.sendBodyAndHeader("kafka:" + topicoIncidentes, json(e), KafkaConstants.KEY, o.linhaId());
        }
        log.info("Teste de carga terminado: {} imprevistos publicados em {} ms", total,
                (System.nanoTime() - inicio) / 1_000_000);
    }

    private String json(EventoIncidente e) {
        try {
            return json.writeValueAsString(e);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
