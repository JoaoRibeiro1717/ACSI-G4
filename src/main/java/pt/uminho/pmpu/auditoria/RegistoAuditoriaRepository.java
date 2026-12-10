package pt.uminho.pmpu.auditoria;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RegistoAuditoriaRepository extends JpaRepository<RegistoAuditoria, Long> {

    List<RegistoAuditoria> findTop100ByOrderByIdDesc();
}
