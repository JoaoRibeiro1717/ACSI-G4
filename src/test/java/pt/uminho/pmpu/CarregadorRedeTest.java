package pt.uminho.pmpu;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.uminho.pmpu.rede.AutocarroRepository;
import pt.uminho.pmpu.rede.CarregadorRede;
import pt.uminho.pmpu.rede.LinhaParagem;
import pt.uminho.pmpu.rede.LinhaParagemRepository;
import pt.uminho.pmpu.rede.LinhaRepository;
import pt.uminho.pmpu.rede.PartidaRepository;
import pt.uminho.pmpu.rede.PosteRepository;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;
import pt.uminho.pmpu.rede.TecnicoRepository;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Testes do carregamento da rede (rede.json → tabelas) e das consultas de percurso e horário. */
@RedeDeTeste
class CarregadorRedeTest {

    @Autowired CarregadorRede carregador;
    @Autowired RedeService rede;
    @Autowired LinhaRepository linhas;
    @Autowired PosteRepository postes;
    @Autowired LinhaParagemRepository paragens;
    @Autowired PartidaRepository partidas;
    @Autowired TecnicoRepository tecnicos;
    @Autowired AutocarroRepository autocarros;

    @Test
    void encheAsTabelasNoPrimeiroArranque() {
        assertEquals(6, linhas.count());
        assertEquals(13, postes.count());
        assertEquals(5, tecnicos.count());           // um por concelho
        assertEquals(12, autocarros.count());
        assertEquals(2 * (5 + 3 + 4 + 3 + 3 + 3), paragens.count()); // dois sentidos
        assertEquals(6 * 2 * 48, partidas.count());  // de 30 em 30 min, todo o dia
    }

    @Test
    void naoDuplicaQuandoAsTabelasJaTemDados() throws Exception {
        long antes = paragens.count() + partidas.count() + linhas.count();

        carregador.carregarSeVazio();

        assertEquals(antes, paragens.count() + partidas.count() + linhas.count());
    }

    @Test
    void sentidoVoltaEOPercursoAoContrario() {
        List<String> ida = rede.percurso("L1", Sentido.IDA).stream().map(LinhaParagem::getPosteId).toList();
        List<String> volta = rede.percurso("L1", Sentido.VOLTA).stream().map(LinhaParagem::getPosteId).toList();

        assertEquals(List.of("POSTE-BRG-01", "POSTE-BRG-02", "POSTE-GMR-03", "POSTE-GMR-02", "POSTE-GMR-01"), ida);
        assertEquals(ida.reversed(), volta);
        assertEquals(6, rede.percurso("L1", Sentido.VOLTA).get(1).getMinutosDesdePartida()); // Toural→Azurém: 40-34
        assertEquals("Guimarães – Toural", rede.destino("L1", Sentido.IDA));
    }

    @Test
    void municipiosDaLinhaSaoOsDasSuasParagens() {
        assertEquals(List.of("Viana do Castelo", "Barcelos"), rede.municipiosDaLinha("L3"));
    }

    @Test
    void horaDePassagemEPartidaMaisMinutosDesdeAPartida() {
        // L1 IDA parte às :00 e :30; Caldas das Taipas fica a 22 min
        List<LocalTime> horas = rede.horasPassagem("L1", Sentido.IDA, "POSTE-GMR-03");

        assertEquals(48, horas.size());
        assertEquals(List.of(LocalTime.of(0, 22), LocalTime.of(0, 52)), horas.subList(0, 2));
    }

    @Test
    void partidasDeTrintaEmTrintaMinutos() {
        List<LocalTime> partidas = rede.partidas("L1", Sentido.VOLTA);

        assertEquals(LocalTime.of(0, 15), partidas.get(0));
        assertEquals(LocalTime.of(0, 45), partidas.get(1));
        assertEquals(LocalTime.of(23, 45), partidas.get(partidas.size() - 1));
    }

    @Test
    void autocarroSabeASuaLinha() {
        assertEquals("L1", rede.autocarro("AA-11-BG").orElseThrow().getLinhaId());
    }

    @Test
    void todosOsPostesTemCoordenadasReaisDoMinho() {
        var todos = postes.findAll();
        assertEquals(13, todos.size());
        for (var p : todos) {
            org.junit.jupiter.api.Assertions.assertNotNull(p.getLatitude(), "latitude em falta em " + p.getId());
            org.junit.jupiter.api.Assertions.assertNotNull(p.getLongitude(), "longitude em falta em " + p.getId());
            org.junit.jupiter.api.Assertions.assertTrue(p.getLatitude() >= 41.3 && p.getLatitude() <= 41.8,
                    "latitude fora do Minho em " + p.getId());
            org.junit.jupiter.api.Assertions.assertTrue(p.getLongitude() >= -9.0 && p.getLongitude() <= -8.1,
                    "longitude fora do Minho em " + p.getId());
        }
    }
}
