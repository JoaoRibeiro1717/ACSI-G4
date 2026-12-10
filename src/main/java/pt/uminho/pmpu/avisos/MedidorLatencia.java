package pt.uminho.pmpu.avisos;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Segundo "ConcreteObserver": observa os avisos de TODOS os postes e mede quanto tempo passou
 * desde que o técnico registou o imprevisto até o aviso chegar à central (evidência do RNF02: &lt; 10 s).
 * Mostra a vantagem do Observer: acrescentou-se um novo comportamento sem mexer no Subject nem nos ecrãs.
 */
@Component
public class MedidorLatencia implements ObservadorAvisos {

    private static final Logger log = LoggerFactory.getLogger(MedidorLatencia.class);

    private final CentralAvisos central;
    private final AtomicLong contagem = new AtomicLong();
    private final AtomicLong soma = new AtomicLong();
    private final AtomicLong maximo = new AtomicLong();
    private final AtomicLong ultimo = new AtomicLong();

    public MedidorLatencia(CentralAvisos central) {
        this.central = central;
    }

    @PostConstruct
    void registar() {
        central.registar(this);
    }

    @Override
    public String posteObservado() {
        return TODOS;
    }

    @Override
    public void atualizar(AvisoPoste aviso) {
        long ms = System.currentTimeMillis() - aviso.criadoEm();
        contagem.incrementAndGet();
        soma.addAndGet(ms);
        maximo.accumulateAndGet(ms, Math::max);
        ultimo.set(ms);
        log.info("Aviso {} para {} entregue em {} ms ({})", aviso.incidenteId(), aviso.posteId(), ms,
                ms < 10_000 ? "cumpre RNF02 < 10 s" : "NÃO cumpre RNF02");
    }

    public Map<String, Object> resumo() {
        long n = contagem.get();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("avisos", n);
        r.put("ultimoMs", ultimo.get());
        r.put("mediaMs", n == 0 ? 0 : soma.get() / n);
        r.put("maximoMs", maximo.get());
        r.put("metaMs", 10_000);
        return r;
    }
}
