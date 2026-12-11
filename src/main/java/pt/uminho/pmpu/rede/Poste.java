package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Paragem com poste informativo (tabela "postes"). Cada paragem tem um poste, com o mesmo identificador. */
@Entity
@Table(name = "postes")
public class Poste {

    @Id
    private String id;

    private String nome;

    /** Concelho onde fica a paragem – decide que técnicos podem alterar as linhas que lá passam (RBAC). */
    private String municipio;

    /** Coordenadas geográficas (WGS84) da paragem – usadas pelo simulador P3 e pelo mapa do painel técnico. */
    private Double latitude;

    private Double longitude;

    protected Poste() {
        // JPA
    }

    public Poste(String id, String nome, String municipio) {
        this(id, nome, municipio, null, null);
    }

    public Poste(String id, String nome, String municipio, Double latitude, Double longitude) {
        this.id = id;
        this.nome = nome;
        this.municipio = municipio;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void definirCoordenadas(Double latitude, Double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public String getId() { return id; }
    public String getNome() { return nome; }
    public String getMunicipio() { return municipio; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
}
