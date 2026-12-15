package pt.uminho.pmpu.camel;

import org.springframework.stereotype.Component;
import pt.uminho.pmpu.incidentes.Mensagens.EventoIncidente;

import java.util.Map;
import java.util.Set;

/**
 * Filtro da rota R2: só deixa passar mensagens cujo esquema e versão o protótipo conhece.
 * Uma mensagem com esquema desconhecido ou versão não suportada lança uma exceção e, depois das
 * novas tentativas, vai para o Dead Letter Channel (pmpu.erros).
 *
 * <p>Quando um esquema mudar de forma incompatível, sobe-se a versão e acrescenta-se aqui; durante a
 * transição podem conviver as duas versões (ex.: {@code Set.of(1, 2)}).
 */
@Component
public class ValidadorEsquema {

    /** Versões suportadas de cada esquema que a R2 consome. */
    static final Map<String, Set<Integer>> SUPORTADAS = Map.of(
            EventoIncidente.ESQUEMA, Set.of(EventoIncidente.VERSAO));

    public EventoIncidente validar(EventoIncidente e) {
        if (e == null) {
            throw new IllegalArgumentException("Mensagem vazia.");
        }
        if (e.esquema() == null) {
            throw new IllegalArgumentException("Mensagem sem esquema (campo \"esquema\" em falta).");
        }
        Set<Integer> versoes = SUPORTADAS.get(e.esquema());
        if (versoes == null) {
            throw new IllegalArgumentException("Esquema desconhecido: " + e.esquema()
                    + " (esperado " + EventoIncidente.ESQUEMA + ").");
        }
        if (!versoes.contains(e.versao())) {
            throw new IllegalArgumentException("Versão não suportada do esquema " + e.esquema() + ": "
                    + e.versao() + " (suportadas: " + versoes + ").");
        }
        return e;
    }
}
