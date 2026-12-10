package pt.uminho.pmpu.incidentes;

/** Lançada quando um técnico tenta alterar uma linha fora da sua jurisdição (RNF09). */
public class AcessoNegadoException extends RuntimeException {

    public AcessoNegadoException(String mensagem) {
        super(mensagem);
    }
}
