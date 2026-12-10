package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Técnico municipal (tabela "tecnicos"). Só pode alterar linhas que servem o seu concelho (RNF09). */
@Entity
@Table(name = "tecnicos")
public class Tecnico {

    @Id
    private String username;

    private String municipio;

    protected Tecnico() {
        // JPA
    }

    public Tecnico(String username, String municipio) {
        this.username = username;
        this.municipio = municipio;
    }

    public String getUsername() { return username; }
    public String getMunicipio() { return municipio; }
}
