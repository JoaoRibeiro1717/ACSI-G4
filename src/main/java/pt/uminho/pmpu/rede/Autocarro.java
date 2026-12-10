package pt.uminho.pmpu.rede;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Autocarro afeto a uma linha (tabela "autocarros"). Ainda não entra no cenário; serve o simulador P3 (extra). */
@Entity
@Table(name = "autocarros")
public class Autocarro {

    @Id
    private String matricula;

    private String linhaId;

    private String operador;

    protected Autocarro() {
        // JPA
    }

    public Autocarro(String matricula, String linhaId, String operador) {
        this.matricula = matricula;
        this.linhaId = linhaId;
        this.operador = operador;
    }

    public String getMatricula() { return matricula; }
    public String getLinhaId() { return linhaId; }
    public String getOperador() { return operador; }
}
