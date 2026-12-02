package br.com.armazem.dominio;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class Estoque {
    private Estoque() {}

    public record Ingrediente(long id, String nome, Tipo tipo, BigDecimal quantidade, int compartimentoId) {}
    public record Volume(Tipo type, BigDecimal totalQuantity) {}
    public record Movimento(long id, Instant data, String operacao, long ingredienteId, int compartimentoId,
                            Tipo tipo, BigDecimal quantidade, String responsavel) {}

    public record Compartimento(int id, String nome, LocalDate ultimoDiaSeco, Tipo tipo, BigDecimal ocupado) {
        public String impedimento(Tipo solicitado, BigDecimal quantidade, LocalDate hoje) {
            if (tipo != null && tipo != solicitado) {
                return nome + " contém ingredientes de outro tipo.";
            }
            if (solicitado != Tipo.SECO && hoje.equals(ultimoDiaSeco)) {
                return nome + " armazenou secos hoje. A troca de tipo é permitida amanhã.";
            }
            if (ocupado.add(quantidade).compareTo(solicitado.capacidade()) > 0) {
                return "Capacidade insuficiente em " + nome + ".";
            }
            return null;
        }
    }

    /** Estado pronto para a tela, sem expor a data interna usada pela regra. */
    public record EstadoCompartimento(int id, String nome, Tipo tipo, BigDecimal ocupado,
                                     boolean restritoASecosHoje) {}
}
