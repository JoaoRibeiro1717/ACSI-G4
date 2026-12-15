package pt.uminho.pmpu.auditoria;

import org.apache.camel.ProducerTemplate;
import org.springframework.stereotype.Service;

/**
 * Ponto único para publicar eventos de auditoria ({O6.2.c}).
 * Envia para a rota A1 (direct:auditoria), que publica no tópico pmpu.auditoria
 * (ver pt.uminho.pmpu.camel.AuditoriaRoutes). Só este serviço Java escreve em direct:auditoria:
 * as rotas Camel publicam diretamente no tópico.
 */
@Service
public class AuditoriaService {

    private final ProducerTemplate producer;

    public AuditoriaService(ProducerTemplate producer) {
        this.producer = producer;
    }

    public void registar(String acao, String autor, String municipio, String alvo,
                         String resultado, String detalhes) {
        producer.sendBody("direct:auditoria",
                new EventoAuditoria(acao, autor, municipio, alvo, resultado, detalhes, System.currentTimeMillis()));
    }
}
