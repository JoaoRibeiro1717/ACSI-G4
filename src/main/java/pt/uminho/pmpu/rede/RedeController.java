package pt.uminho.pmpu.rede;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Consulta da rede, usada pelo painel do técnico e pelos ecrãs dos postes. */
@RestController
@RequestMapping("/api/rede")
public class RedeController {

    private final RedeService rede;

    public RedeController(RedeService rede) {
        this.rede = rede;
    }

    @GetMapping
    public Rede.Dados rede() {
        return rede.dados();
    }

    @GetMapping("/postes/{posteId}")
    public ResponseEntity<Map<String, Object>> poste(@PathVariable String posteId) {
        return rede.poste(posteId)
                .<ResponseEntity<Map<String, Object>>>map(p -> ResponseEntity.ok(Map.of(
                        "poste", p,
                        "linhas", rede.linhasDoPoste(posteId))))
                .orElse(ResponseEntity.notFound().build());
    }
}
