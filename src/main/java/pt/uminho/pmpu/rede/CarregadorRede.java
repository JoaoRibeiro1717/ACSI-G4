package pt.uminho.pmpu.rede;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Enche as tabelas da rede a partir de src/main/resources/rede.json, mas só as que estiverem vazias
 * (normalmente no primeiro arranque). Depois disso a fonte de verdade é a base de dados.
 * No sistema real estes dados viriam do catálogo GTFS validado no MAP ({O2.1.1.d}).
 *
 * O rede.json descreve só o sentido IDA; o sentido VOLTA é o mesmo percurso ao contrário.
 * As partidas são geradas de "intervaloMin" em "intervaloMin" minutos ao longo de todo o dia.
 */
@Component
public class CarregadorRede {

    private static final Logger log = LoggerFactory.getLogger(CarregadorRede.class);

    private final ObjectMapper mapper;
    private final LinhaRepository linhas;
    private final PosteRepository postes;
    private final LinhaParagemRepository paragens;
    private final PartidaRepository partidas;
    private final TecnicoRepository tecnicos;
    private final AutocarroRepository autocarros;

    public CarregadorRede(ObjectMapper mapper, LinhaRepository linhas, PosteRepository postes,
                          LinhaParagemRepository paragens, PartidaRepository partidas,
                          TecnicoRepository tecnicos, AutocarroRepository autocarros) {
        this.mapper = mapper;
        this.linhas = linhas;
        this.postes = postes;
        this.paragens = paragens;
        this.partidas = partidas;
        this.tecnicos = tecnicos;
        this.autocarros = autocarros;
    }

    // ---- Formato do rede.json ----
    @JsonIgnoreProperties(ignoreUnknown = true)
    record FicheiroRede(List<PosteJson> postes, List<TecnicoJson> tecnicos, List<LinhaJson> linhas,
                        List<AutocarroJson> autocarros) {}
    record PosteJson(String id, String nome, String municipio, Double latitude, Double longitude) {}
    record TecnicoJson(String username, String municipio) {}
    record LinhaJson(String id, String nome, List<ParagemJson> percurso, PartidasJson partidas) {}
    record ParagemJson(String posteId, int min) {}
    record PartidasJson(String ida, String volta, int intervaloMin) {}
    record AutocarroJson(String matricula, String linhaId, String operador) {}

    /** Corre ao arrancar, antes de qualquer outro componente usar a rede (o RedeService depende deste bean). */
    @PostConstruct
    public void carregarSeVazio() throws IOException {
        FicheiroRede f;
        try (InputStream in = new ClassPathResource("rede.json").getInputStream()) {
            f = mapper.readValue(in, FicheiroRede.class);
        }

        if (postes.count() == 0) {
            postes.saveAll(f.postes().stream()
                    .map(p -> new Poste(p.id(), p.nome(), p.municipio(), p.latitude(), p.longitude())).toList());
            log.info("Tabela postes carregada do rede.json ({} postes)", f.postes().size());
        } else {
            // Compatibilidade com bases de dados já existentes antes da introdução das coordenadas
            List<Poste> atualizados = new ArrayList<>();
            for (PosteJson pj : f.postes()) {
                if (pj.latitude() == null || pj.longitude() == null) {
                    continue;
                }
                postes.findById(pj.id()).ifPresent(existente -> {
                    if (existente.getLatitude() == null || existente.getLongitude() == null) {
                        existente.definirCoordenadas(pj.latitude(), pj.longitude());
                        atualizados.add(existente);
                    }
                });
            }
            if (!atualizados.isEmpty()) {
                postes.saveAll(atualizados);
                log.info("Coordenadas preenchidas em {} postes existentes a partir do rede.json", atualizados.size());
            }
        }
        if (tecnicos.count() == 0) {
            tecnicos.saveAll(f.tecnicos().stream().map(t -> new Tecnico(t.username(), t.municipio())).toList());
            log.info("Tabela tecnicos carregada do rede.json ({} técnicos)", f.tecnicos().size());
        }
        if (linhas.count() == 0) {
            linhas.saveAll(f.linhas().stream().map(l -> new Linha(l.id(), l.nome())).toList());
            log.info("Tabela linhas carregada do rede.json ({} linhas)", f.linhas().size());
        }
        if (paragens.count() == 0) {
            List<LinhaParagem> todas = new ArrayList<>();
            for (LinhaJson l : f.linhas()) {
                List<ParagemJson> p = l.percurso();
                int total = p.get(p.size() - 1).min();
                for (int i = 0; i < p.size(); i++) {
                    todas.add(new LinhaParagem(l.id(), Sentido.IDA, i + 1, p.get(i).posteId(), p.get(i).min()));
                    ParagemJson inversa = p.get(p.size() - 1 - i);
                    todas.add(new LinhaParagem(l.id(), Sentido.VOLTA, i + 1, inversa.posteId(), total - inversa.min()));
                }
            }
            paragens.saveAll(todas);
            log.info("Tabela linha_paragem carregada do rede.json ({} registos)", todas.size());
        }
        if (partidas.count() == 0) {
            List<Partida> todas = new ArrayList<>();
            for (LinhaJson l : f.linhas()) {
                todas.addAll(gerarPartidas(l.id(), Sentido.IDA, l.partidas().ida(), l.partidas().intervaloMin()));
                todas.addAll(gerarPartidas(l.id(), Sentido.VOLTA, l.partidas().volta(), l.partidas().intervaloMin()));
            }
            partidas.saveAll(todas);
            log.info("Tabela partidas carregada do rede.json ({} partidas)", todas.size());
        }
        if (autocarros.count() == 0 && f.autocarros() != null) {
            autocarros.saveAll(f.autocarros().stream()
                    .map(a -> new Autocarro(a.matricula(), a.linhaId(), a.operador())).toList());
            log.info("Tabela autocarros carregada do rede.json ({} autocarros)", f.autocarros().size());
        }
    }

    /** Uma partida a cada intervaloMin minutos, desde a primeira até ao fim do dia. */
    private static List<Partida> gerarPartidas(String linhaId, Sentido sentido, String primeira, int intervaloMin) {
        List<Partida> r = new ArrayList<>();
        int inicio = LocalTime.parse(primeira).toSecondOfDay() / 60;
        for (int m = inicio; m < 24 * 60; m += intervaloMin) {
            r.add(new Partida(linhaId, sentido, LocalTime.of(m / 60, m % 60)));
        }
        return r;
    }
}
