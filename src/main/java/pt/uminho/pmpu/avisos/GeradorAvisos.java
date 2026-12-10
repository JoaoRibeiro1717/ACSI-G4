package pt.uminho.pmpu.avisos;

import org.springframework.stereotype.Component;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.RedeService;

import java.util.List;

/**
 * Filtro Camel (bean) que transforma um evento de imprevisto nos avisos para cada poste afetado:
 * descobre as paragens da linha e escreve a mensagem a mostrar no ecrã.
 */
@Component
public class GeradorAvisos {

    private final RedeService rede;

    public GeradorAvisos(RedeService rede) {
        this.rede = rede;
    }

    /** Valida o evento recebido do Kafka. Se falhar, a mensagem vai para o Dead Letter Channel (pmpu.erros). */
    public EventoIncidente validar(EventoIncidente e) {
        if (e == null || e.eventId() == null || e.incidenteId() == null || e.acao() == null || e.tipo() == null) {
            throw new IllegalArgumentException("Evento de imprevisto incompleto: " + e);
        }
        if (rede.linha(e.linhaId()).isEmpty()) {
            throw new IllegalArgumentException("Linha desconhecida no evento: " + e.linhaId());
        }
        return e;
    }

    /** Um evento → N avisos, um por cada poste por onde a linha passa. */
    public List<AvisoPoste> gerar(EventoIncidente e) {
        long agora = System.currentTimeMillis();
        String mensagem = e.acao() == Acao.ENCERRADO
                ? "Serviço normalizado na linha " + e.linhaId() + "."
                : mensagem(e.tipo(), e.linhaId(), e.atrasoMin(), e.descricao());
        return rede.postesDaLinha(e.linhaId()).stream()
                .map(posteId -> new AvisoPoste(e.eventId() + ":" + posteId, e.eventId(), posteId,
                        e.incidenteId(), e.linhaId(), e.acao().name(), e.tipo().name(), mensagem,
                        e.atrasoMin(), e.criadoEm(), agora))
                .toList();
    }

    /** Aviso de um imprevisto ainda ativo, enviado a um poste que (re)liga – recupera o que perdeu offline. */
    public AvisoPoste avisoAtivo(String posteId, Incidente i) {
        return new AvisoPoste("estado:" + i.getId() + ":" + posteId, "estado:" + i.getId(), posteId,
                i.getId(), i.getLinhaId(), Acao.CRIADO.name(), i.getTipo().name(),
                mensagem(i.getTipo(), i.getLinhaId(), i.getAtrasoMin(), i.getDescricao()),
                i.getAtrasoMin(), i.getCriadoEm(), System.currentTimeMillis());
    }

    static String mensagem(TipoIncidente tipo, String linhaId, int atrasoMin, String descricao) {
        String base = switch (tipo) {
            case ATRASO -> "Linha " + linhaId + ": atraso previsto de " + atrasoMin + " min.";
            case DESVIO -> "Linha " + linhaId + ": percurso desviado.";
            case CORTE_VIA -> "Linha " + linhaId + ": corte de via no percurso"
                    + (atrasoMin > 0 ? " (atraso de " + atrasoMin + " min)." : ".");
            case PARAGEM_SUPRIMIDA -> "Linha " + linhaId + ": paragem suprimida temporariamente.";
        };
        return (descricao == null || descricao.isBlank()) ? base : base + " " + descricao.trim();
    }
}
