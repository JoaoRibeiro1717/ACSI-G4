package pt.uminho.pmpu;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.uminho.pmpu.auditoria.AuditoriaService;
import pt.uminho.pmpu.incidentes.AcessoNegadoException;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.incidentes.IncidenteServiceImpl;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.RbacProtectionProxy;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Testes do Protection Proxy (RBAC por concelho): a rede vem da base de dados (H2 com o rede.json). */
@RedeDeTeste
class RbacProtectionProxyTest {

    @Autowired RedeService rede;
    private IncidenteServiceImpl servicoReal;
    private AuditoriaService auditoria;
    private RbacProtectionProxy proxy;

    @BeforeEach
    void preparar() {
        servicoReal = mock(IncidenteServiceImpl.class);
        auditoria = mock(AuditoriaService.class);
        proxy = new RbacProtectionProxy(servicoReal, mock(IncidenteRepository.class), rede, auditoria);
    }

    private static PedidoIncidente pedido(String tecnico, String linha, String poste) {
        return new PedidoIncidente(tecnico, linha, Sentido.IDA, poste, null, TipoIncidente.ATRASO, 10, null,
                Ambito.VIAGEM, "10:00", null, null, null, null);
    }

    @Test
    void tecnicoDeBragaPodeAlterarALinhaL1() {
        PedidoIncidente p = pedido("tecnico.braga", "L1", "POSTE-GMR-03");

        proxy.registar(p);

        verify(servicoReal).registar(p);
    }

    @Test
    void tecnicoDeVianaPodeAlterarALinhaL3() {
        PedidoIncidente p = pedido("tecnico.viana", "L3", "POSTE-VCT-02");

        proxy.registar(p);

        verify(servicoReal).registar(p);
    }

    @Test
    void tecnicoDeBarcelosNaoPodeAlterarALinhaL1() {
        PedidoIncidente p = pedido("tecnico.barcelos", "L1", "POSTE-GMR-03");

        assertThrows(AcessoNegadoException.class, () -> proxy.registar(p));

        verify(servicoReal, never()).registar(any());
        verify(auditoria).registar(eq("ACESSO_NEGADO"), eq("tecnico.barcelos"), eq("Barcelos"), eq("L1"),
                eq("NEGADO"), any());
    }

    @Test
    void tecnicoDesconhecidoENegado() {
        assertThrows(AcessoNegadoException.class,
                () -> proxy.registar(pedido("intruso", "L1", "POSTE-BRG-01")));
    }
}
