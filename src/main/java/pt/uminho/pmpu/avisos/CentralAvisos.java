package pt.uminho.pmpu.avisos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/**
 * Padrão GoF Observer (behavioral) – papel "Subject" (ConcreteSubject).
 * Mantém a lista de observadores por poste e notifica-os quando a rota Camel
 * entrega um aviso vindo do tópico pmpu.postes.avisos.
 * O Subject não sabe como cada observador reage: o ecrã mostra o aviso, o medidor regista a latência.
 */
@Component
public class CentralAvisos {

    private static final Logger log = LoggerFactory.getLogger(CentralAvisos.class);

    private final Map<String, List<ObservadorAvisos>> observadores = new ConcurrentHashMap<>();

    public void registar(ObservadorAvisos o) {
        observadores.computeIfAbsent(o.posteObservado(), k -> new CopyOnWriteArrayList<>()).add(o);
        log.info("Observador registado para {} ({} no total)", o.posteObservado(), total());
    }

    public void remover(ObservadorAvisos o) {
        List<ObservadorAvisos> lista = observadores.get(o.posteObservado());
        if (lista != null && lista.remove(o)) {
            log.info("Observador removido de {} ({} no total)", o.posteObservado(), total());
        }
    }

    /** Notifica os observadores do poste do aviso e os que observam todos os postes. */
    public void notificar(AvisoPoste aviso) {
        Stream.concat(
                observadores.getOrDefault(aviso.posteId(), List.of()).stream(),
                observadores.getOrDefault(ObservadorAvisos.TODOS, List.of()).stream()
        ).forEach(o -> {
            try {
                o.atualizar(aviso);
            } catch (RuntimeException e) {
                // a falha de um observador (ex.: poste offline) não afeta os restantes (RNF11)
                log.warn("Falha ao notificar observador de {}: {}", o.posteObservado(), e.getMessage());
            }
        });
    }

    /** Quantos ecrãs estão ligados a cada poste (para o painel do técnico). */
    public Map<String, Integer> ecrasLigados() {
        Map<String, Integer> r = new ConcurrentHashMap<>();
        observadores.forEach((poste, lista) -> {
            long n = lista.stream().filter(o -> o instanceof EcraPoste).count();
            if (!ObservadorAvisos.TODOS.equals(poste)) {
                r.put(poste, (int) n);
            }
        });
        return r;
    }

    /** Envia um sinal aos ecrãs para detetar os que se desligaram. */
    public void heartbeat() {
        observadores.values().forEach(lista -> lista.stream()
                .filter(o -> o instanceof EcraPoste)
                .map(o -> (EcraPoste) o)
                .forEach(EcraPoste::ping));
    }

    private int total() {
        return observadores.values().stream().mapToInt(List::size).sum();
    }
}
