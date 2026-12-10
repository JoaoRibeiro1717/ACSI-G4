package pt.uminho.pmpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.incidentes.AcessoNegadoException;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.incidentes.IncidenteServiceImpl;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.RbacProtectionProxy;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.RedeService;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Testes do Protection Proxy (RBAC por jurisdição municipal). */
class RbacProtectionProxyTest {

    private IncidenteServiceImpl servicoReal;
    private AuditoriaService auditoria;
    private RbacProtectionProxy proxy;

    @BeforeEach
    void preparar() throws Exception {
        servicoReal = mock(IncidenteServiceImpl.class);
        auditoria = mock(AuditoriaService.class);
        proxy = new RbacProtectionProxy(servicoReal, mock(IncidenteRepository.class),
                new RedeService(new ObjectMapper()), auditoria);
    }

    @Test
    void tecnicoDeBragaPodeAlterarALinhaL1() {
        PedidoIncidente pedido = new PedidoIncidente("tecnico.braga", "L1", TipoIncidente.ATRASO, 10, null);

        proxy.registar(pedido);

        verify(servicoReal).registar(pedido);
    }

    @Test
    void tecnicoDeBarcelosNaoPodeAlterarALinhaL3() {
        PedidoIncidente pedido = new PedidoIncidente("tecnico.barcelos", "L3", TipoIncidente.ATRASO, 10, null);

        assertThrows(AcessoNegadoException.class, () -> proxy.registar(pedido));

        verify(servicoReal, never()).registar(any());
        verify(auditoria).registar(eq("ACESSO_NEGADO"), eq("tecnico.barcelos"), eq("Barcelos"), eq("L3"),
                eq("NEGADO"), any());
    }
}
