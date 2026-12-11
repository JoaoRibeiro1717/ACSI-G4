package pt.uminho.pmpu.simulador;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.IncidenteRepository;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Autocarro;
import pt.uminho.pmpu.rede.LinhaParagem;
import pt.uminho.pmpu.rede.Poste;
import pt.uminho.pmpu.rede.RedeService;
import pt.uminho.pmpu.rede.Sentido;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * <b>ConcreteStrategy</b> do padrão Strategy: calcula a posição atual de cada autocarro ativo
 * por interpolação linear entre as paragens da linha, com base na hora atual, nas partidas da BD
 * ({O2.1.1.d}) e nos imprevistos ativos ({O3.2.1.d}).
 */
@Component("simulada")
@Primary
public class PosicaoSimuladaStrategy implements CalculadorPosicaoStrategy {

    public static final String FONTE = "SIMULADA";
    private static final double RAIO_TERRA_KM = 6371.0;

    private final RedeService rede;
    private final IncidenteRepository incidentes;
    private final ZoneId zona;

    public PosicaoSimuladaStrategy(RedeService rede, IncidenteRepository incidentes, Clock relogio) {
        this.rede = rede;
        this.incidentes = incidentes;
        this.zona = relogio.getZone();
    }

    @Override
    public String fonteCalculo() {
        return FONTE;
    }

    @Override
    public List<PosicaoAutocarro> calcularPosicoes(Instant instante) {
        List<Incidente> ativos = incidentes.findByAtivoTrueOrderByCriadoEmAsc();
        return calcularPosicoes(instante, ativos);
    }

    /** Versão com lista explícita de imprevistos ativos (facilita testes determinísticos). */
    public List<PosicaoAutocarro> calcularPosicoes(Instant instante, List<Incidente> incidentesAtivos) {
        List<Incidente> ativos = incidentesAtivos == null ? List.of() : incidentesAtivos.stream()
                .filter(Incidente::isAtivo)
                .toList();

        // Agrupar a frota por linha (cada linha tem 2 autocarros: um em IDA e outro em VOLTA por omissão)
        Map<String, List<Autocarro>> frotaPorLinha = new LinkedHashMap<>();
        for (Autocarro a : rede.autocarros()) {
            frotaPorLinha.computeIfAbsent(a.getLinhaId(), k -> new ArrayList<>()).add(a);
        }

        List<PosicaoAutocarro> resultado = new ArrayList<>();
        for (Map.Entry<String, List<Autocarro>> entrada : frotaPorLinha.entrySet()) {
            List<Autocarro> frota = entrada.getValue();
            for (int idx = 0; idx < frota.size(); idx++) {
                Autocarro autocarro = frota.get(idx);
                Sentido sentidoPorOmissao = (idx % 2 == 0) ? Sentido.IDA : Sentido.VOLTA;
                calcularAutocarro(autocarro, sentidoPorOmissao, instante, ativos).ifPresent(resultado::add);
            }
        }
        return resultado;
    }

    private Optional<PosicaoAutocarro> calcularAutocarro(Autocarro autocarro, Sentido sentidoPorOmissao,
                                                         Instant instante, List<Incidente> ativos) {
        long agoraMs = instante.toEpochMilli();
        LocalDateTime agora = LocalDateTime.ofInstant(instante, zona);

        // 1. Se existe um imprevisto de âmbito VIAGEM ativo dirigido especificamente a este autocarro,
        //    acompanhamos exatamente essa viagem e sentido.
        Optional<Incidente> viagemFixada = ativos.stream()
                .filter(i -> i.getAmbito() == Ambito.VIAGEM
                        && autocarro.getLinhaId().equals(i.getLinhaId())
                        && autocarro.getMatricula().equals(i.getAutocarro())
                        && i.getInicio() != null && i.getFim() != null
                        && agoraMs >= i.getInicio() && agoraMs <= i.getFim())
                .findFirst();

        if (viagemFixada.isPresent()) {
            Incidente inc = viagemFixada.get();
            Sentido sentido = inc.getSentido();
            List<LinhaParagem> percurso = rede.percurso(autocarro.getLinhaId(), sentido);
            if (percurso.size() >= 2) {
                LocalDateTime partidaDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(inc.getInicio()), zona);
                List<Incidente> aplicaveis = incidentesDaViagem(
                        autocarro.getLinhaId(), sentido, autocarro.getMatricula(), partidaDt, percurso, ativos, agoraMs);
                return construirPosicao(autocarro, sentido, partidaDt, percurso, aplicaveis, agora, agoraMs);
            }
        }

