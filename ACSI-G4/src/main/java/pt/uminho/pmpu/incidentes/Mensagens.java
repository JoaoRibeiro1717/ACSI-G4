package pt.uminho.pmpu.incidentes;

/**
 * Mensagens que entram e circulam no cenário (o "fora da caixa").
 * Ver docs/contratos.md para os exemplos JSON.
 */
public final class Mensagens {

    private Mensagens() {}

    /** Entrada: o que o painel do técnico envia em POST /api/incidentes. */
    public record PedidoIncidente(String tecnico, String linhaId, TipoIncidente tipo,
                                  Integer atrasoMin, String descricao) {}

    /** Entrada: o que o painel envia em POST /api/incidentes/{id}/encerrar. */
    public record PedidoEncerrar(String tecnico) {}

    /** Ação do evento publicado no tópico pmpu.incidentes. */
    public enum Acao { CRIADO, ENCERRADO }

    /** Evento publicado no tópico pmpu.incidentes (chave = linhaId). */
    public record EventoIncidente(String eventId, Acao acao, String incidenteId, String linhaId,
                                  TipoIncidente tipo, int atrasoMin, String descricao,
                                  String tecnico, String municipio, long criadoEm) {}
}
