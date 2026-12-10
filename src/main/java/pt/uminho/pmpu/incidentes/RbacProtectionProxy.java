package pt.uminho.pmpu.incidentes;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Tecnico;

import java.util.List;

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

    /** Um técnico só pode alterar linhas que tenham pelo menos uma paragem no seu concelho. */
    private void verificarJurisdicao(String username, String linhaId) {
        if (rede.linha(linhaId).isEmpty()) {
            return; // linha inválida: o serviço real rejeita com 400
        }
        Tecnico tecnico = rede.tecnico(username).orElse(null);
        List<String> municipios = rede.municipiosDaLinha(linhaId);
        boolean autorizado = tecnico != null && municipios.contains(tecnico.getMunicipio());
        if (!autorizado) {
            String municipio = tecnico == null ? "desconhecido" : tecnico.getMunicipio();
            auditoria.registar("ACESSO_NEGADO", username, municipio, linhaId, "NEGADO",
                    "A linha " + linhaId + " serve " + municipios + ", não " + municipio);
            throw new AcessoNegadoException("O técnico " + username + " (" + municipio
                    + ") não tem permissão para alterar a linha " + linhaId + ".");
        }
    }
}