        // 2. Caso geral: escolher a viagem ativa mais relevante no sentido atribuído ao autocarro
        List<LinhaParagem> percurso = rede.percurso(autocarro.getLinhaId(), sentidoPorOmissao);
        if (percurso.size() < 2) {
            return Optional.empty();
        }
        int duracaoTotal = percurso.get(percurso.size() - 1).getMinutosDesdePartida();
        List<LocalTime> horariosPartida = rede.partidas(autocarro.getLinhaId(), sentidoPorOmissao);
        if (horariosPartida.isEmpty()) {
            return Optional.empty();
        }

        record ViagemCandidata(LocalDateTime partidaDt, double decorridoMin, List<Incidente> incidentes) {}
        List<ViagemCandidata> ativas = new ArrayList<>();
        LocalDate hoje = agora.toLocalDate();

        for (int dia = -1; dia <= 1; dia++) {
            LocalDate data = hoje.plusDays(dia);
            for (LocalTime h : horariosPartida) {
                LocalDateTime partidaDt = data.atTime(h);
                if (partidaDt.isAfter(agora)) {
                    continue;
                }
                double decorridoMin = Duration.between(partidaDt, agora).toMillis() / 60_000.0;
                // Otimização: descartar partidas demasiado antigas (nem com o atraso máximo estariam ativas)
                if (decorridoMin > duracaoTotal + 240) {
                    continue;
                }
                List<Incidente> aplicaveis = incidentesDaViagem(
                        autocarro.getLinhaId(), sentidoPorOmissao, autocarro.getMatricula(),
                        partidaDt, percurso, ativos, agoraMs);
                int atraso = atrasoMaximo(aplicaveis);
                if (decorridoMin <= duracaoTotal + atraso) {
                    ativas.add(new ViagemCandidata(partidaDt, decorridoMin, aplicaveis));
                }
            }
        }

        if (ativas.isEmpty()) {
            return Optional.empty();
        }

        // Preferir uma viagem ativa afetada por um imprevisto (para refletir de imediato no mapa);
        // em igualdade, escolher a partida mais recente (menor tempo decorrido).
        ViagemCandidata escolhida = ativas.stream()
                .min(Comparator.<ViagemCandidata, Boolean>comparing(c -> c.incidentes().isEmpty())
                        .thenComparingDouble(ViagemCandidata::decorridoMin))
                .orElseThrow();

