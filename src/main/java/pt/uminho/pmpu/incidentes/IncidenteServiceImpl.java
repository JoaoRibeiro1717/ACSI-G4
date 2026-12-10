package pt.uminho.pmpu.incidentes;

import org.apache.camel.ProducerTemplate;
import org.springframework.stereotype.Service;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.Ocorrencia;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Tecnico;

import java.util.UUID;

/**
 * Controlador de Imprevistos ({O3.2.1.c}) – "RealSubject" do Protection Proxy.
 * Valida o local do imprevisto, grava-o em {O3.2.1.d} e publica o evento no tópico pmpu.incidentes (via Camel),
 * respondendo logo ao técnico: a difusão para os postes é assíncrona.
 * Não faz verificações de permissões: isso é responsabilidade do {@link RbacProtectionProxy}.
 */
@Service
public class IncidenteServiceImpl implements IncidenteService {

    /** Autor das ações feitas pelo próprio sistema (ex.: encerramento automático no fim do período). */
    public static final String SISTEMA = "sistema";

    private final IncidenteRepository repositorio;
    private final RedeService rede;
    private final GeradorAvisos gerador;
    private final ProducerTemplate producer;
    private final AuditoriaService auditoria;

    public IncidenteServiceImpl(IncidenteRepository repositorio, RedeService rede, GeradorAvisos gerador,
                                ProducerTemplate producer, AuditoriaService auditoria) {
        this.repositorio = repositorio;
        this.rede = rede;
        this.gerador = gerador;
        this.producer = producer;
        this.auditoria = auditoria;
    }

    @Override
    public Incidente registar(PedidoIncidente pedido) {
        Ocorrencia o = gerador.ocorrencia(pedido); // resolve o âmbito: que viagem / que período
        gerador.validar(o); // linha, sentido, paragem/troço, atraso e âmbito (400 se falhar)
        if (o.fim() <= System.currentTimeMillis()) {
            throw new IllegalArgumentException("O período escolhido já terminou.");
        }
        String municipio = rede.tecnico(pedido.tecnico()).map(Tecnico::getMunicipio).orElse("?");

        Incidente incidente = new Incidente(
                "INC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                o.linhaId(), o.sentido(), o.posteId(), o.posteFimId(), o.tipo(), o.atrasoMin(), o.descricao(),
                o.ambito(), o.partida(), o.autocarro(), o.inicio(), o.fim(),
                pedido.tecnico(), municipio, System.currentTimeMillis());
        repositorio.save(incidente);

        publicar(incidente, Acao.CRIADO);
        auditoria.registar("INCIDENTE_REGISTADO", incidente.getTecnico(), municipio, o.linhaId(),
                "SUCESSO", incidente.getId() + " " + incidente.getTipo() + " " + o.sentido() + " " + o.ambito()
                        + (o.partida() == null ? "" : " " + o.partida() + " " + o.autocarro()) + " em " + o.posteId()
                        + (o.posteFimId() == null ? "" : "→" + o.posteFimId()));
        return incidente;
    }

    @Override
    public Incidente encerrar(String incidenteId, String tecnico) {
        Incidente incidente = repositorio.findById(incidenteId)
                .orElseThrow(() -> new IllegalArgumentException("Imprevisto desconhecido: " + incidenteId));
        if (!incidente.isAtivo()) {
            return incidente; // já estava encerrado: operação idempotente
        }
        incidente.encerrar(System.currentTimeMillis());
        repositorio.save(incidente);

        publicar(incidente, Acao.ENCERRADO);
        auditoria.registar("INCIDENTE_ENCERRADO", tecnico, incidente.getMunicipio(), incidente.getLinhaId(),
                "SUCESSO", incidente.getId() + (SISTEMA.equals(tecnico) ? " automático (fim "
                        + (incidente.getAmbito() == Ambito.VIAGEM ? "da viagem" : "do período") + ")" : ""));
        return incidente;
    }

    private void publicar(Incidente i, Acao acao) {
        EventoIncidente evento = new EventoIncidente(
                UUID.randomUUID().toString(), acao, i.getId(), i.getLinhaId(), i.getSentido(),
                i.getPosteId(), i.getPosteFimId(), i.getTipo(), i.getAtrasoMin(), i.getDescricao(),
                i.getAmbito(), i.getPartida(), i.getAutocarro(),
                i.getInicio() == null ? 0 : i.getInicio(), i.getFim() == null ? 0 : i.getFim(),
                i.getTecnico(), i.getMunicipio(), System.currentTimeMillis());
        producer.sendBody("direct:publicar-incidente", evento);
    }
}
