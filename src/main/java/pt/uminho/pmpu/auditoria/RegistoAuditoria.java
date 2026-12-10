package pt.uminho.pmpu.auditoria;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Registo de auditoria ({O6.2.d}, tabela "auditoria"). Só se acrescentam linhas, nunca se alteram. */
@Entity
@Table(name = "auditoria")
public class RegistoAuditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String acao;
    private String autor;
    private String municipio;
    private String alvo;
    private String resultado;
    @Column(length = 1000)
    private String detalhes;
    private long timestamp;

    protected RegistoAuditoria() {
        // JPA
    }

    public RegistoAuditoria(EventoAuditoria e) {
        this.acao = e.acao();
        this.autor = e.autor();
        this.municipio = e.municipio();
        this.alvo = e.alvo();
        this.resultado = e.resultado();
        this.detalhes = e.detalhes();
        this.timestamp = e.timestamp();
    }

    public Long getId() { return id; }
    public String getAcao() { return acao; }
    public String getAutor() { return autor; }
    public String getMunicipio() { return municipio; }
    public String getAlvo() { return alvo; }
    public String getResultado() { return resultado; }
    public String getDetalhes() { return detalhes; }
    public long getTimestamp() { return timestamp; }
}
