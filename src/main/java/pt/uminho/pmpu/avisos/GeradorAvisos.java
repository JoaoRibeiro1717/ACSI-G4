package pt.uminho.pmpu.avisos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.incidentes.Incidente;
import pt.uminho.pmpu.incidentes.Mensagens.Acao;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;
import pt.uminho.pmpu.incidentes.TipoIncidente;
import pt.uminho.pmpu.rede.Autocarro;
import pt.uminho.pmpu.rede.LinhaParagem;
import pt.uminho.pmpu.rede.RedeService;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Filtro Camel (bean) que transforma um imprevisto nos avisos para cada poste afetado.
 *
 * <p><b>Que paragens?</b> Percorre as paragens da linha, no sentido do imprevisto:</p>
 * <ul>
 *   <li>paragens <b>antes</b> do local: sem alteração (não recebem aviso);</li>
 *   <li>ATRASO: o local e as paragens <b>depois</b> dele ficam com as horas +atraso;</li>
 *   <li>DESVIO: o local e as paragens depois dele recebem o aviso (+atraso, se for indicado);</li>
 *   <li>CORTE_VIA: as paragens do troço cortado ficam "sem serviço"; as depois do troço, +atraso (se indicado);</li>
 *   <li>PARAGEM_SUPRIMIDA: só essa paragem fica "sem serviço".</li>
 * </ul>
 *
 * <p><b>Que passagens?</b> Depende do âmbito:</p>
 * <ul>
 *   <li>VIAGEM: só a viagem escolhida (hora de partida + autocarro);</li>
 *   <li>PERIODO: as viagens que passam no local do imprevisto entre o início e o fim.</li>
 * </ul>
 * Em cada paragem afetada, só essas passagens mudam (hora prevista → nova hora); as outras mantêm-se.
 */
@Component
public class GeradorAvisos {

    private static final Logger log = LoggerFactory.getLogger(GeradorAvisos.class);
    private static final DateTimeFormatter HH_MM = RedeService.HH_MM;

    public static final int ATRASO_MAXIMO_MIN = 240;
    public static final int PERIODO_MAXIMO_MIN = 12 * 60;

    private final RedeService rede;
    private final Clock relogio;

    public GeradorAvisos(RedeService rede, Clock relogio) {
        this.rede = rede;
        this.relogio = relogio;
    }

    // ---------- Do pedido do técnico à ocorrência ----------

    /**
     * Interpreta o pedido do técnico: arruma os valores e resolve o âmbito em instantes (inicio/fim).
     * Viagem: o dia da viagem é o primeiro em que ela ainda não chegou ao fim da linha; fim = chegada + atraso.
     * Período: início = agora se vier vazio; fim = fim indicado ou início + duração.
     */
    public Ocorrencia ocorrencia(PedidoIncidente p) {
        TipoIncidente tipo = p.tipo();
        if (tipo == null) {
            throw new IllegalArgumentException("O tipo de imprevisto é obrigatório.");
        }
        validarLinha(p.linhaId(), p.sentido());
        int atraso = p.atrasoMin() == null ? 0 : Math.max(0, p.atrasoMin());
        if (tipo == TipoIncidente.PARAGEM_SUPRIMIDA) {
            atraso = 0;
        }
        String fimTroco = p.posteFimId();
        if (tipo != TipoIncidente.CORTE_VIA || fimTroco == null || fimTroco.isBlank() || fimTroco.equals(p.posteId())) {
            fimTroco = null;
        }
        String descricao = p.descricao() == null || p.descricao().isBlank() ? null : p.descricao().trim();
        Ambito ambito = p.ambito() != null ? p.ambito() : (tipo == TipoIncidente.ATRASO ? Ambito.VIAGEM : Ambito.PERIODO);

        String partida = null, autocarro = null;
        long inicio, fim;
        if (ambito == Ambito.VIAGEM) {
            LocalTime hora = horaPartida(p);
            autocarro = autocarro(p);
            partida = hora.format(HH_MM);
            int duracao = minutosAteAoFim(p) + atraso;
            LocalDateTime viagem = diaDaViagem(hora, duracao);
            inicio = ms(viagem);
            fim = ms(viagem.plusMinutes(duracao));
        } else {
            inicio = p.inicio() != null ? p.inicio() : relogio.millis();
            if (p.fim() != null) {
                fim = p.fim();
            } else if (p.duracaoMin() != null) {
                fim = inicio + p.duracaoMin() * 60_000L;
            } else {
                throw new IllegalArgumentException("Indique o fim ou a duração do período.");
            }
        }
        return new Ocorrencia(p.linhaId(), p.sentido(), p.posteId(), fimTroco, tipo, atraso, descricao,
                ambito, partida, autocarro, inicio, fim);
    }

