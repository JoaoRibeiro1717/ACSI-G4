package pt.uminho.pmpu.avisos;

import pt.uminho.pmpu.incidentes.Ambito;
import pt.uminho.pmpu.rede.Sentido;

import java.util.List;

/**
 * O que cada paragem de uma linha/sentido vai mostrar – resposta de POST /api/incidentes/previsao.
 * ambito/partida/autocarro/inicio/fim mostram como o pedido foi interpretado (ex.: a viagem de que dia).
 */
public record Previsao(String linhaId, Sentido sentido, String destino, int atrasoMin,
                       Ambito ambito, String partida, String autocarro, long inicio, long fim,
                       List<ImpactoPoste> paragens) {}
