package pt.uminho.pmpu.rede;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Consulta da rede, usada pelo painel do técnico e pelos ecrãs dos postes. */
@RestController
@RequestMapping("/api/rede")
public class RedeController {

    private final RedeService rede;

    public RedeController(RedeService rede) {
        this.rede = rede;
    }

    /** Linhas (com os dois sentidos, paragens e partidas), postes, técnicos e autocarros. */
    @GetMapping
    public Rede.Dados rede() {
        return rede.dados();
    }

    /** O poste e os serviços que lá param, com as horas de passagem – é o que o ecrã do poste mostra. */
    @GetMapping("/postes/{posteId}")
    public ResponseEntity<Rede.VistaPoste> poste(@PathVariable String posteId) {
        return rede.vistaPoste(posteId).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }
}
