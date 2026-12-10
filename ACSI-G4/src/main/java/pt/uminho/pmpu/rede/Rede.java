package pt.uminho.pmpu.rede;

import java.util.List;

/** Modelo da rede de transportes do cenário (carregado de rede.json). */
public final class Rede {

    private Rede() {}

    public record Linha(String id, String nome, List<String> municipios, int frequenciaMin,
                        List<ParagemDaLinha> paragens) {}

    public record ParagemDaLinha(String posteId, String destino, int offsetMin) {}

    public record Poste(String id, String nome, String municipio) {}

    public record Tecnico(String username, String municipio) {}

    /** Ficheiro rede.json completo. */
    public record Dados(List<Linha> linhas, List<Poste> postes, List<Tecnico> tecnicos) {}

    /** Linha tal como é vista por um poste (para o ecrã mostrar os próximos autocarros). */
    public record LinhaNoPoste(String linhaId, String nome, String destino, int frequenciaMin, int offsetMin) {}
}
