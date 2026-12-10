package pt.uminho.pmpu.avisos;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Padrão GoF Observer – "ConcreteObserver": o ecrã de um poste informativo ({O3.2.2.i}).
 * Cada browser que abre poste.html?id=... cria um EcraPoste ligado por SSE (Server-Sent Events).
 * Ao ser notificado, envia o aviso ao browser. Se o browser estiver desligado, remove-se da central:
 * quando voltar a ligar, recebe o estado atual (os imprevistos ativos), sem perder avisos.
 */
public class EcraPoste implements ObservadorAvisos {

    private final String posteId;
    private final SseEmitter emitter;
    private final CentralAvisos central;

    /** Avisos já entregues (para ignorar mensagens repetidas). Guarda os últimos 200. */
    private final Set<String> entregues = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 200;
        }
    });

    public EcraPoste(String posteId, SseEmitter emitter, CentralAvisos central) {
        this.posteId = posteId;
        this.emitter = emitter;
        this.central = central;
    }

    @Override
    public String posteObservado() {
        return posteId;
    }

    @Override
    public synchronized void atualizar(AvisoPoste aviso) {
        if (!entregues.add(aviso.avisoId())) {
            return; // repetido: já foi mostrado neste ecrã
        }
        enviar("aviso", aviso);
    }

    /** Envia o estado inicial (imprevistos ativos) quando o ecrã liga ou volta a ligar. */
    public synchronized void enviarEstado(Object estado) {
        enviar("estado", estado);
    }

    public synchronized void ping() {
        enviar("ping", Map.of("t", System.currentTimeMillis()));
    }

    private void enviar(String nome, Object dados) {
        try {
            emitter.send(SseEmitter.event().name(nome).data(dados, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // o browser fechou ou perdeu a rede: este ecrã deixa de observar
            central.remover(this);
            emitter.completeWithError(e);
        }
    }
}
