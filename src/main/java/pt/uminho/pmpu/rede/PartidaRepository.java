package pt.uminho.pmpu.rede;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PartidaRepository extends JpaRepository<Partida, Long> {

    List<Partida> findByLinhaIdAndSentidoOrderByHoraPartidaAsc(String linhaId, Sentido sentido);
}
