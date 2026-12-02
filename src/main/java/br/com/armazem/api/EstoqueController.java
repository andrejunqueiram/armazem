package br.com.armazem.api;

import br.com.armazem.api.Pedidos.*;
import br.com.armazem.dominio.Estoque.*;
import br.com.armazem.dominio.Tipo;
import br.com.armazem.servico.EstoqueService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class EstoqueController {
    private final EstoqueService estoque;

    public EstoqueController(EstoqueService estoque) {
        this.estoque = estoque;
    }

    @PostMapping("/ingredientes")
    public ResponseEntity<Ingrediente> entrar(@Valid @RequestBody Entrada pedido) {
        var item = estoque.entrar(pedido);
        return ResponseEntity.created(URI.create("/ingredientes/" + item.id())).body(item);
    }

    @GetMapping("/ingredientes")
    public List<Ingrediente> ingredientes() {
        return estoque.ingredientes();
    }

    @GetMapping("/ingredientes/{id}")
    public Ingrediente buscar(@PathVariable long id) {
        return estoque.buscar(id);
    }

    @PostMapping("/ingredientes/{id}/saidas")
    public Ingrediente sair(@PathVariable long id, @Valid @RequestBody Saida pedido) {
        return estoque.sair(id, pedido);
    }

    @GetMapping("/ingredientes/volume")
    public List<Volume> volumes() {
        return estoque.volumes();
    }

    @GetMapping("/compartimentos/disponiveis")
    public List<Compartimento> disponiveis(@RequestParam String tipo, @RequestParam BigDecimal quantidade) {
        return estoque.disponiveis(Tipo.ler(tipo), quantidade);
    }

    @GetMapping("/compartimentos/disponiveis-para-venda")
    public List<Compartimento> paraVenda(@RequestParam String tipo) {
        return estoque.paraVenda(Tipo.ler(tipo));
    }

    @GetMapping("/compartimentos")
    public List<EstadoCompartimento> compartimentos() {
        return estoque.compartimentos();
    }

    @GetMapping("/historico")
    public List<Movimento> historico(@RequestParam(defaultValue="date") String sortBy,
                                    @RequestParam(defaultValue="asc") String order) {
        return estoque.historico(sortBy, order);
    }
}
