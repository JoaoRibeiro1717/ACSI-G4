package pt.uminho.pmpu.simulador;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Cache em memória da última posição conhecida de cada autocarro (alimentada pela rota Camel
 * consumidora de {@code pmpu.autocarros.posicoes}) e difusor SSE para o mapa do Painel Técnico ({O3.2.1.i}).
 */
@Component
public class CachePosicoes {

    private static final Logger log = LoggerFactory.getLogger(CachePosicoes.class);

    private final ConcurrentHashMap<String, PosicaoAutocarro> posicoes = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<SseEmitter> clientes = new CopyOnWriteArrayList<>();

    /** Atualiza a posição em cache e difunde o evento SSE "posicao" para todos os painéis ligados. */
    public void atualizar(PosicaoAutocarro posicao) {
        if (posicao == null || posicao.autocarroId() == null) {
            return;
        }
        posicoes.put(posicao.autocarroId(), posicao);
        difundir("posicao", posicao);
    }

    /** Devolve todas as posições conhecidas, ordenadas por linha e matrícula. */
    public List<PosicaoAutocarro> todas() {
        return posicoes.values().stream()
                .sorted(Comparator.comparing(PosicaoAutocarro::linhaId)
                        .thenComparing(PosicaoAutocarro::autocarroId))
                .toList();
    }

    /** Abre uma ligação SSE para o mapa do Painel Técnico e envia de imediato o estado atual. */
    public SseEmitter ligar() {
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> clientes.remove(emitter));
        emitter.onTimeout(() -> clientes.remove(emitter));
        emitter.onError(e -> clientes.remove(emitter));
        clientes.add(emitter);

        try {
            emitter.send(SseEmitter.event().name("estado").data(todas()));
        } catch (IOException | IllegalStateException e) {
            clientes.remove(emitter);
            log.debug("Cliente SSE do simulador desligou-se ao receber estado inicial: {}", e.getMessage());
        }
        return emitter;
    }

    /** Envia um ping periódico para detetar ligações SSE terminadas. */
    public void heartbeat() {
        difundir("ping", Map.of("t", System.currentTimeMillis()));
    }

    public int clientesLigados() {
        return clientes.size();
    }

    private void difundir(String evento, Object dados) {
        for (SseEmitter emitter : clientes) {
            try {
                emitter.send(SseEmitter.event().name(evento).data(dados));
            } catch (IOException | IllegalStateException e) {
                clientes.remove(emitter);
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // já terminado
                }
            }
        }
    }
}
