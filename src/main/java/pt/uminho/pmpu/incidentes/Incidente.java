package pt.uminho.pmpu.incidentes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import pt.uminho.pmpu.rede.Sentido;

/**
 * Imprevisto registado por um técnico municipal ({O3.2.1.d}, tabela "incidentes").
 * É localizado: acontece numa linha, num sentido, numa paragem (posteId) ou num troço (posteId → posteFimId).
 */
@Entity
@Table(name = "incidentes")
public class Incidente {

    @Id
    private String id;

    @Column(nullable = false)
    private String linhaId;

    @Enumerated(EnumType.STRING)
    private Sentido sentido;

    /** Paragem onde ocorre o imprevisto (ou início do troço, no corte de via). */
    private String posteId;

    /** Fim do troço (só no corte de via; null = só a paragem posteId). */
    private String posteFimId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoIncidente tipo;

    private int atrasoMin;

    @Column(length = 500)
    private String descricao;

    /** VIAGEM ou PERIODO. */
    @Enumerated(EnumType.STRING)
    private Ambito ambito;

    /** Viagem: hora de partida ("HH:mm") e matrícula do autocarro. */
    private String partida;

    private String autocarro;

    /** Instantes (ms) em que o imprevisto começa e acaba. Na viagem: partida e chegada ao fim da linha (+atraso). */
    private Long inicio;

    /** Quando passa, o imprevisto é encerrado automaticamente (EncerramentoAutomatico). */
    private Long fim;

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

    public Incidente(String id, String linhaId, Sentido sentido, String posteId, String posteFimId,
                     TipoIncidente tipo, int atrasoMin, String descricao,
                     Ambito ambito, String partida, String autocarro, long inicio, long fim,
                     String tecnico, String municipio, long criadoEm) {
        this.id = id;
        this.linhaId = linhaId;
        this.sentido = sentido;
        this.posteId = posteId;
        this.posteFimId = posteFimId;
        this.tipo = tipo;
        this.atrasoMin = atrasoMin;
        this.descricao = descricao;
        this.ambito = ambito;
        this.partida = partida;
        this.autocarro = autocarro;
        this.inicio = inicio;
        this.fim = fim;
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
    public Sentido getSentido() { return sentido; }
    public String getPosteId() { return posteId; }
    public String getPosteFimId() { return posteFimId; }
    public TipoIncidente getTipo() { return tipo; }
    public int getAtrasoMin() { return atrasoMin; }
    public String getDescricao() { return descricao; }
    public Ambito getAmbito() { return ambito; }
    public String getPartida() { return partida; }
    public String getAutocarro() { return autocarro; }
    public Long getInicio() { return inicio; }
    public Long getFim() { return fim; }
    public String getTecnico() { return tecnico; }
    public String getMunicipio() { return municipio; }
    public boolean isAtivo() { return ativo; }
    public long getCriadoEm() { return criadoEm; }
    public Long getEncerradoEm() { return encerradoEm; }
}
