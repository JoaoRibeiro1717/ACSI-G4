package pt.uminho.pmpu.incidentes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Imprevisto registado por um técnico municipal ({O3.2.1.d}, tabela "incidentes"). */
@Entity
@Table(name = "incidentes")
public class Incidente {

    @Id
    private String id;

    @Column(nullable = false)
    private String linhaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoIncidente tipo;

    private int atrasoMin;

    @Column(length = 500)
    private String descricao;

    @Column(nullable = false)
    private String tecnico;

    @Column(nullable = false)
    private String municipio;

    private boolean ativo;

    private long criadoEm;

    private Long encerradoEm;

    protected Incidente() {
        // JPA
    }

    public Incidente(String id, String linhaId, TipoIncidente tipo, int atrasoMin, String descricao,
                     String tecnico, String municipio, long criadoEm) {
        this.id = id;
        this.linhaId = linhaId;
        this.tipo = tipo;
        this.atrasoMin = atrasoMin;
        this.descricao = descricao;
        this.tecnico = tecnico;
        this.municipio = municipio;
        this.criadoEm = criadoEm;
        this.ativo = true;
    }

    public void encerrar(long quando) {
        this.ativo = false;
        this.encerradoEm = quando;
    }

    public String getId() { return id; }
    public String getLinhaId() { return linhaId; }
    public TipoIncidente getTipo() { return tipo; }
    public int getAtrasoMin() { return atrasoMin; }
    public String getDescricao() { return descricao; }
    public String getTecnico() { return tecnico; }
    public String getMunicipio() { return municipio; }
    public boolean isAtivo() { return ativo; }
    public long getCriadoEm() { return criadoEm; }
    public Long getEncerradoEm() { return encerradoEm; }
}
