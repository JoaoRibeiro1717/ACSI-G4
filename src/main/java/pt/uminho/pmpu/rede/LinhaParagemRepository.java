package pt.uminho.pmpu.rede;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LinhaParagemRepository extends JpaRepository<LinhaParagem, Long> {

    /** Percurso de uma linha num sentido, pela ordem das paragens. */
    List<LinhaParagem> findByLinhaIdAndSentidoOrderByOrdemAsc(String linhaId, Sentido sentido);

    List<LinhaParagem> findByPosteId(String posteId);
}
