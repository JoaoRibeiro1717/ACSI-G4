package pt.uminho.pmpu;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.uminho.pmpu.avisos.AvisoPoste;
import pt.uminho.pmpu.avisos.Efeito;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.ImpactoPoste;
import pt.uminho.pmpu.avisos.Ocorrencia;
import pt.uminho.pmpu.avisos.Passagem;
import pt.uminho.pmpu.avisos.Previsao;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Testes do filtro que transforma um imprevisto localizado nos avisos de cada paragem.
 * Linha L1, sentido IDA: Braga – Central (0) → Gualtar (10) → Caldas das Taipas (22) → Azurém (34) → Toural (40).
 * Partidas às :00 e :30. Autocarros da L1: AA-11-BG e AA-12-BG. O relógio está parado em 17/12/2026 às 10:02.
 */
@RedeDeTeste
class GeradorAvisosTest {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 17, 10, 2);

    @Autowired RedeService rede;
    private GeradorAvisos gerador;

    @BeforeEach
    void preparar() {
        gerador = new GeradorAvisos(rede, Clock.fixed(AGORA.atZone(LISBOA).toInstant(), LISBOA));
    }

    // ---------- auxiliares ----------

    private static long ms(int dia, int hora, int minuto) {
        return LocalDateTime.of(2026, 12, dia, hora, minuto).atZone(LISBOA).toInstant().toEpochMilli();
    }

    private static PedidoIncidente viagem(TipoIncidente tipo, String poste, int atraso, String partida, String bus) {
        return new PedidoIncidente("tecnico.braga", "L1", Sentido.IDA, poste, null, tipo, atraso, null,
                Ambito.VIAGEM, partida, bus, null, null, null);
    }

    private static PedidoIncidente periodo(TipoIncidente tipo, String poste, String posteFim, int atraso,
                                           Long inicio, Long fim, Integer duracaoMin) {
        return new PedidoIncidente("tecnico.braga", "L1", Sentido.IDA, poste, posteFim, tipo, atraso, null,
                Ambito.PERIODO, null, null, inicio, fim, duracaoMin);
    }

    private static EventoIncidente evento(Acao acao, Ocorrencia o) {
        return new EventoIncidente("ev-1", acao, "INC-1", o.linhaId(), o.sentido(), o.posteId(), o.posteFimId(),
                o.tipo(), o.atrasoMin(), o.descricao(), o.ambito(), o.partida(), o.autocarro(), o.inicio(), o.fim(),
                "tecnico.braga", "Braga", System.currentTimeMillis());
    }

    private List<AvisoPoste> gerar(PedidoIncidente p) {
        return gerador.gerar(evento(Acao.CRIADO, gerador.ocorrencia(p)));
    }

    private static Map<String, List<Passagem>> passagens(List<AvisoPoste> avisos) {
        return avisos.stream().collect(Collectors.toMap(AvisoPoste::posteId, AvisoPoste::passagens));
    }

    // ---------- âmbito por defeito ----------

    @Test
    void atrasoEPorDefeitoUmaViagemEOsOutrosTiposUmPeriodo() {
        PedidoIncidente atraso = new PedidoIncidente("tecnico.braga", "L1", Sentido.IDA, "POSTE-GMR-03", null,
                TipoIncidente.ATRASO, 15, null, null, "10:00", "AA-11-BG", null, null, null);
        PedidoIncidente corte = new PedidoIncidente("tecnico.braga", "L1", Sentido.IDA, "POSTE-GMR-03", null,
                TipoIncidente.CORTE_VIA, 0, null, null, null, null, null, null, 60);

        assertEquals(Ambito.VIAGEM, gerador.ocorrencia(atraso).ambito());
        assertEquals(Ambito.PERIODO, gerador.ocorrencia(corte).ambito());
    }

    // ---------- âmbito: viagem ----------

    @Test
    void atrasoNumaViagemSoAfetaEssaViagemNasParagensDepoisDoLocal() {
        List<AvisoPoste> avisos = gerar(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", "AA-11-BG"));

        // Braga – Central e Gualtar ficam antes do local: não recebem aviso.
        // Em cada paragem só muda a passagem da viagem das 10:00 (a das 10:30 mantém-se).
        assertEquals(Map.of(
                "POSTE-GMR-03", List.of(new Passagem("10:22", "10:37")),
                "POSTE-GMR-02", List.of(new Passagem("10:34", "10:49")),
                "POSTE-GMR-01", List.of(new Passagem("10:40", "10:55"))), passagens(avisos));
        assertTrue(avisos.stream().allMatch(a -> a.efeito() == Efeito.ATRASADO && a.ambito() == Ambito.VIAGEM
                && "AA-11-BG".equals(a.autocarro()) && "10:00".equals(a.partida())));
        assertTrue(avisos.get(0).mensagem().contains("o autocarro das 10:22 tem um atraso de 15 min"));
    }

    @Test
    void viagemQueAindaNaoAcabouEDeHojeAQueJaAcabouEDeAmanha() {
        // 09:30 + 40 min de percurso + 15 de atraso = 10:25 > 10:02 → ainda é a de hoje
        Ocorrencia hoje = gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "09:30", "AA-11-BG"));
        assertEquals(ms(17, 9, 30), hoje.inicio());
        assertEquals(ms(17, 10, 25), hoje.fim());

        // 08:00 + 55 min = 08:55 < 10:02 → já acabou hoje: é a de amanhã
        Ocorrencia amanha = gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "08:00", "AA-11-BG"));
        assertEquals(ms(18, 8, 0), amanha.inicio());
    }

    @Test
    void viagemAtrasadaQueJaDeviaTerPassadoAindaAparece() {
        // viagem das 09:30: prevista em Taipas às 09:52, com +15 passa às 10:07 (ainda não passou às 10:02)
        List<AvisoPoste> avisos = gerar(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "09:30", "AA-11-BG"));

        assertEquals(List.of(new Passagem("09:52", "10:07")), passagens(avisos).get("POSTE-GMR-03"));
    }

    @Test
    void viagemComPartidaInexistenteERejeitada() {
        assertThrows(IllegalArgumentException.class,
                () -> gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:07", "AA-11-BG")));
    }

    @Test
    void viagemComAutocarroDeOutraLinhaERejeitada() {
        assertThrows(IllegalArgumentException.class,
                () -> gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", "AB-21-BG")));
    }

    @Test
    void viagemSemAutocarroERejeitada() {
        assertThrows(IllegalArgumentException.class,
                () -> gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", null)));
    }

    // ---------- âmbito: período ----------

    @Test
    void corteDeViaNumPeriodoSoAfetaAsViagensQuePassamNoLocalNesseIntervalo() {
        // troço Gualtar → Caldas das Taipas, das 10:00 às 11:00, +10 min depois do troço.
        // Passam em Gualtar no período as viagens das 10:00 (10:10) e das 10:30 (10:40); a das 11:00 (11:10) não.
        List<AvisoPoste> avisos = gerar(periodo(TipoIncidente.CORTE_VIA, "POSTE-BRG-02", "POSTE-GMR-03", 10,
                ms(17, 10, 0), ms(17, 11, 0), null));

        assertEquals(Map.of(
                "POSTE-BRG-02", List.of(new Passagem("10:10", null), new Passagem("10:40", null)),
                "POSTE-GMR-03", List.of(new Passagem("10:22", null), new Passagem("10:52", null)),
                "POSTE-GMR-02", List.of(new Passagem("10:34", "10:44"), new Passagem("11:04", "11:14")),
                "POSTE-GMR-01", List.of(new Passagem("10:40", "10:50"), new Passagem("11:10", "11:20"))),
                passagens(avisos));
        AvisoPoste gualtar = avisos.stream().filter(a -> a.posteId().equals("POSTE-BRG-02")).findFirst().orElseThrow();
        assertEquals(Efeito.SEM_SERVICO, gualtar.efeito());
        assertTrue(gualtar.mensagem().contains("sem serviço"));
        assertTrue(gualtar.mensagem().contains("Até às 11:00"));
    }

    @Test
    void paragemSuprimidaNumPeriodoSoAfetaEssaParagemNoIntervalo() {
        // Azurém das 10:30 às 11:30: viagens que lá passam às 10:34 e 11:04 (11:34 fica de fora)
        List<AvisoPoste> avisos = gerar(periodo(TipoIncidente.PARAGEM_SUPRIMIDA, "POSTE-GMR-02", null, 0,
                ms(17, 10, 30), ms(17, 11, 30), null));

        assertEquals(Map.of("POSTE-GMR-02", List.of(new Passagem("10:34", null), new Passagem("11:04", null))),
                passagens(avisos));
        assertTrue(avisos.get(0).mensagem().contains("Utilize a paragem Guimarães – Toural"));
        assertTrue(avisos.get(0).mensagem().contains("Das 10:30 às 11:30"));
    }

    @Test
    void periodoComDuracaoComecaAgora() {
        Ocorrencia o = gerador.ocorrencia(periodo(TipoIncidente.DESVIO, "POSTE-GMR-02", null, 0, null, null, 60));

        assertEquals(ms(17, 10, 2), o.inicio());
        assertEquals(ms(17, 11, 2), o.fim());
    }

    @Test
    void desvioSemAtrasoSoAvisaEMantemAsHoras() {
        List<AvisoPoste> avisos = gerar(periodo(TipoIncidente.DESVIO, "POSTE-GMR-02", null, 0,
                ms(17, 10, 0), ms(17, 11, 0), null));

        assertEquals(Map.of("POSTE-GMR-02", Efeito.AVISO, "POSTE-GMR-01", Efeito.AVISO),
                avisos.stream().collect(Collectors.toMap(AvisoPoste::posteId, AvisoPoste::efeito)));
        Passagem p = avisos.get(0).passagens().get(0);
        assertEquals(p.horaPrevista(), p.novaHora());
    }

    @Test
    void periodoSemFimNemDuracaoERejeitado() {
        assertThrows(IllegalArgumentException.class, () -> gerador.ocorrencia(
                periodo(TipoIncidente.CORTE_VIA, "POSTE-GMR-03", null, 0, null, null, null)));
    }

    @Test
    void periodoComFimAntesDoInicioERejeitado() {
        Ocorrencia o = gerador.ocorrencia(periodo(TipoIncidente.CORTE_VIA, "POSTE-GMR-03", null, 0,
                ms(17, 11, 0), ms(17, 10, 0), null));

        assertThrows(IllegalArgumentException.class, () -> gerador.validar(o));
    }

    @Test
    void periodoDeMaisDe12HorasERejeitado() {
        Ocorrencia o = gerador.ocorrencia(periodo(TipoIncidente.CORTE_VIA, "POSTE-GMR-03", null, 0,
                null, null, 13 * 60));

        assertThrows(IllegalArgumentException.class, () -> gerador.validar(o));
    }

    // ---------- comum ----------

    @Test
    void oSentidoContraNaoEAfetado() {
        List<AvisoPoste> avisos = gerar(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", "AA-11-BG"));

        assertTrue(avisos.stream().allMatch(a -> a.sentido() == Sentido.IDA));
    }

    @Test
    void encerrarNormalizaAsMesmasParagens() {
        Ocorrencia o = gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", "AA-11-BG"));
        List<AvisoPoste> avisos = gerador.gerar(evento(Acao.ENCERRADO, o));

        assertEquals(3, avisos.size());
        assertTrue(avisos.stream().allMatch(a -> a.efeito() == Efeito.NORMALIZADO && a.atrasoMin() == 0
                && a.passagens().isEmpty()));
        assertTrue(avisos.get(0).mensagem().contains("serviço normalizado"));
    }

    @Test
    void previsaoMostraTodasAsParagensPelaOrdem() {
        Previsao p = gerador.prever(gerador.ocorrencia(
                viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 15, "10:00", "AA-11-BG")));

        assertEquals(List.of(1, 2, 3, 4, 5), p.paragens().stream().map(ImpactoPoste::ordem).toList());
        assertEquals(Efeito.SEM_ALTERACAO, p.paragens().get(0).efeito());
        assertNull(p.paragens().get(0).mensagem());
        assertTrue(p.paragens().get(0).passagens().isEmpty());
        assertEquals("Guimarães – Toural", p.destino());
        assertEquals(Ambito.VIAGEM, p.ambito());
    }

    @Test
    void eventoComLinhaDesconhecidaERejeitado() {
        EventoIncidente e = new EventoIncidente("ev-1", Acao.CRIADO, "INC-1", "L99", Sentido.IDA, "POSTE-BRG-01",
                null, TipoIncidente.ATRASO, 10, null, Ambito.VIAGEM, "10:00", "AA-11-BG",
                ms(17, 10, 0), ms(17, 10, 50), "tecnico.braga", "Braga", 0);

        assertThrows(IllegalArgumentException.class, () -> gerador.validarEvento(e));
    }

    @Test
    void paragemForaDoPercursoERejeitada() {
        Ocorrencia o = gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-VCT-01", 10, "10:00", "AA-11-BG"));

        assertThrows(IllegalArgumentException.class, () -> gerador.validar(o));
    }

    @Test
    void trocoAoContrarioERejeitado() {
        Ocorrencia o = gerador.ocorrencia(periodo(TipoIncidente.CORTE_VIA, "POSTE-GMR-02", "POSTE-BRG-02", 0,
                null, null, 60));

        assertThrows(IllegalArgumentException.class, () -> gerador.validar(o));
    }

    @Test
    void atrasoSemMinutosERejeitado() {
        Ocorrencia o = gerador.ocorrencia(viagem(TipoIncidente.ATRASO, "POSTE-GMR-03", 0, "10:00", "AA-11-BG"));

        assertThrows(IllegalArgumentException.class, () -> gerador.validar(o));
    }
}