    private LocalTime horaPartida(PedidoIncidente p) {
        if (p.partida() == null || p.partida().isBlank()) {
            throw new IllegalArgumentException("Escolha a viagem (hora de partida).");
        }
        LocalTime hora;
        try {
            hora = LocalTime.parse(p.partida().trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Hora de partida inválida: " + p.partida());
        }
        if (!rede.partidas(p.linhaId(), p.sentido()).contains(hora)) {
            throw new IllegalArgumentException("Não há partida às " + hora.format(HH_MM) + " na linha "
                    + p.linhaId() + " (" + p.sentido() + ").");
        }
        return hora;
    }

    private String autocarro(PedidoIncidente p) {
        if (p.autocarro() == null || p.autocarro().isBlank()) {
            throw new IllegalArgumentException("Escolha o autocarro da viagem.");
        }
        Autocarro a = rede.autocarro(p.autocarro().trim())
                .orElseThrow(() -> new IllegalArgumentException("Autocarro desconhecido: " + p.autocarro()));
        if (!a.getLinhaId().equals(p.linhaId())) {
            throw new IllegalArgumentException("O autocarro " + a.getMatricula() + " não está afeto à linha "
                    + p.linhaId() + ".");
        }
        return a.getMatricula();
    }

    private int minutosAteAoFim(PedidoIncidente p) {
        List<LinhaParagem> percurso = rede.percurso(p.linhaId(), p.sentido());
        return percurso.get(percurso.size() - 1).getMinutosDesdePartida();
    }

    /** Ontem, hoje ou amanhã: o primeiro dia em que a viagem ainda não acabou (contando com o atraso). */
    private LocalDateTime diaDaViagem(LocalTime hora, int duracaoMin) {
        LocalDateTime agora = LocalDateTime.now(relogio);
        for (int d = -1; d <= 1; d++) {
            LocalDateTime partida = LocalDate.now(relogio).plusDays(d).atTime(hora);
            if (!partida.plusMinutes(duracaoMin).isBefore(agora)) {
                return partida;
            }
        }
        return LocalDate.now(relogio).plusDays(1).atTime(hora);
    }

    // ---------- Validação ----------

    private void validarLinha(String linhaId, Object sentido) {
        if (rede.linha(linhaId).isEmpty()) {
            throw new IllegalArgumentException("Linha desconhecida: " + linhaId);
        }
        if (sentido == null) {
            throw new IllegalArgumentException("O sentido é obrigatório.");
        }
    }

    /** Verifica se a ocorrência faz sentido na rede. Lança IllegalArgumentException (→ 400 ou Dead Letter Channel). */
    public void validar(Ocorrencia o) {
        if (o.tipo() == null) {
            throw new IllegalArgumentException("O tipo de imprevisto é obrigatório.");
        }
        validarLinha(o.linhaId(), o.sentido());
        List<LinhaParagem> percurso = rede.percurso(o.linhaId(), o.sentido());
        int i = indice(percurso, o.posteId(), o);
        if (o.posteFimId() != null && indice(percurso, o.posteFimId(), o) < i) {
            throw new IllegalArgumentException("O fim do troço tem de vir depois do início, no sentido escolhido.");
        }
        if (o.tipo() == TipoIncidente.ATRASO && o.atrasoMin() < 1) {
            throw new IllegalArgumentException("Indique o atraso previsto (em minutos).");
        }
        if (o.atrasoMin() > ATRASO_MAXIMO_MIN) {
            throw new IllegalArgumentException("O atraso não pode passar de " + ATRASO_MAXIMO_MIN + " min.");
        }
        if (o.ambito() == null) {
            throw new IllegalArgumentException("O âmbito (viagem ou período) é obrigatório.");
        }
        if (o.ambito() == Ambito.VIAGEM && o.partida() == null) {
            throw new IllegalArgumentException("Escolha a viagem (hora de partida).");
        }
        if (o.fim() <= o.inicio()) {
            throw new IllegalArgumentException("O fim do período tem de ser depois do início.");
        }
        if (o.ambito() == Ambito.PERIODO && o.fim() - o.inicio() > PERIODO_MAXIMO_MIN * 60_000L) {
            throw new IllegalArgumentException("O período não pode passar de " + PERIODO_MAXIMO_MIN / 60 + " horas.");
        }
    }

    /** Usado na rota R2: valida o evento recebido do Kafka. Se falhar, vai para o Dead Letter Channel (pmpu.erros). */
    public EventoIncidente validarEvento(EventoIncidente e) {
        if (e == null || e.eventId() == null || e.incidenteId() == null || e.acao() == null) {
            throw new IllegalArgumentException("Evento de imprevisto incompleto: " + e);
        }
        validar(Ocorrencia.de(e));
        return e;
    }

    private static int indice(List<LinhaParagem> percurso, String posteId, Ocorrencia o) {
        for (int k = 0; k < percurso.size(); k++) {
            if (percurso.get(k).getPosteId().equals(posteId)) {
                return k;
            }
        }
        throw new IllegalArgumentException("A paragem " + posteId + " não faz parte da linha " + o.linhaId()
                + " no sentido " + o.sentido() + ".");
    }

    // ---------- Cálculo do impacto ----------

    /** O que cada paragem da linha (no sentido do imprevisto) vai mostrar. Usado na pré-visualização e na R2. */
    public Previsao prever(Ocorrencia o) {
        validar(o);
        List<LinhaParagem> percurso = rede.percurso(o.linhaId(), o.sentido());
        int i = indice(percurso, o.posteId(), o);
        int j = o.posteFimId() == null ? i : indice(percurso, o.posteFimId(), o);
        String destino = rede.destino(o.linhaId(), o.sentido());
        List<LocalDateTime> viagens = viagensAfetadas(o, percurso.get(i).getMinutosDesdePartida());
        LocalDateTime agora = LocalDateTime.now(relogio);

        List<ImpactoPoste> paragens = new ArrayList<>();
        for (int k = 0; k < percurso.size(); k++) {
            LinhaParagem p = percurso.get(k);
            Efeito efeito = efeito(o.tipo(), o.atrasoMin(), k, i, j);
            if (efeito == Efeito.SEM_ALTERACAO) {
                paragens.add(new ImpactoPoste(p.getPosteId(), rede.nomePoste(p.getPosteId()), p.getOrdem(),
                        efeito, null, List.of()));
                continue;
            }
            int atraso = efeito == Efeito.ATRASADO ? o.atrasoMin() : 0;
            List<Passagem> passagens = new ArrayList<>();
            for (LocalDateTime partida : viagens) {
                LocalDateTime prevista = partida.plusMinutes(p.getMinutosDesdePartida());
                LocalDateTime real = efeito == Efeito.SEM_SERVICO ? prevista : prevista.plusMinutes(atraso);
                if (!real.isBefore(agora.withSecond(0).withNano(0))) { // as que já passaram não interessam
                    passagens.add(new Passagem(prevista.format(HH_MM),
                            efeito == Efeito.SEM_SERVICO ? null : real.format(HH_MM)));
                }
            }
            String horaNestaParagem = viagens.isEmpty() ? "?"
                    : viagens.get(0).plusMinutes(p.getMinutosDesdePartida()).format(HH_MM);
            String mensagem = prefixo(o.linhaId(), destino) + texto(o, efeito, percurso, k, i, j, horaNestaParagem);
            paragens.add(new ImpactoPoste(p.getPosteId(), rede.nomePoste(p.getPosteId()), p.getOrdem(),
                    efeito, mensagem, passagens));
        }
        return new Previsao(o.linhaId(), o.sentido(), destino, o.atrasoMin(), o.ambito(), o.partida(),
                o.autocarro(), o.inicio(), o.fim(), paragens);
    }

    /**
     * Viagens (instante de partida) abrangidas pelo imprevisto.
     * VIAGEM: só a escolhida. PERIODO: as que passam no local do imprevisto entre o início e o fim.
     */
    private List<LocalDateTime> viagensAfetadas(Ocorrencia o, int minutosAteAoLocal) {
        LocalDateTime inicio = dataHora(o.inicio()), fim = dataHora(o.fim());
        if (o.ambito() == Ambito.VIAGEM) {
            return List.of(inicio);
        }
        List<LocalDateTime> r = new ArrayList<>();
        LocalDate hoje = LocalDate.now(relogio);
        for (int d = -1; d <= 1; d++) {
            for (LocalTime h : rede.partidas(o.linhaId(), o.sentido())) {
                LocalDateTime partida = hoje.plusDays(d).atTime(h);
                LocalDateTime noLocal = partida.plusMinutes(minutosAteAoLocal);
                if (!noLocal.isBefore(inicio) && !noLocal.isAfter(fim)) {
                    r.add(partida);
                }
            }
        }
        r.sort(null);
        return r;
    }

    /** A regra do cenário: k = posição da paragem no percurso, i..j = local (paragem ou troço) do imprevisto. */
    static Efeito efeito(TipoIncidente tipo, int atrasoMin, int k, int i, int j) {
        return switch (tipo) {
            case ATRASO -> k >= i ? Efeito.ATRASADO : Efeito.SEM_ALTERACAO;
            case DESVIO -> k < i ? Efeito.SEM_ALTERACAO : (atrasoMin > 0 ? Efeito.ATRASADO : Efeito.AVISO);
            case CORTE_VIA -> k >= i && k <= j ? Efeito.SEM_SERVICO
                    : (k > j && atrasoMin > 0 ? Efeito.ATRASADO : Efeito.SEM_ALTERACAO);
            case PARAGEM_SUPRIMIDA -> k == i ? Efeito.SEM_SERVICO : Efeito.SEM_ALTERACAO;
        };
    }

    private static String prefixo(String linhaId, String destino) {
        return "Linha " + linhaId + " → " + destino + ": ";
    }

    /** Texto do aviso. Na viagem fala do autocarro das HH:MM (hora nesta paragem); no período diz até quando. */
    private String texto(Ocorrencia o, Efeito efeito, List<LinhaParagem> percurso, int k, int i, int j, String hora) {
        String local = rede.nomePoste(percurso.get(i).getPosteId());
        String troco = i == j ? "em " + local : "entre " + local + " e " + rede.nomePoste(percurso.get(j).getPosteId());
        String seguinte = k + 1 < percurso.size()
                ? " Utilize a paragem " + rede.nomePoste(percurso.get(k + 1).getPosteId()) + "." : "";
        String base;
        if (o.ambito() == Ambito.VIAGEM) {
            String bus = "o autocarro das " + hora;
            base = switch (o.tipo()) {
                case ATRASO -> bus + " tem um atraso de " + o.atrasoMin() + " min devido a ocorrência em " + local + ".";
                case DESVIO -> bus + " segue desviado a partir de " + local
                        + (o.atrasoMin() > 0 ? " (atraso de " + o.atrasoMin() + " min)." : ".");
                case CORTE_VIA -> efeito == Efeito.SEM_SERVICO
                        ? bus + " não serve esta paragem (corte de via " + troco + ")."
                        : bus + " tem um atraso de " + o.atrasoMin() + " min devido ao corte de via " + troco + ".";
                case PARAGEM_SUPRIMIDA -> bus + " não para nesta paragem." + seguinte;
            };
        } else {
            base = switch (o.tipo()) {
                case ATRASO -> "atraso de " + o.atrasoMin() + " min devido a ocorrência em " + local + ".";
                case DESVIO -> "percurso desviado a partir de " + local
                        + (o.atrasoMin() > 0 ? ", atraso de " + o.atrasoMin() + " min." : ".");
                case CORTE_VIA -> efeito == Efeito.SEM_SERVICO
                        ? "sem serviço nesta paragem (corte de via " + troco + ")."
                        : "atraso de " + o.atrasoMin() + " min devido ao corte de via " + troco + ".";
                case PARAGEM_SUPRIMIDA -> "paragem suprimida temporariamente." + seguinte;
            } + " " + periodo(o);
        }
        return o.descricao() == null ? base : base + " " + o.descricao();
    }

    private String periodo(Ocorrencia o) {
        LocalDateTime inicio = dataHora(o.inicio()), fim = dataHora(o.fim());
        return inicio.isAfter(LocalDateTime.now(relogio))
                ? "Das " + inicio.format(HH_MM) + " às " + fim.format(HH_MM) + "."
                : "Até às " + fim.format(HH_MM) + ".";
    }

    // ---------- Avisos ----------

    /**
     * Um evento → N avisos, um por cada poste afetado. As paragens sem alteração não recebem nada; ao criar,
     * também não recebem as paragens onde as passagens afetadas já aconteceram.
     */
    public List<AvisoPoste> gerar(EventoIncidente e) {
        long agora = relogio.millis();
        Previsao p = prever(Ocorrencia.de(e));
        boolean encerrado = e.acao() == Acao.ENCERRADO;
        return p.paragens().stream()
                .filter(x -> x.efeito() != Efeito.SEM_ALTERACAO)
                .filter(x -> encerrado || !x.passagens().isEmpty())
                .map(x -> encerrado ? normalizado(x, p) : x)
                .map(x -> new AvisoPoste(e.eventId() + ":" + x.posteId(), e.eventId(), x.posteId(),
                        e.incidenteId(), e.linhaId(), e.sentido(), p.destino(), e.acao().name(), e.tipo().name(),
                        x.efeito(), x.mensagem(), x.efeito() == Efeito.ATRASADO ? e.atrasoMin() : 0,
                        e.ambito(), e.partida(), e.autocarro(), e.inicio(), e.fim(),
                        x.passagens(), e.criadoEm(), agora))
                .toList();
    }

    /** Ao encerrar, as mesmas paragens recebem "serviço normalizado" e as horas previstas voltam a valer. */
    private static ImpactoPoste normalizado(ImpactoPoste x, Previsao p) {
        return new ImpactoPoste(x.posteId(), x.nome(), x.ordem(), Efeito.NORMALIZADO,
                prefixo(p.linhaId(), p.destino()) + "serviço normalizado.", List.of());
    }

    /**
     * Avisos de um imprevisto ainda ativo, recalculados agora. São enviados a um poste que (re)liga
     * – recupera o que perdeu offline – e mostrados no painel do técnico.
     */
    public List<AvisoPoste> avisosAtivos(Incidente i) {
        Previsao p;
        try {
            p = prever(Ocorrencia.de(i));
        } catch (IllegalArgumentException ex) {
            log.warn("Imprevisto {} ignorado (dados antigos ou inválidos): {}", i.getId(), ex.getMessage());
            return List.of();
        }
        long agora = relogio.millis();
        return p.paragens().stream()
                .filter(x -> x.efeito() != Efeito.SEM_ALTERACAO && !x.passagens().isEmpty())
                .map(x -> new AvisoPoste("estado:" + i.getId() + ":" + x.posteId(), "estado:" + i.getId(),
                        x.posteId(), i.getId(), i.getLinhaId(), i.getSentido(), p.destino(), Acao.CRIADO.name(),
                        i.getTipo().name(), x.efeito(), x.mensagem(),
                        x.efeito() == Efeito.ATRASADO ? i.getAtrasoMin() : 0,
                        p.ambito(), p.partida(), p.autocarro(), p.inicio(), p.fim(),
                        x.passagens(), i.getCriadoEm(), agora))
                .toList();
    }

    public Optional<AvisoPoste> avisoAtivo(String posteId, Incidente i) {
        return avisosAtivos(i).stream().filter(a -> a.posteId().equals(posteId)).findFirst();
    }

    // ---------- Datas ----------

    private long ms(LocalDateTime t) {
        return t.atZone(relogio.getZone()).toInstant().toEpochMilli();
    }

    private LocalDateTime dataHora(long ms) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), relogio.getZone());
    }
}
