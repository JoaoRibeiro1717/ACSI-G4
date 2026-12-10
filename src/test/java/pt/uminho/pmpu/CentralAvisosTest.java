package pt.uminho.pmpu;

import org.junit.jupiter.api.Test;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.CentralAvisos;
import pt.uminho.pmpu.avisos.Efeito;
import pt.uminho.pmpu.avisos.ObservadorAvisos;
import pt.uminho.pmpu.avisos.Passagem;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.rede.Sentido;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Testes do padrão Observer (CentralAvisos = Subject). */
class CentralAvisosTest {

    /** Observador de teste que guarda o que recebeu. */
    static class Recetor implements ObservadorAvisos {
        final String poste;
        final List<AvisoPoste> recebidos = new ArrayList<>();
        Recetor(String poste) { this.poste = poste; }
        public String posteObservado() { return poste; }
        public void atualizar(AvisoPoste a) { recebidos.add(a); }
    }

    static AvisoPoste aviso(String posteId) {
        return new AvisoPoste("ev1:" + posteId, "ev1", posteId, "INC-1", "L1", Sentido.IDA, "Guimarães – Toural",
                "CRIADO", "ATRASO", Efeito.ATRASADO, "Linha L1 → Guimarães – Toural: atraso de 15 min.", 15,
                Ambito.VIAGEM, "10:00", "AA-11-BG", 0, 0,
                List.of(new Passagem("10:22", "10:37")), System.currentTimeMillis(), System.currentTimeMillis());
    }

    @Test
    void soONotificaOsObservadoresDoPosteDoAviso() {
        CentralAvisos central = new CentralAvisos();
        Recetor braga = new Recetor("POSTE-BRG-01");
        Recetor barcelos = new Recetor("POSTE-BCL-01");
        central.registar(braga);
        central.registar(barcelos);

        central.notificar(aviso("POSTE-BRG-01"));

        assertEquals(1, braga.recebidos.size());
        assertTrue(barcelos.recebidos.isEmpty());
    }

    @Test
    void observadorDeTodosOsPostesRecebeTudo() {
        CentralAvisos central = new CentralAvisos();
        Recetor todos = new Recetor(ObservadorAvisos.TODOS);
        central.registar(todos);

        central.notificar(aviso("POSTE-BRG-01"));
        central.notificar(aviso("POSTE-GMR-01"));

        assertEquals(2, todos.recebidos.size());
    }

    @Test
    void falhaDeUmObservadorNaoAfetaOsOutros() {
        CentralAvisos central = new CentralAvisos();
        central.registar(new ObservadorAvisos() { // simula um poste offline
            public String posteObservado() { return "POSTE-BRG-01"; }
            public void atualizar(AvisoPoste a) { throw new IllegalStateException("poste offline"); }
        });
        Recetor outro = new Recetor("POSTE-BRG-01");
        central.registar(outro);

        central.notificar(aviso("POSTE-BRG-01"));

        assertEquals(1, outro.recebidos.size());
    }

    @Test
    void observadorRemovidoDeixaDeReceber() {
        CentralAvisos central = new CentralAvisos();
        Recetor braga = new Recetor("POSTE-BRG-01");
        central.registar(braga);
        central.remover(braga);

        central.notificar(aviso("POSTE-BRG-01"));

        assertTrue(braga.recebidos.isEmpty());
    }
}
