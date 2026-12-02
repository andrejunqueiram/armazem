package br.com.armazem;

import br.com.armazem.api.Pedidos.Entrada;
import br.com.armazem.dominio.Tipo;
import br.com.armazem.servico.EstoqueService;
import java.math.BigDecimal;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class EstoqueTest {
    @Autowired MockMvc api;
    @Autowired JdbcClient db;
    @Autowired EstoqueService estoque;
    @MockitoBean Clock relogio;
    AtomicReference<Instant> tempo = new AtomicReference<>(Instant.parse("2026-11-24T12:00:00Z"));

    @BeforeEach
    void preparar() {
        tempo.set(Instant.parse("2026-11-24T12:00:00Z"));
        db.sql("delete from movimento").update();
        db.sql("delete from ingrediente").update();
        db.sql("update compartimento set ultimo_dia_seco=null").update();
        when(relogio.instant()).thenAnswer(call -> tempo.get());
        when(relogio.getZone()).thenReturn(ZoneId.of("America/Sao_Paulo"));
    }

    @Test
    void entradaSaidaEConsultas() throws Exception {
        String corpo = """
            {"nome":"Farinha","tipo":"SECOS","quantidade":600,"compartimentoId":1,"responsavel":"Pedro"}
            """;
        var resposta = api.perform(post("/ingredientes").contentType("application/json").content(corpo))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String uri = resposta.getHeader("Location");
        api.perform(get(uri)).andExpect(jsonPath("$.quantidade").value(600));
        api.perform(get("/ingredientes")).andExpect(jsonPath("$.length()").value(1));
        api.perform(post("/ingredientes").contentType("application/json").content(corpo))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Capacidade insuficiente em C1."));
        api.perform(get("/compartimentos/disponiveis?tipo=SECO&quantidade=1"))
                .andExpect(jsonPath("$.length()").value(4));
        api.perform(get("/compartimentos/disponiveis-para-venda?tipo=SECO"))
                .andExpect(jsonPath("$[0].nome").value("C1"));
        api.perform(post(uri + "/saidas").contentType("application/json")
                        .content("{\"quantidade\":601,\"responsavel\":\"Ana\"}")).andExpect(status().isBadRequest());
        api.perform(post(uri + "/saidas").contentType("application/json")
                        .content("{\"quantidade\":100.125,\"responsavel\":\"Ana\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantidade").value(499.875));
        api.perform(get("/ingredientes/volume")).andExpect(jsonPath("$[0].type").value("SECO"))
                .andExpect(jsonPath("$[0].totalQuantity").value(499.875));
        api.perform(get("/historico?sortBy=date&order=desc")).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].operacao").value("SAIDA")).andExpect(jsonPath("$[0].responsavel").value("Ana"));
    }

    @Test
    void secosQuePassaramANoiteBloqueiamTrocaNoDiaDaRetirada() throws Exception {
        var item = estoque.entrar(pedido("1"));
        tempo.set(Instant.parse("2026-11-26T02:59:59Z")); // 23h59 do dia 25 em São Paulo
        api.perform(post("/ingredientes/" + item.id() + "/saidas").contentType("application/json")
                .content("{\"quantidade\":1,\"responsavel\":\"Ana\"}")).andExpect(status().isOk());
        String consulta = "/compartimentos/disponiveis?tipo=LIQUIDO&quantidade=500";
        api.perform(get(consulta)).andExpect(jsonPath("$.length()").value(4));
        tempo.set(Instant.parse("2026-11-26T03:00:00Z"));
        api.perform(get(consulta)).andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void trocaDeTipoBloqueadaNaoAlteraEstoqueNemHistorico() throws Exception {
        var item = estoque.entrar(pedido("400"));
        api.perform(post("/ingredientes/" + item.id() + "/saidas").contentType("application/json")
                .content("{\"quantidade\":400,\"responsavel\":\"Ana\"}"))
                .andExpect(status().isOk());
        api.perform(post("/ingredientes").contentType("application/json").content("""
                {"nome":"Leite","tipo":"LIQUIDO","quantidade":1,"compartimentoId":1,"responsavel":"Ana"}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("armazenou secos hoje")));
        assertThat(estoque.buscar(item.id()).quantidade()).isEqualByComparingTo("0");
        assertThat(estoque.historico("date", "asc")).hasSize(2);
    }

    @Test
    void entradasSimultaneasRespeitamCapacidade() throws Exception {
        var inicio = new CountDownLatch(1);
        Callable<Boolean> tentar = () -> {
            inicio.await();
            try {
                estoque.entrar(pedido("400"));
                return true;
            } catch (IllegalArgumentException erro) {
                assertThat(erro).hasMessageContaining("Capacidade insuficiente");
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var primeira = pool.submit(tentar);
            var segunda = pool.submit(tentar);
            inicio.countDown();
            assertThat(primeira.get(10, TimeUnit.SECONDS)).isNotEqualTo(segunda.get(10, TimeUnit.SECONDS));
        }
        assertThat(estoque.historico("date", "asc")).hasSize(1);
    }

    @Test
    void retiradasSimultaneasNaoConsomemOMesmoSaldo() throws Exception {
        var item = estoque.entrar(pedido("400"));
        var inicio = new CountDownLatch(1);
        Callable<Boolean> tentar = () -> {
            inicio.await();
            try {
                estoque.sair(item.id(), new br.com.armazem.api.Pedidos.Saida(new BigDecimal("400"), "Ana"));
                return true;
            } catch (IllegalArgumentException erro) {
                assertThat(erro).hasMessageContaining("superior ao saldo");
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var primeira = pool.submit(tentar);
            var segunda = pool.submit(tentar);
            inicio.countDown();
            assertThat(primeira.get(10, TimeUnit.SECONDS)).isNotEqualTo(segunda.get(10, TimeUnit.SECONDS));
        }
        assertThat(estoque.buscar(item.id()).quantidade()).isEqualByComparingTo("0");
        assertThat(estoque.historico("date", "asc")).hasSize(2);
    }

    @Test
    void limitesPorTipoEMistura() {
        estoque.entrar(new Entrada("Leite", Tipo.LIQUIDO, new BigDecimal("500"), 2, "Ana"));
        estoque.entrar(new Entrada("Queijo", Tipo.REFRIGERADO, new BigDecimal("400"), 3, "Ana"));
        var excesso = new Entrada("Água", Tipo.LIQUIDO, new BigDecimal("0.001"), 2, "Pedro");
        var mistura = new Entrada("Sal", Tipo.SECO, BigDecimal.ONE, 3, "Pedro");
        assertThatThrownBy(() -> estoque.entrar(excesso)).hasMessageContaining("Capacidade insuficiente");
        assertThatThrownBy(() -> estoque.entrar(mistura)).hasMessageContaining("outro tipo");
        assertThat(estoque.historico("compartimento", "asc")).hasSize(2);
    }

    @Test
    void falhaAoGravarHistoricoDesfazEntrada() {
        db.sql("alter table movimento add constraint simular_falha check (quantidade <> 123)").update();
        try {
            assertThatThrownBy(() -> estoque.entrar(pedido("123")))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            assertThat(estoque.ingredientes()).isEmpty();
            assertThat(estoque.disponiveis(Tipo.LIQUIDO, BigDecimal.ONE)).hasSize(5);
        } finally {
            db.sql("alter table movimento drop constraint simular_falha").update();
        }
    }

    private Entrada pedido(String quantidade) {
        return new Entrada("Farinha", Tipo.SECO, new BigDecimal(quantidade), 1, "Pedro");
    }
}
