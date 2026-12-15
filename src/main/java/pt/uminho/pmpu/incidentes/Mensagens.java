package pt.uminho.pmpu.incidentes;

import pt.uminho.pmpu.rede.Sentido;

/**
 * Mensagens que entram e circulam no cenário (o "fora da caixa").
 * Ver docs/contratos.md para os exemplos JSON.
 */
public final class Mensagens {

    private Mensagens() {}

    /**
     * Entrada: o que o painel do técnico envia em POST /api/incidentes (e em POST /api/incidentes/previsao).
     *
     * @param posteFimId  fim do troço – só no corte de via
     * @param ambito      VIAGEM ou PERIODO; se vier vazio: VIAGEM no ATRASO, PERIODO nos outros tipos
     * @param partida     (viagem) hora de partida da viagem, "HH:mm"
     * @param autocarro   (viagem) matrícula do autocarro
     * @param inicio      (período) instante de início em ms; vazio = agora
     * @param fim         (período) instante de fim em ms; ou, em alternativa, duracaoMin
     */
    public record PedidoIncidente(String tecnico, String linhaId, Sentido sentido, String posteId, String posteFimId,
                                  TipoIncidente tipo, Integer atrasoMin, String descricao,
                                  Ambito ambito, String partida, String autocarro,
                                  Long inicio, Long fim, Integer duracaoMin) {}

    /** Entrada: o que o painel envia em POST /api/incidentes/{id}/encerrar. */
    public record PedidoEncerrar(String tecnico) {}

    /** Ação do evento publicado no tópico pmpu.incidentes. */
    public enum Acao { CRIADO, ENCERRADO }

    /**
     * Evento publicado no tópico pmpu.incidentes (chave = linhaId). inicio/fim já vêm resolvidos (ms).
     *
     * @param esquema nome do esquema da mensagem ("EventoIncidente")
     * @param versao  versão do esquema (1); a rota R2 rejeita esquemas ou versões que não conhece
     */
    public record EventoIncidente(String esquema, int versao,
                                  String eventId, Acao acao, String incidenteId, String linhaId, Sentido sentido,
                                  String posteId, String posteFimId, TipoIncidente tipo, int atrasoMin,
                                  String descricao, Ambito ambito, String partida, String autocarro,
                                  long inicio, long fim, String tecnico, String municipio, long criadoEm) {

        public static final String ESQUEMA = "EventoIncidente";
        public static final int VERSAO = 1;

        /** Construtor usado pelo código: preenche o esquema e a versão atuais. */
        public EventoIncidente(String eventId, Acao acao, String incidenteId, String linhaId, Sentido sentido,
                               String posteId, String posteFimId, TipoIncidente tipo, int atrasoMin,
                               String descricao, Ambito ambito, String partida, String autocarro,
                               long inicio, long fim, String tecnico, String municipio, long criadoEm) {
            this(ESQUEMA, VERSAO, eventId, acao, incidenteId, linhaId, sentido, posteId, posteFimId, tipo, atrasoMin,
                    descricao, ambito, partida, autocarro, inicio, fim, tecnico, municipio, criadoEm);
        }
    }
}
