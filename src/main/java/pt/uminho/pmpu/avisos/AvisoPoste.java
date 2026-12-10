package pt.uminho.pmpu.avisos;

/**
 * Saída: aviso para o ecrã de um poste. Publicado no tópico pmpu.postes.avisos (chave = posteId)
 * e entregue ao browser do poste por SSE. Ver docs/contratos.md.
 *
 * @param avisoId     identificador único do aviso (eventId + posteId) – usado para ignorar repetidos
 * @param acao        CRIADO (mostrar) ou ENCERRADO (retirar do ecrã)
 * @param criadoEm    instante em que o técnico registou/encerrou (para medir o RNF02, &lt; 10 s)
 * @param geradoEm    instante em que o aviso foi gerado pelo filtro Camel
 */
public record AvisoPoste(String avisoId, String eventId, String posteId, String incidenteId, String linhaId,
                         String acao, String tipo, String mensagem, int atrasoMin,
                         long criadoEm, long geradoEm) {}
