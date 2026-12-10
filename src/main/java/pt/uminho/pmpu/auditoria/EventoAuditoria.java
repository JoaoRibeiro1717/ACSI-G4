package pt.uminho.pmpu.auditoria;

/** Mensagem do tópico pmpu.auditoria (ver docs/contratos.md). */
public record EventoAuditoria(String acao, String autor, String municipio, String alvo,
                              String resultado, String detalhes, long timestamp) {}
