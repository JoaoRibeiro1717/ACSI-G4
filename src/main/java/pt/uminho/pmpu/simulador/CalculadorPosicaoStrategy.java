package pt.uminho.pmpu.simulador;

import java.time.Instant;
import java.util.List;

/**
 * Padrão GoF <b>Strategy</b> (behavioral) do componente (P3) Simulador Sintético.
 * Define o contrato para o cálculo da posição em tempo real dos autocarros em circulação,
 * permitindo alternar entre simulação sintética ({@link PosicaoSimuladaStrategy}) e telemetria
 * GPS real ({@link PosicaoGpsRealStrategy}) sem alterar o {@link SimuladorService} nem as rotas Camel.
 */
public interface CalculadorPosicaoStrategy {

    /** Identificador da fonte de cálculo (ex.: {@code SIMULADA} ou {@code GPS_REAL}). */
    String fonteCalculo();

    /** Calcula as posições atuais de todos os autocarros em circulação num determinado instante. */
    List<PosicaoAutocarro> calcularPosicoes(Instant instante);
}
