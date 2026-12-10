package pt.uminho.pmpu.incidentes;

import org.apache.camel.ProducerTemplate;
import org.springframework.stereotype.Service;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.rede.Rede;
import pt.uminho.pmpu.rede.RedeService;

import java.util.UUID;

/**
 * Controlador de Imprevistos ({O3.2.1.c}) – "RealSubject" do Protection Proxy.
 * Grava o imprevisto em {O3.2.1.d} e publica o evento no tópico pmpu.incidentes (via Camel),
 * respondendo logo ao técnico: a difusão para os postes é assíncrona.
 * Não faz verificações de permissões: isso é responsabilidade do {@link RbacProtectionProxy}.
 */
@Service
public class IncidenteServiceImpl implements IncidenteService {

    private final IncidenteRepository repositorio;
    private final RedeService rede;
    private final ProducerTemplate producer;
    private final AuditoriaService auditoria;

    public IncidenteServiceImpl(IncidenteRepository repositorio, RedeService rede,
                                ProducerTemplate producer, AuditoriaService auditoria) {
        this.repositorio = repositorio;
        this.rede = rede;
        this.producer = producer;
        this.auditoria = auditoria;
    }

    @Override
    public Incidente registar(PedidoIncidente pedido) {
        if (pedido.tipo() == null) {
            throw new IllegalArgumentException("O tipo de imprevisto é obrigatório.");
        }
        Rede.Linha linha = rede.linha(pedido.linhaId())
                .orElseThrow(() -> new IllegalArgumentException("Linha desconhecida: " + pedido.linhaId()));
        String municipio = rede.tecnico(pedido.tecnico()).map(Rede.Tecnico::municipio).orElse("?");
        int atraso = pedido.atrasoMin() == null ? 0 : Math.max(0, pedido.atrasoMin());

        Incidente incidente = new Incidente(
                "INC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                linha.id(), pedido.tipo(), atraso, pedido.descricao(),
                pedido.tecnico(), municipio, System.currentTimeMillis());
        repositorio.save(incidente);

        publicar(incidente, Acao.CRIADO);
        auditoria.registar("INCIDENTE_REGISTADO", incidente.getTecnico(), municipio, linha.id(),
                "SUCESSO", incidente.getId() + " " + incidente.getTipo());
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
                "SUCESSO", incidente.getId());
        return incidente;
    }

    private void publicar(Incidente i, Acao acao) {
        EventoIncidente evento = new EventoIncidente(
                UUID.randomUUID().toString(), acao, i.getId(), i.getLinhaId(), i.getTipo(),
                i.getAtrasoMin(), i.getDescricao(), i.getTecnico(), i.getMunicipio(),
                System.currentTimeMillis());
        producer.sendBody("direct:publicar-incidente", evento);
    }
}
