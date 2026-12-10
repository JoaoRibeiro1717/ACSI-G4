package pt.uminho.pmpu.avisos;

/**
 * Uma passagem de um autocarro numa paragem: hora prevista no horário e nova hora ("HH:mm").
 * novaHora = null quando a paragem está sem serviço; igual à prevista quando não há atraso.
 */
public record Passagem(String horaPrevista, String novaHora) {}
