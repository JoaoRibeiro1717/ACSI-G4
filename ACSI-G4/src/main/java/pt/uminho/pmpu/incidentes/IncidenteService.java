package pt.uminho.pmpu.incidentes;

import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;

/**
 * Serviço de imprevistos (Subject do Protection Proxy).
 * Implementações: {@link IncidenteServiceImpl} (real) e {@link RbacProtectionProxy} (proxy de segurança).
 */
public interface IncidenteService {

    Incidente registar(PedidoIncidente pedido);

    Incidente encerrar(String incidenteId, String tecnico);
}
