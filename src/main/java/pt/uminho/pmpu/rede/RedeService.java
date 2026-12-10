package pt.uminho.pmpu.rede;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

/**
 * Dados estáticos da rede (linhas, paragens/postes e técnicos).
 * No sistema real viriam do catálogo GTFS validado no MAP ({O2.1.1.d});
 * no protótipo são lidos de src/main/resources/rede.json.
 */
@Service
public class RedeService {

    private final Rede.Dados dados;

    public RedeService(ObjectMapper mapper) throws IOException {
        try (InputStream in = new ClassPathResource("rede.json").getInputStream()) {
            this.dados = mapper.readValue(in, Rede.Dados.class);
        }
    }

    public Rede.Dados dados() {
        return dados;
    }

    public Optional<Rede.Linha> linha(String linhaId) {
        return dados.linhas().stream().filter(l -> l.id().equals(linhaId)).findFirst();
    }

    public Optional<Rede.Poste> poste(String posteId) {
        return dados.postes().stream().filter(p -> p.id().equals(posteId)).findFirst();
    }

    public Optional<Rede.Tecnico> tecnico(String username) {
        return dados.tecnicos().stream().filter(t -> t.username().equals(username)).findFirst();
    }

    /** Postes (paragens) por onde passa a linha – são os ecrãs afetados por um imprevisto nessa linha. */
    public List<String> postesDaLinha(String linhaId) {
        return linha(linhaId).map(l -> l.paragens().stream().map(Rede.ParagemDaLinha::posteId).toList())
                .orElse(List.of());
    }

    /** Linhas que passam num poste, com destino e horário base (para o ecrã). */
    public List<Rede.LinhaNoPoste> linhasDoPoste(String posteId) {
        return dados.linhas().stream()
                .flatMap(l -> l.paragens().stream()
                        .filter(p -> p.posteId().equals(posteId))
                        .map(p -> new Rede.LinhaNoPoste(l.id(), l.nome(), p.destino(), l.frequenciaMin(), p.offsetMin())))
                .toList();
    }
}
