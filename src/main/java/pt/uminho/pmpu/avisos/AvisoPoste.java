package pt.uminho.pmpu.avisos;

import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.rede.Sentido;

import java.util.List;

/**
 * Saída: aviso para o ecrã de um poste. Publicado no tópico pmpu.postes.avisos (chave = posteId)
 * e entregue ao browser do poste por SSE. Ver docs/contratos.md.
 *
 * @param esquema    nome do esquema da mensagem ("AvisoPoste")
 * @param versao     versão do esquema (1)
 * @param avisoId    identificador único do aviso (eventId + posteId) – usado para ignorar repetidos
 * @param acao       CRIADO (mostrar) ou ENCERRADO (retirar do ecrã)
 * @param efeito     o que acontece nesta paragem (ATRASADO, SEM_SERVICO, AVISO ou NORMALIZADO)
 * @param atrasoMin  minutos de atraso das passagens afetadas (0 se não houver atraso)
 * @param ambito     VIAGEM ou PERIODO; partida/autocarro só na viagem; inicio/fim em ms
 * @param passagens  só as passagens afetadas nesta paragem (que ainda não passaram): hora prevista → nova hora.
 *                   O ecrã risca estas e mais nenhuma.
 * @param criadoEm   instante em que o técnico registou/encerrou (para medir o RNF02, &lt; 10 s)
 * @param geradoEm   instante em que o aviso foi gerado pelo filtro Camel
 */
public record AvisoPoste(String esquema, int versao,
                         String avisoId, String eventId, String posteId, String incidenteId,
                         String linhaId, Sentido sentido, String destino,
                         String acao, String tipo, Efeito efeito, String mensagem, int atrasoMin,
                         Ambito ambito, String partida, String autocarro, long inicio, long fim,
                         List<Passagem> passagens, long criadoEm, long geradoEm) {

    public static final String ESQUEMA = "AvisoPoste";
    public static final int VERSAO = 1;

    /** Construtor usado pelo código: preenche o esquema e a versão atuais. */
    public AvisoPoste(String avisoId, String eventId, String posteId, String incidenteId,
                      String linhaId, Sentido sentido, String destino,
                      String acao, String tipo, Efeito efeito, String mensagem, int atrasoMin,
                      Ambito ambito, String partida, String autocarro, long inicio, long fim,
                      List<Passagem> passagens, long criadoEm, long geradoEm) {
        this(ESQUEMA, VERSAO, avisoId, eventId, posteId, incidenteId, linhaId, sentido, destino, acao, tipo, efeito,
                mensagem, atrasoMin, ambito, partida, autocarro, inicio, fim, passagens, criadoEm, geradoEm);
    }
}
