package pt.uminho.pmpu.avisos;

/**
 * Padrão GoF Observer (behavioral) – papel "Observer".
 * Quem quer ser notificado dos avisos regista-se na {@link CentralAvisos} (o "Subject").
 * Implementações: {@link EcraPoste} (o ecrã de uma paragem) e {@link MedidorLatencia} (mede o RNF02).
 */
public interface ObservadorAvisos {

    /** Valor especial de {@link #posteObservado()} para receber os avisos de todos os postes. */
    String TODOS = "*";

    /** Poste cujos avisos este observador quer receber, ou {@link #TODOS}. */
    String posteObservado();

    /** Chamado pela CentralAvisos sempre que chega um aviso para o poste observado. */
    void atualizar(AvisoPoste aviso);
}
