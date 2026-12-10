package pt.uminho.pmpu.incidentes;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.rede.Rede;
import pt.uminho.pmpu.rede.RedeService;

/**
 * Padrão GoF Protection Proxy (structural) – complementar ao Observer.
 * Fica à frente do serviço real ({@link IncidenteServiceImpl}) e verifica, de forma síncrona,
 * se o técnico pertence a um município servido pela linha ({O6.1.1.c}, RNF09).
 * Como é @Primary, quem pede um IncidenteService recebe sempre o proxy.
 */
@Service
@Primary
public class RbacProtectionProxy implements IncidenteService {

    private final IncidenteServiceImpl servicoReal;
    private final IncidenteRepository repositorio;
    private final RedeService rede;
    private final AuditoriaService auditoria;

    public RbacProtectionProxy(IncidenteServiceImpl servicoReal, IncidenteRepository repositorio,
                               RedeService rede, AuditoriaService auditoria) {
        this.servicoReal = servicoReal;
        this.repositorio = repositorio;
        this.rede = rede;
        this.auditoria = auditoria;
    }

    @Override
    public Incidente registar(PedidoIncidente pedido) {
        verificarJurisdicao(pedido.tecnico(), pedido.linhaId());
        return servicoReal.registar(pedido);
    }

    @Override
    public Incidente encerrar(String incidenteId, String tecnico) {
        repositorio.findById(incidenteId).ifPresent(i -> verificarJurisdicao(tecnico, i.getLinhaId()));
        return servicoReal.encerrar(incidenteId, tecnico);
    }

    private void verificarJurisdicao(String username, String linhaId) {
        Rede.Tecnico tecnico = rede.tecnico(username).orElse(null);
        Rede.Linha linha = rede.linha(linhaId).orElse(null);
        if (linha == null) {
            return; // linha inválida: o serviço real rejeita com 400
        }
        boolean autorizado = tecnico != null && linha.municipios().contains(tecnico.municipio());
        if (!autorizado) {
            String municipio = tecnico == null ? "desconhecido" : tecnico.municipio();
            auditoria.registar("ACESSO_NEGADO", username, municipio, linhaId, "NEGADO",
                    "A linha " + linhaId + " serve " + linha.municipios() + ", não " + municipio);
            throw new AcessoNegadoException("O técnico " + username + " (" + municipio
                    + ") não tem permissão para alterar a linha " + linhaId + ".");
        }
    }
}
