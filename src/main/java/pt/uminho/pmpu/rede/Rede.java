package pt.uminho.pmpu.rede;

import java.util.List;

/** Vistas da rede devolvidas pela API (GET /api/rede e GET /api/rede/postes/{id}). Ver docs/contratos.md. */
public final class Rede {

    private Rede() {}

    /** Tudo o que o painel do técnico precisa de saber sobre a rede. */
    public record Dados(List<LinhaInfo> linhas, List<Poste> postes, List<Tecnico> tecnicos,
                        List<Autocarro> autocarros) {}

    /** Linha com os concelhos que serve (para o RBAC) e os dois sentidos. */
    public record LinhaInfo(String id, String nome, List<String> municipios, List<SentidoInfo> sentidos) {}

    /** Um sentido: destino (última paragem), paragens pela ordem do percurso e horas de partida ("HH:mm"). */
    public record SentidoInfo(Sentido sentido, String destino, List<ParagemInfo> paragens, List<String> partidas) {}

    public record ParagemInfo(int ordem, String posteId, String nome, String municipio, int minutosDesdePartida) {}

    /** O que o ecrã de um poste precisa: o poste e os serviços (linha + sentido) que lá param, com as horas. */
    public record VistaPoste(Poste poste, List<Servico> servicos) {}

    /** Linha num sentido, vista de uma paragem: horas de passagem ao longo do dia ("HH:mm"). */
    public record Servico(String linhaId, String nome, Sentido sentido, String destino, List<String> horas) {}
}
