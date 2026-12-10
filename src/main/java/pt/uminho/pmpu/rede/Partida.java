package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;

/** Hora de partida de um autocarro da primeira paragem de uma linha, num sentido (tabela "partidas"). */
@Entity
@Table(name = "partidas")
public class Partida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String linhaId;

    @Enumerated(EnumType.STRING)
    private Sentido sentido;

    private LocalTime horaPartida;

    protected Partida() {
        // JPA
    }

    public Partida(String linhaId, Sentido sentido, LocalTime horaPartida) {
        this.linhaId = linhaId;
        this.sentido = sentido;
        this.horaPartida = horaPartida;
    }

    public Long getId() { return id; }
    public String getLinhaId() { return linhaId; }
    public Sentido getSentido() { return sentido; }
    public LocalTime getHoraPartida() { return horaPartida; }
}
