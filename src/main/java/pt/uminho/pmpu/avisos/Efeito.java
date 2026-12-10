package pt.uminho.pmpu.avisos;

/** O que um imprevisto faz a uma paragem, calculado pelo {@link GeradorAvisos}. */
public enum Efeito {
    /** Paragem antes do local do imprevisto: não recebe aviso. */
    SEM_ALTERACAO,
    /** As próximas passagens chegam mais tarde: hora prevista → nova hora (+atraso). */
    ATRASADO,
    /** Paragem sem serviço (troço cortado ou paragem suprimida). */
    SEM_SERVICO,
    /** Só uma mensagem, as horas mantêm-se (ex.: desvio sem atraso). */
    AVISO,
    /** O imprevisto foi encerrado: a paragem volta ao normal. */
    NORMALIZADO
}
