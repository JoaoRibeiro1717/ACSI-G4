package pt.uminho.pmpu.incidentes;

/** A que passagens se aplica um imprevisto. */
public enum Ambito {
    /** Uma viagem concreta (hora de partida + autocarro). Por defeito no ATRASO. */
    VIAGEM,
    /** Todas as viagens que passam no local entre o início e o fim. Por defeito no corte de via, desvio e paragem suprimida. */
    PERIODO
}
