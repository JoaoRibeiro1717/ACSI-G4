package pt.uminho.pmpu.avisos;

import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Sentido;

/**
 * Onde, o quê e quando de um imprevisto: linha, sentido, paragem (ou troço posteId → posteFimId), tipo, atraso
 * e âmbito (uma viagem ou um período, já resolvidos em inicio/fim, em ms).
 * É a entrada do cálculo do {@link GeradorAvisos}, venha do pedido do técnico ({@link GeradorAvisos#ocorrencia}),
 * do evento Kafka ou da base de dados.
 */
public record Ocorrencia(String linhaId, Sentido sentido, String posteId, String posteFimId,
                         TipoIncidente tipo, int atrasoMin, String descricao,
                         Ambito ambito, String partida, String autocarro, long inicio, long fim) {

    public static Ocorrencia de(EventoIncidente e) {
        return new Ocorrencia(e.linhaId(), e.sentido(), e.posteId(), e.posteFimId(), e.tipo(), e.atrasoMin(),
                e.descricao(), e.ambito(), e.partida(), e.autocarro(), e.inicio(), e.fim());
    }

    public static Ocorrencia de(Incidente i) {
        return new Ocorrencia(i.getLinhaId(), i.getSentido(), i.getPosteId(), i.getPosteFimId(), i.getTipo(),
                i.getAtrasoMin(), i.getDescricao(), i.getAmbito(), i.getPartida(), i.getAutocarro(),
                i.getInicio() == null ? 0 : i.getInicio(), i.getFim() == null ? 0 : i.getFim());
    }
}
