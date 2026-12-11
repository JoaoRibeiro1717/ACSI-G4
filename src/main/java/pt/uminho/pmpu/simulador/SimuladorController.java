package pt.uminho.pmpu.simulador;

import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * Endpoints REST e SSE do componente (P3) Simulador Sintético, consumidos pelo mapa em tempo real
 * integrado no Painel Técnico ({O3.2.1.i}).
 */
@RestController
@RequestMapping("/api/simulador")
public class SimuladorController {

    private final CachePosicoes cache;

    public SimuladorController(CachePosicoes cache) {
        this.cache = cache;
    }

    /** Última posição conhecida de cada autocarro em circulação. */
    @GetMapping("/posicoes")
    public List<PosicaoAutocarro> posicoes() {
        return cache.todas();
    }

    /** Fluxo SSE em tempo real das posições (evento inicial "estado" + atualizações "posicao"). */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return cache.ligar();
    }

    /** Heartbeat SSE de 10 em 10 s para limpar ligações de browsers fechados. */
    @Scheduled(fixedRate = 10_000)
    public void heartbeat() {
        cache.heartbeat();
    }
}
