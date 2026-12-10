package pt.uminho.pmpu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * PMPU – protótipo do M3 (ACSI).
 * Cenário: atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto.
 */
@SpringBootApplication
@EnableScheduling
public class PmpuApplication {
    public static void main(String[] args) {
        SpringApplication.run(PmpuApplication.class, args);
    }
}
