package pt.uminho.pmpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.RedeService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Testes do filtro que transforma um imprevisto em avisos para os postes afetados. */
class GeradorAvisosTest {

    private GeradorAvisos gerador;

    @BeforeEach
    void preparar() throws Exception {
        gerador = new GeradorAvisos(new RedeService(new ObjectMapper()));
    }

    private static EventoIncidente evento(String linha, Acao acao) {
        return new EventoIncidente("ev-1", acao, "INC-1", linha, TipoIncidente.ATRASO, 15,
                "obras", "tecnico.braga", "Braga", System.currentTimeMillis());
    }

    @Test
    void imprevistoNaL1GeraAvisosSoParaBragaEGuimaraes() {
        List<AvisoPoste> avisos = gerador.gerar(evento("L1", Acao.CRIADO));

        assertEquals(List.of("POSTE-BRG-01", "POSTE-GMR-01"), avisos.stream().map(AvisoPoste::posteId).toList());
        assertTrue(avisos.get(0).mensagem().contains("atraso previsto de 15 min"));
    }

    @Test
    void encerrarGeraAvisoDeServicoNormalizado() {
        List<AvisoPoste> avisos = gerador.gerar(evento("L3", Acao.ENCERRADO));

        assertEquals(2, avisos.size());
        assertEquals("ENCERRADO", avisos.get(0).acao());
        assertTrue(avisos.get(0).mensagem().contains("normalizado"));
    }

    @Test
    void eventoComLinhaDesconhecidaERejeitado() {
        assertThrows(IllegalArgumentException.class, () -> gerador.validar(evento("L99", Acao.CRIADO)));
    }
}
