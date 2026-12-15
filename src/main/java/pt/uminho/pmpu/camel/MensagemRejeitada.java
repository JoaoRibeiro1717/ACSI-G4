package pt.uminho.pmpu.camel;

/**
 * Mensagem do tópico pmpu.erros, escrita pelo Dead Letter Channel (E1) quando uma mensagem falha
 * depois das novas tentativas. Ver docs/contratos.md, secção 5.4.
 *
 * @param esquema          nome do esquema da mensagem ("MensagemRejeitada")
 * @param versao           versão do esquema (1)
 * @param erro             sempre "MENSAGEM_REJEITADA"
 * @param motivo           a mensagem da exceção que fez falhar o processamento
 * @param componente       componente do deployment onde a mensagem falhou
 * @param rotaOrigem       rota Camel onde a mensagem falhou (ex.: R2-gerar-avisos)
 * @param eventId          eventId da mensagem original, se se conseguiu ler (para o rastreio nos logs)
 * @param mensagemOriginal a mensagem tal como chegou (JSON)
 * @param timestamp        instante (ms) em que a mensagem foi rejeitada
 */
public record MensagemRejeitada(String esquema, int versao, String erro, String motivo, String componente,
                                String rotaOrigem, String eventId, String mensagemOriginal, long timestamp) {

    public static final String ESQUEMA = "MensagemRejeitada";
    public static final int VERSAO = 1;

    public MensagemRejeitada(String motivo, String componente, String rotaOrigem, String eventId,
                             String mensagemOriginal, long timestamp) {
        this(ESQUEMA, VERSAO, "MENSAGEM_REJEITADA", motivo, componente, rotaOrigem, eventId, mensagemOriginal,
                timestamp);
    }
}
