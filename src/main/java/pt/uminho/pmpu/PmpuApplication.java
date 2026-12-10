package pt.uminho.pmpu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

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

    /** Relógio usado nos horários (hora de Portugal continental). Nos testes substitui-se por um relógio fixo. */
    @Bean
    public Clock relogio() {
        return Clock.system(ZoneId.of("Europe/Lisbon"));
    }
}
