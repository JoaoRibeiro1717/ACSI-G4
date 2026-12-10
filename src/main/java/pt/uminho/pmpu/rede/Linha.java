package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Linha de autocarro (tabela "linhas"). As paragens e as partidas estão em linha_paragem e partidas. */
@Entity
@Table(name = "linhas")
public class Linha {

    @Id
    private String id;

    private String nome;

    protected Linha() {
        // JPA
    }

    public Linha(String id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public String getId() { return id; }
    public String getNome() { return nome; }
}
