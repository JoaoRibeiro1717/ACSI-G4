package pt.uminho.pmpu.rede;

import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Consultas à rede guardada na base de dados (linhas, postes, linha_paragem, partidas, tecnicos, autocarros).
 * Usado pelo RBAC (que concelhos uma linha serve), pelo gerador de avisos (percurso e horas de passagem)
 * e pelos ecrãs dos postes.
 */
@Service
public class RedeService {

    public static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final LinhaRepository linhas;
    private final PosteRepository postes;
    private final LinhaParagemRepository paragens;
    private final PartidaRepository partidas;
    private final TecnicoRepository tecnicos;
    private final AutocarroRepository autocarros;

    /** Recebe o CarregadorRede só para garantir que as tabelas já foram cheias antes de serem consultadas. */
    public RedeService(CarregadorRede carregador, LinhaRepository linhas, PosteRepository postes,
                       LinhaParagemRepository paragens, PartidaRepository partidas,
                       TecnicoRepository tecnicos, AutocarroRepository autocarros) {
        this.linhas = linhas;
        this.postes = postes;
        this.paragens = paragens;
        this.partidas = partidas;
        this.tecnicos = tecnicos;
        this.autocarros = autocarros;
    }

    // ---------- Consultas simples ----------

    public Optional<Linha> linha(String linhaId) {
        return linhaId == null ? Optional.empty() : linhas.findById(linhaId);
    }

    public Optional<Poste> poste(String posteId) {
        return posteId == null ? Optional.empty() : postes.findById(posteId);
    }

    public Optional<Tecnico> tecnico(String username) {
        return username == null ? Optional.empty() : tecnicos.findById(username);
    }

    public String nomePoste(String posteId) {
        return poste(posteId).map(Poste::getNome).orElse(posteId);
    }

    /** Paragens de uma linha num sentido, pela ordem do percurso. */
    public List<LinhaParagem> percurso(String linhaId, Sentido sentido) {
        return paragens.findByLinhaIdAndSentidoOrderByOrdemAsc(linhaId, sentido);
    }

    /** Destino de um sentido = nome da última paragem. */
    public String destino(String linhaId, Sentido sentido) {
        List<LinhaParagem> p = percurso(linhaId, sentido);
        return p.isEmpty() ? "?" : nomePoste(p.get(p.size() - 1).getPosteId());
    }

    /** Concelhos servidos por uma linha (os das suas paragens) – é o que o RBAC usa. */
    public List<String> municipiosDaLinha(String linhaId) {
        return percurso(linhaId, Sentido.IDA).stream()
                .map(p -> poste(p.getPosteId()).map(Poste::getMunicipio).orElse("?"))
                .distinct()
                .toList();
    }

    /** Linhas que param num poste (em qualquer sentido). */
    public List<String> linhasDoPoste(String posteId) {
        return paragens.findByPosteId(posteId).stream().map(LinhaParagem::getLinhaId).distinct().sorted().toList();
    }

    // ---------- Horários ----------

    /** Horas a que os autocarros de uma linha/sentido passam num poste: hora de partida + minutos desde a partida. */
    public List<LocalTime> horasPassagem(String linhaId, Sentido sentido, String posteId) {
        int minutos = percurso(linhaId, sentido).stream()
                .filter(p -> p.getPosteId().equals(posteId))
                .findFirst()
                .map(LinhaParagem::getMinutosDesdePartida)
                .orElseThrow(() -> new IllegalArgumentException(
                        "O poste " + posteId + " não faz parte da linha " + linhaId + " (" + sentido + ")."));
        return partidas.findByLinhaIdAndSentidoOrderByHoraPartidaAsc(linhaId, sentido).stream()
                .map(p -> p.getHoraPartida().plusMinutes(minutos))
                .sorted()
                .toList();
    }

    /** Horas de partida (da 1.ª paragem) de uma linha num sentido. Cada uma é uma viagem. */
    public List<LocalTime> partidas(String linhaId, Sentido sentido) {
        return partidas.findByLinhaIdAndSentidoOrderByHoraPartidaAsc(linhaId, sentido).stream()
                .map(Partida::getHoraPartida).toList();
    }

    public Optional<Autocarro> autocarro(String matricula) {
        return matricula == null ? Optional.empty() : autocarros.findById(matricula);
    }

    public List<Autocarro> autocarros() {
        return autocarros.findAll().stream().sorted(Comparator.comparing(Autocarro::getMatricula)).toList();
    }

    public List<Linha> linhas() {
        return linhas.findAll().stream().sorted(Comparator.comparing(Linha::getId)).toList();
    }

    // ---------- Vistas para a API ----------

    public Rede.Dados dados() {
        List<Rede.LinhaInfo> info = linhas.findAll().stream()
                .sorted(Comparator.comparing(Linha::getId))
                .map(l -> new Rede.LinhaInfo(l.getId(), l.getNome(), municipiosDaLinha(l.getId()),
                        List.of(sentidoInfo(l.getId(), Sentido.IDA), sentidoInfo(l.getId(), Sentido.VOLTA))))
                .toList();
        return new Rede.Dados(info,
                postes.findAll().stream().sorted(Comparator.comparing(Poste::getId)).toList(),
                tecnicos.findAll().stream().sorted(Comparator.comparing(Tecnico::getUsername)).toList(),
                autocarros.findAll().stream().sorted(Comparator.comparing(Autocarro::getMatricula)).toList());
    }

    private Rede.SentidoInfo sentidoInfo(String linhaId, Sentido sentido) {
        List<Rede.ParagemInfo> p = percurso(linhaId, sentido).stream()
                .map(lp -> {
                    Poste poste = poste(lp.getPosteId()).orElse(new Poste(lp.getPosteId(), lp.getPosteId(), "?"));
                    return new Rede.ParagemInfo(lp.getOrdem(), lp.getPosteId(), poste.getNome(), poste.getMunicipio(),
                            lp.getMinutosDesdePartida());
                })
                .toList();
        List<String> horas = partidas.findByLinhaIdAndSentidoOrderByHoraPartidaAsc(linhaId, sentido).stream()
                .map(x -> x.getHoraPartida().format(HH_MM)).toList();
        return new Rede.SentidoInfo(sentido, destino(linhaId, sentido), p, horas);
    }

    /** Serviços que param num poste. Não inclui o sentido em que o poste é a última paragem (aí ninguém embarca). */
    public Optional<Rede.VistaPoste> vistaPoste(String posteId) {
        return poste(posteId).map(poste -> new Rede.VistaPoste(poste, paragens.findByPosteId(posteId).stream()
                .filter(lp -> lp.getOrdem() < percurso(lp.getLinhaId(), lp.getSentido()).size())
                .sorted(Comparator.comparing(LinhaParagem::getLinhaId).thenComparing(LinhaParagem::getSentido))
                .map(lp -> new Rede.Servico(lp.getLinhaId(),
                        linha(lp.getLinhaId()).map(Linha::getNome).orElse(lp.getLinhaId()),
                        lp.getSentido(), destino(lp.getLinhaId(), lp.getSentido()),
                        horasPassagem(lp.getLinhaId(), lp.getSentido(), posteId).stream().map(h -> h.format(HH_MM)).toList()))
                .toList()));
    }
}
