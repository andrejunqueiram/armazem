package br.com.armazem.servico;

import br.com.armazem.api.Pedidos.*;
import br.com.armazem.dominio.Estoque.*;
import br.com.armazem.dominio.Tipo;
import br.com.armazem.persistencia.EstoqueRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EstoqueService {
    private final EstoqueRepository repo;
    private final Clock relogio;

    public EstoqueService(EstoqueRepository repo, Clock relogio) {
        this.repo = repo;
        this.relogio = relogio;
    }

    @Transactional
    public Ingrediente entrar(Entrada pedido) {
        if (!repo.bloquear(pedido.compartimentoId())) {
            throw new NoSuchElementException("Compartimento inexistente.");
        }
        var agora = relogio.instant();
        var hoje = LocalDate.ofInstant(agora, relogio.getZone());
        var local = repo.ocupacao(pedido.compartimentoId());
        String erro = local.impedimento(pedido.tipo(), pedido.quantidade(), hoje);
        if (erro != null) {
            throw new IllegalArgumentException(erro);
        }
        var item = repo.inserir(pedido.nome().strip(), pedido.tipo(), pedido.quantidade(), local.id());
        if (item.tipo() == Tipo.SECO) {
            repo.marcarSeco(local.id(), hoje);
        }
        repo.registrar(item, agora, "ENTRADA", pedido.quantidade(), pedido.responsavel().strip());
        return item;
    }

    @Transactional
    public Ingrediente sair(long id, Saida pedido) {
        // O compartimento de um lote é fixo. Releia o saldo após obter o bloqueio.
        int local = buscar(id).compartimentoId();
        repo.bloquear(local);
        var item = buscar(id);
        if (pedido.quantidade().compareTo(item.quantidade()) > 0) {
            throw new IllegalArgumentException("Quantidade de saída superior ao saldo do ingrediente.");
        }
        var agora = relogio.instant();
        repo.retirar(id, pedido.quantidade());
        if (item.tipo() == Tipo.SECO) {
            repo.marcarSeco(local, LocalDate.ofInstant(agora, relogio.getZone()));
        }
        repo.registrar(item, agora, "SAIDA", pedido.quantidade(), pedido.responsavel().strip());
        return buscar(id);
    }

    public Ingrediente buscar(long id) {
        return repo.buscar(id).orElseThrow(() -> new NoSuchElementException("Ingrediente inexistente."));
    }

    public List<Ingrediente> ingredientes() {
        return repo.ingredientes();
    }

    public List<Volume> volumes() {
        var totais = new EnumMap<Tipo, BigDecimal>(Tipo.class);
        repo.volumes().forEach(v -> totais.put(v.type(), v.totalQuantity()));
        return Arrays.stream(Tipo.values())
                .map(t -> new Volume(t, totais.getOrDefault(t, BigDecimal.ZERO.setScale(3)))).toList();
    }

    public List<Compartimento> disponiveis(Tipo tipo, BigDecimal quantidade) {
        if (quantidade.signum() <= 0 || quantidade.scale() > 3) {
            throw new IllegalArgumentException("Informe uma quantidade positiva com até três casas decimais.");
        }
        var hoje = LocalDate.now(relogio);
        return repo.compartimentos().stream().filter(c -> c.impedimento(tipo, quantidade, hoje) == null).toList();
    }

    public List<Compartimento> paraVenda(Tipo tipo) {
        return repo.compartimentos().stream().filter(c -> c.tipo() == tipo && c.ocupado().signum() > 0).toList();
    }

    public List<EstadoCompartimento> compartimentos() {
        var hoje = LocalDate.now(relogio);
        return repo.compartimentos().stream()
                .map(c -> new EstadoCompartimento(c.id(), c.nome(), c.tipo(), c.ocupado(),
                        c.tipo() == null && hoje.equals(c.ultimoDiaSeco())))
                .toList();
    }

    public List<Movimento> historico(String sortBy, String order) {
        if (!Set.of("date", "compartimento").contains(sortBy) || !Set.of("asc", "desc").contains(order)) {
            throw new IllegalArgumentException("Use sortBy=date ou compartimento e order=asc ou desc.");
        }
        return repo.historico(sortBy.equals("date"), order.equals("asc"));
    }
}
