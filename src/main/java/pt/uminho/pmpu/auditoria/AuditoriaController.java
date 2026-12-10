package pt.uminho.pmpu.auditoria;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Consulta dos últimos registos de auditoria (para mostrar na apresentação). */
@RestController
@RequestMapping("/api/auditoria")
public class AuditoriaController {

    private final RegistoAuditoriaRepository repositorio;

    public AuditoriaController(RegistoAuditoriaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @GetMapping
    public List<RegistoAuditoria> ultimos() {
        return repositorio.findTop100ByOrderByIdDesc();
    }
}
