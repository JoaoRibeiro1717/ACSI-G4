package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Paragem de uma linha num sentido (tabela "linha_paragem"): a ordem no percurso e
 * os minutos desde a partida. A hora de passagem = hora de partida + minutosDesdePartida.
 */
@Entity
@Table(name = "linha_paragem",
        uniqueConstraints = @UniqueConstraint(columnNames = {"linhaId", "sentido", "ordem"}))
public class LinhaParagem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String linhaId;

    @Enumerated(EnumType.STRING)
    private Sentido sentido;

    /** 1 = paragem de partida. */
    private int ordem;

    private String posteId;

    private int minutosDesdePartida;

    protected LinhaParagem() {
        // JPA
    }

    public LinhaParagem(String linhaId, Sentido sentido, int ordem, String posteId, int minutosDesdePartida) {
        this.linhaId = linhaId;
        this.sentido = sentido;
        this.ordem = ordem;
        this.posteId = posteId;
        this.minutosDesdePartida = minutosDesdePartida;
    }

    public Long getId() { return id; }
    public String getLinhaId() { return linhaId; }
    public Sentido getSentido() { return sentido; }
    public int getOrdem() { return ordem; }
    public String getPosteId() { return posteId; }
    public int getMinutosDesdePartida() { return minutosDesdePartida; }
}
