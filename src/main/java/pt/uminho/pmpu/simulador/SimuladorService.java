package pt.uminho.pmpu.simulador;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <b>Context</b> do padrão GoF Strategy no componente (P3) Simulador Sintético.
 * Delega o cálculo das posições dos autocarros na estratégia ativa ({@link CalculadorPosicaoStrategy}),
 * escolhida por configuração ({@code pmpu.simulador.estrategia}) ou substituível em tempo de execução.
 */
@Service
public class SimuladorService {

    private static final Logger log = LoggerFactory.getLogger(SimuladorService.class);

    private final Clock relogio;
    private volatile CalculadorPosicaoStrategy estrategia;

    public SimuladorService(Map<String, CalculadorPosicaoStrategy> estrategias,
                            CalculadorPosicaoStrategy estrategiaPorOmissao,
                            @Value("${pmpu.simulador.estrategia:simulada}") String nomeConfigurado,
                            Clock relogio) {
        this.relogio = relogio;
        CalculadorPosicaoStrategy escolhida = estrategias.getOrDefault(nomeConfigurado, estrategiaPorOmissao);
        this.estrategia = Objects.requireNonNull(escolhida, "Estratégia de cálculo de posição obrigatória");
        log.info("Simulador (P3) inicializado com a estratégia: {}", this.estrategia.fonteCalculo());
    }

    /** Calcula as posições atuais de todos os autocarros usando a estratégia ativa. */
    public List<PosicaoAutocarro> calcularPosicoes() {
        return estrategia.calcularPosicoes(relogio.instant());
    }

    /** Permite alternar a estratégia de cálculo em tempo de execução (ex.: simulada → GPS real). */
    public void definirEstrategia(CalculadorPosicaoStrategy novaEstrategia) {
        this.estrategia = Objects.requireNonNull(novaEstrategia, "A estratégia não pode ser nula");
        log.info("Simulador (P3) mudou de estratégia para: {}", novaEstrategia.fonteCalculo());
    }

    public CalculadorPosicaoStrategy estrategiaAtual() {
        return estrategia;
    }
}
