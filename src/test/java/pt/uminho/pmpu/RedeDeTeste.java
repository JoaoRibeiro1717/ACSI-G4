package pt.uminho.pmpu;

import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import pt.uminho.pmpu.rede.CarregadorRede;
import pt.uminho.pmpu.rede.RedeService;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Prepara um teste com a rede do rede.json carregada numa base de dados H2 em memória
 * (só JPA + CarregadorRede + RedeService: sem Kafka, sem Camel, sem Docker).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@DataJpaTest
@Import({JacksonAutoConfiguration.class, CarregadorRede.class, RedeService.class})
public @interface RedeDeTeste {
}
