package pt.uminho.pmpu.avisos;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.rede.RedeService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ligação dos ecrãs dos postes ({O3.2.2.i}). No sistema real os postes falariam MQTT por 4G/5G;
 * no protótipo cada poste é um browser ligado por SSE (Server-Sent Events).
 */
@RestController
@RequestMapping("/api")
public class PosteController {

    private final CentralAvisos central;
    private final RedeService rede;
    private final IncidenteRepository incidentes;
    private final GeradorAvisos gerador;
    private final MedidorLatencia medidor;

    public PosteController(CentralAvisos central, RedeService rede, IncidenteRepository incidentes,
                           GeradorAvisos gerador, MedidorLatencia medidor) {
        this.central = central;
        this.rede = rede;
        this.incidentes = incidentes;
        this.gerador = gerador;
        this.medidor = medidor;
    }

    /** O browser do poste abre esta ligação e fica à escuta de avisos. */
    @GetMapping(path = "/postes/{posteId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> ligar(@PathVariable String posteId) {
        if (rede.poste(posteId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        SseEmitter emitter = new SseEmitter(0L); // sem timeout
        EcraPoste ecra = new EcraPoste(posteId, emitter, central);
        emitter.onCompletion(() -> central.remover(ecra));
        emitter.onTimeout(() -> central.remover(ecra));
        emitter.onError(e -> central.remover(ecra));

        central.registar(ecra);

        // Estado atual: imprevistos ativos nas linhas deste poste, recalculados agora
        // (recupera o que perdeu enquanto esteve offline)
        List<AvisoPoste> ativos = incidentes.findByAtivoTrueAndLinhaIdIn(rede.linhasDoPoste(posteId)).stream()
                .flatMap(i -> gerador.avisoAtivo(posteId, i).stream()).toList();
        ecra.enviarEstado(ativos);

        return ResponseEntity.ok(emitter);
    }

    @GetMapping("/postes/ligados")
    public Map<String, Integer> ligados() {
        return central.ecrasLigados();
    }

    /** Avisos que cada poste está a mostrar agora (para os cartões das paragens no painel do técnico). */
    @GetMapping("/postes/avisos")
    public Map<String, List<AvisoPoste>> avisosPorPoste() {
        Map<String, List<AvisoPoste>> r = new TreeMap<>();
        incidentes.findByAtivoTrueOrderByCriadoEmAsc().stream()
                .flatMap(i -> gerador.avisosAtivos(i).stream())
                .forEach(a -> r.computeIfAbsent(a.posteId(), k -> new ArrayList<>()).add(a));
        return r;
    }

    @GetMapping("/metricas/latencia")
    public Map<String, Object> latencia() {
        return medidor.resumo();
    }

    /** De 10 em 10 s envia um "ping" aos ecrãs para detetar os que se desligaram. */
    @Scheduled(fixedRate = 10_000)
    public void heartbeat() {
        central.heartbeat();
    }
}
