package pt.uminho.pmpu.simulador;

import pt.uminho.pmpu.rede.Sentido;

/**
 * Mensagem JSON com a posição atual de um autocarro em circulação.
 * Publicada no tópico Kafka {@code pmpu.autocarros.posicoes} (chave = {@code autocarroId})
 * e difundida por SSE para o mapa em tempo real do Painel Técnico ({O3.2.1.i}).
 * Os campos {@code esquema} ("PosicaoAutocarro") e {@code versao} (1) identificam o formato da mensagem.
 */
public record PosicaoAutocarro(
        String esquema,
        int versao,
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

    public static final String ESQUEMA = "PosicaoAutocarro";
    public static final int VERSAO = 1;

    /** Construtor usado pelo código: preenche o esquema e a versão atuais. */
    public PosicaoAutocarro(String autocarroId, String linhaId, Sentido sentido, String destino, String partida,
                            double latitude, double longitude, double progresso, double velocidadeKmh,
                            String proximaParagemId, String proximaParagemNome, int atrasoMinutos,
                            EstadoAutocarro estado, String incidenteId, String detalheEstado,
                            String fonteCalculo, long timestamp) {
        this(ESQUEMA, VERSAO, autocarroId, linhaId, sentido, destino, partida, latitude, longitude, progresso,
                velocidadeKmh, proximaParagemId, proximaParagemNome, atrasoMinutos, estado, incidenteId,
                detalheEstado, fonteCalculo, timestamp);
    }
}
