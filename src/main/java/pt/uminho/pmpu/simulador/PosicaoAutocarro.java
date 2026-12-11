package pt.uminho.pmpu.simulador;

import pt.uminho.pmpu.rede.Sentido;

/**
 * Mensagem JSON com a posição atual de um autocarro em circulação.
 * Publicada no tópico Kafka {@code pmpu.autocarros.posicoes} (chave = {@code autocarroId})
 * e difundida por SSE para o mapa em tempo real do Painel Técnico ({O3.2.1.i}).
 */
public record PosicaoAutocarro(
        String autocarroId,
        String linhaId,
        Sentido sentido,
        String destino,
        String partida,
        double latitude,
        double longitude,
        double progresso,
        double velocidadeKmh,
        String proximaParagemId,
        String proximaParagemNome,
        int atrasoMinutos,
        EstadoAutocarro estado,
        String incidenteId,
        String detalheEstado,
        String fonteCalculo,
        long timestamp
) {
}
