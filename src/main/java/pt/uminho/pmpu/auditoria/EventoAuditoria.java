package pt.uminho.pmpu.auditoria;

/**
 * Mensagem do tópico pmpu.auditoria (ver docs/contratos.md).
 *
 * @param esquema nome do esquema da mensagem ("EventoAuditoria")
 * @param versao  versão do esquema (1)
 */
public record EventoAuditoria(String esquema, int versao,
                              String acao, String autor, String municipio, String alvo,
                              String resultado, String detalhes, long timestamp) {

    public static final String ESQUEMA = "EventoAuditoria";
    public static final int VERSAO = 1;

    /** Construtor usado pelo código: preenche o esquema e a versão atuais. */
    public EventoAuditoria(String acao, String autor, String municipio, String alvo,
                           String resultado, String detalhes, long timestamp) {
        this(ESQUEMA, VERSAO, acao, autor, municipio, alvo, resultado, detalhes, timestamp);
    }
}