        return construirPosicao(autocarro, sentidoPorOmissao, escolhida.partidaDt(), percurso,
                escolhida.incidentes(), agora, agoraMs);
    }

    /** Determina que imprevistos ativos afetam uma viagem específica (mesma regra do GeradorAvisos). */
    private List<Incidente> incidentesDaViagem(String linhaId, Sentido sentido, String autocarroId,
                                               LocalDateTime partidaDt, List<LinhaParagem> percurso,
                                               List<Incidente> ativos, long agoraMs) {
        List<Incidente> r = new ArrayList<>();
        String horaPartidaTxt = partidaDt.toLocalTime().format(RedeService.HH_MM);

        for (Incidente inc : ativos) {
            if (!linhaId.equals(inc.getLinhaId()) || sentido != inc.getSentido()) {
                continue;
            }
            if (inc.getFim() != null && agoraMs > inc.getFim()) {
                continue;
            }
            if (inc.getAmbito() == Ambito.VIAGEM) {
                boolean mesmoAutocarro = inc.getAutocarro() == null || autocarroId.equals(inc.getAutocarro());
                boolean mesmaPartida = horaPartidaTxt.equals(inc.getPartida());
                boolean dentroDaJanela = inc.getInicio() == null || agoraMs >= inc.getInicio();
                if (mesmoAutocarro && mesmaPartida && dentroDaJanela) {
                    r.add(inc);
                }
            } else {
                // PERIODO: afeta as viagens que passam no local do imprevisto entre inicio e fim
                if (inc.getInicio() == null || inc.getFim() == null) {
                    continue;
                }
                int minLocal = minutosAteParagem(percurso, inc.getPosteId());
                if (minLocal < 0) {
                    continue;
                }
                LocalDateTime noLocal = partidaDt.plusMinutes(minLocal);
                LocalDateTime incInicio = LocalDateTime.ofInstant(Instant.ofEpochMilli(inc.getInicio()), zona);
                LocalDateTime incFim = LocalDateTime.ofInstant(Instant.ofEpochMilli(inc.getFim()), zona);
                if (!noLocal.isBefore(incInicio) && !noLocal.isAfter(incFim)) {
                    r.add(inc);
                }
            }
        }
        return r;
    }

    private Optional<PosicaoAutocarro> construirPosicao(Autocarro autocarro, Sentido sentido, LocalDateTime partidaDt,
                                                        List<LinhaParagem> percurso, List<Incidente> incidentesViagem,
                                                        LocalDateTime agora, long agoraMs) {
        int duracaoTotal = percurso.get(percurso.size() - 1).getMinutosDesdePartida();
        double decorridoMin = Math.max(0.0, Duration.between(partidaDt, agora).toMillis() / 60_000.0);
        int atrasoMin = atrasoMaximo(incidentesViagem);

        // Hora real de chegada a cada paragem (minutos desde a partida) = prevista + atraso acumulado até lá.
        // O atraso só conta a partir do local do imprevisto (mesma regra do GeradorAvisos): as paragens
        // antes do local mantêm a hora prevista e o troço que chega ao local é feito mais devagar.
        double[] chegada = chegadasReais(percurso, incidentesViagem);
        double tempoEfetivo = tempoNoHorario(percurso, chegada, decorridoMin);

        // Encontrar o segmento [k, k+1] em que o autocarro se encontra
        int seg = 0;
        for (int k = 0; k < percurso.size() - 1; k++) {
            if (tempoEfetivo >= percurso.get(k).getMinutosDesdePartida()) {
                seg = k;
            }
        }

        LinhaParagem origem = percurso.get(seg);
        LinhaParagem proximo = percurso.get(Math.min(seg + 1, percurso.size() - 1));
        Optional<Poste> posteA = rede.poste(origem.getPosteId());
        Optional<Poste> posteB = rede.poste(proximo.getPosteId());
        if (posteA.isEmpty() || posteB.isEmpty()
                || posteA.get().getLatitude() == null || posteA.get().getLongitude() == null
                || posteB.get().getLatitude() == null || posteB.get().getLongitude() == null) {
            return Optional.empty();
        }

        int minA = origem.getMinutosDesdePartida();
        int minB = proximo.getMinutosDesdePartida();
        int duracaoSeg = Math.max(0, minB - minA);
        double fracao = duracaoSeg > 0 ? Math.max(0.0, Math.min(1.0, (tempoEfetivo - minA) / duracaoSeg)) : 1.0;

        double lat = posteA.get().getLatitude() + fracao * (posteB.get().getLatitude() - posteA.get().getLatitude());
        double lon = posteA.get().getLongitude() + fracao * (posteB.get().getLongitude() - posteA.get().getLongitude());
        double progresso = duracaoTotal > 0 ? Math.max(0.0, Math.min(1.0, tempoEfetivo / duracaoTotal)) : 1.0;

        EstadoAutocarro estado = determinarEstado(incidentesViagem);
        Incidente principal = incidentePrincipal(incidentesViagem);

        int indiceB = Math.min(seg + 1, percurso.size() - 1);
        double duracaoSegReal = chegada[indiceB] - chegada[seg];
        boolean aEsperarNaOrigem = decorridoMin < chegada[0];
        double velocidadeKmh = aEsperarNaOrigem ? 0.0 : calcularVelocidadeKmh(posteA.get(), posteB.get(),
                duracaoSegReal, estado, tempoEfetivo, duracaoTotal);

        String destino = rede.destino(autocarro.getLinhaId(), sentido);
        String partidaTxt = partidaDt.toLocalTime().format(RedeService.HH_MM);

        return Optional.of(new PosicaoAutocarro(
                autocarro.getMatricula(),
                autocarro.getLinhaId(),
                sentido,
                destino,
                partidaTxt,
                arredondar(lat, 6),
                arredondar(lon, 6),
                arredondar(progresso, 4),
                arredondar(velocidadeKmh, 1),
                posteB.get().getId(),
                posteB.get().getNome(),
                atrasoMin,
                estado,
                principal != null ? principal.getId() : null,
                principal != null ? descreverImprevisto(principal, atrasoMin) : null,
                FONTE,
                agoraMs
        ));
    }

    private EstadoAutocarro determinarEstado(List<Incidente> incidentesViagem) {
        if (incidentesViagem.isEmpty()) {
            return EstadoAutocarro.NORMAL;
        }
        boolean suprimido = incidentesViagem.stream()
                .anyMatch(i -> i.getTipo() == TipoIncidente.CORTE_VIA || i.getTipo() == TipoIncidente.PARAGEM_SUPRIMIDA);
        return suprimido ? EstadoAutocarro.SUPRIMIDO : EstadoAutocarro.ATRASADO;
    }

    private Incidente incidentePrincipal(List<Incidente> incidentesViagem) {
        return incidentesViagem.stream()
                .min(Comparator.<Incidente, Integer>comparing(i ->
                                (i.getTipo() == TipoIncidente.CORTE_VIA || i.getTipo() == TipoIncidente.PARAGEM_SUPRIMIDA) ? 0 : 1)
                        .thenComparing(Comparator.comparingInt(Incidente::getAtrasoMin).reversed())
                        .thenComparingLong(Incidente::getCriadoEm))
                .orElse(null);
    }

    private String descreverImprevisto(Incidente inc, int atrasoMin) {
        String local = rede.nomePoste(inc.getPosteId());
        String base = switch (inc.getTipo()) {
            case ATRASO -> "Atraso de " + atrasoMin + " min em " + local;
            case DESVIO -> "Desvio a partir de " + local + (atrasoMin > 0 ? " (+" + atrasoMin + " min)" : "");
            case CORTE_VIA -> {
                String troco = inc.getPosteFimId() != null
                        ? "entre " + local + " e " + rede.nomePoste(inc.getPosteFimId())
                        : "em " + local;
                yield "Corte de via " + troco + (atrasoMin > 0 ? " (+" + atrasoMin + " min)" : "");
            }
            case PARAGEM_SUPRIMIDA -> "Paragem suprimida: " + local;
        };
        if (inc.getDescricao() != null && !inc.getDescricao().isBlank()) {
            return base + " — " + inc.getDescricao();
        }
        return base;
    }

    private static int atrasoMaximo(List<Incidente> incidentesViagem) {
        return incidentesViagem.stream().mapToInt(Incidente::getAtrasoMin).max().orElse(0);
    }

    private static int minutosAteParagem(List<LinhaParagem> percurso, String posteId) {
        for (LinhaParagem lp : percurso) {
            if (lp.getPosteId().equals(posteId)) {
                return lp.getMinutosDesdePartida();
            }
        }
        return -1;
    }

    /**
     * Minutos (desde a partida) em que o autocarro chega a cada paragem do percurso: os previstos mais o
     * maior atraso dos imprevistos cujo local está nessa paragem ou antes dela. Um imprevisto com local
     * fora do percurso conta desde a partida.
     */
    static double[] chegadasReais(List<LinhaParagem> percurso, List<Incidente> incidentesViagem) {
        double[] chegada = new double[percurso.size()];
        for (int k = 0; k < percurso.size(); k++) {
            int atrasoAteK = 0;
            for (Incidente inc : incidentesViagem) {
                int local = indiceParagem(percurso, inc.getPosteId());
                if (local <= k) {
                    atrasoAteK = Math.max(atrasoAteK, inc.getAtrasoMin());
                }
            }
            chegada[k] = percurso.get(k).getMinutosDesdePartida() + atrasoAteK;
        }
        return chegada;
    }

    /**
     * Converte o tempo real decorrido desde a partida no ponto equivalente do horário previsto
     * (minutos previstos), por interpolação entre as chegadas reais a duas paragens seguidas.
     */
    static double tempoNoHorario(List<LinhaParagem> percurso, double[] chegada, double decorridoMin) {
        int ultima = percurso.size() - 1;
        if (decorridoMin <= chegada[0]) {
            return percurso.get(0).getMinutosDesdePartida(); // ainda à espera na origem
        }
        if (decorridoMin >= chegada[ultima]) {
            return percurso.get(ultima).getMinutosDesdePartida(); // chegou ao fim
        }
        for (int k = 0; k < ultima; k++) {
            if (decorridoMin < chegada[k + 1]) {
                double previstoA = percurso.get(k).getMinutosDesdePartida();
                double previstoB = percurso.get(k + 1).getMinutosDesdePartida();
                double real = chegada[k + 1] - chegada[k];
                double fracao = real > 0 ? (decorridoMin - chegada[k]) / real : 1.0;
                return previstoA + fracao * (previstoB - previstoA);
            }
        }
        return percurso.get(ultima).getMinutosDesdePartida();
    }

    private static int indiceParagem(List<LinhaParagem> percurso, String posteId) {
        for (int k = 0; k < percurso.size(); k++) {
            if (percurso.get(k).getPosteId().equals(posteId)) {
                return k;
            }
        }
        return -1;
    }

    private static double calcularVelocidadeKmh(Poste a, Poste b, double duracaoSegMin, EstadoAutocarro estado,
                                                double tempoEfetivo, int duracaoTotal) {
        if (duracaoSegMin <= 0 || tempoEfetivo >= duracaoTotal) {
            return 0.0;
        }
        double distKm = distanciaKm(a.getLatitude(), a.getLongitude(), b.getLatitude(), b.getLongitude());
        double kmh = distKm / (duracaoSegMin / 60.0);
        if (estado == EstadoAutocarro.SUPRIMIDO) {
            return kmh * 0.5;
        }
        return kmh;
    }

    /** Distância aproximada em km (fórmula de Haversine) entre duas coordenadas WGS84. */
    static double distanciaKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double sinLat = Math.sin(dLat / 2.0);
        double sinLon = Math.sin(dLon / 2.0);
        double h = sinLat * sinLat + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * sinLon * sinLon;
        return 2.0 * RAIO_TERRA_KM * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    private static double arredondar(double valor, int casas) {
        double fator = Math.pow(10, casas);
        return Math.round(valor * fator) / fator;
    }
}
