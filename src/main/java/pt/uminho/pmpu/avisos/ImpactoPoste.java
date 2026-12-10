package pt.uminho.pmpu.avisos;

import java.util.List;

/**
 * Resultado do cálculo do {@link GeradorAvisos} para uma paragem do percurso.
 * mensagem = null e passagens vazia se SEM_ALTERACAO. passagens = só as passagens afetadas que ainda não passaram.
 */
public record ImpactoPoste(String posteId, String nome, int ordem, Efeito efeito, String mensagem,
                           List<Passagem> passagens) {}
