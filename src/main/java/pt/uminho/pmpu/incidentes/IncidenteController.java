package pt.uminho.pmpu.incidentes;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.pmpu.avisos.GeradorAvisos;
import pt.uminho.pmpu.avisos.Previsao;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoEncerrar;
import pt.uminho.pmpu.incidentes.Mensagens.PedidoIncidente;

import java.util.List;
import java.util.Map;

/**
 * Interface de Gestão de Imprevistos ({O3.2.1.i}) usada pelo painel do técnico.
 * Recebe um IncidenteService, que é o {@link RbacProtectionProxy} (por ser @Primary).
 */
@RestController
@RequestMapping("/api/incidentes")
public class IncidenteController {

    private final IncidenteService servico;
    private final IncidenteRepository repositorio;
    private final GeradorAvisos gerador;

    public IncidenteController(IncidenteService servico, IncidenteRepository repositorio, GeradorAvisos gerador) {
        this.servico = servico;
        this.repositorio = repositorio;
        this.gerador = gerador;
    }

    @PostMapping
    public ResponseEntity<Incidente> registar(@RequestBody PedidoIncidente pedido) {
        return ResponseEntity.status(HttpStatus.CREATED).body(servico.registar(pedido));
    }

    /**
     * Pré-visualização: o que cada paragem vai mostrar se o imprevisto for registado. Não grava nada
     * nem verifica permissões (só leitura); usa o mesmo cálculo que a rota R2.
     */
    @PostMapping("/previsao")
    public Previsao previsao(@RequestBody PedidoIncidente pedido) {
        return gerador.prever(gerador.ocorrencia(pedido));
    }

    @PostMapping("/{id}/encerrar")
    public Incidente encerrar(@PathVariable String id, @RequestBody PedidoEncerrar pedido) {
        return servico.encerrar(id, pedido.tecnico());
    }

    @GetMapping("/ativos")
    public List<Incidente> ativos() {
        return repositorio.findByAtivoTrueOrderByCriadoEmAsc();
    }

    @ExceptionHandler(AcessoNegadoException.class)
    public ResponseEntity<Map<String, String>> acessoNegado(AcessoNegadoException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("erro", "ACESSO_NEGADO", "mensagem", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> pedidoInvalido(IllegalArgumentException e) {
        return ResponseEntity.badRequest()
                .body(Map.of("erro", "PEDIDO_INVALIDO", "mensagem", e.getMessage()));
    }
}
