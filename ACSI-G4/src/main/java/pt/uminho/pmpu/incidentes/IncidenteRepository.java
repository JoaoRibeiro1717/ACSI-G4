package pt.uminho.pmpu.incidentes;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidenteRepository extends JpaRepository<Incidente, String> {

    List<Incidente> findByAtivoTrueOrderByCriadoEmAsc();

    List<Incidente> findByAtivoTrueAndLinhaIdIn(List<String> linhas);
}
