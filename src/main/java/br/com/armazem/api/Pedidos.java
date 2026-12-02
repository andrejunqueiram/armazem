package br.com.armazem.api;

import br.com.armazem.dominio.Tipo;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public final class Pedidos {
    private Pedidos() {}

    public record Entrada(@NotBlank @Size(max=150) String nome, @NotNull Tipo tipo,
                          @NotNull @Positive @Digits(integer=6, fraction=3) BigDecimal quantidade,
                          @NotNull @Positive Integer compartimentoId,
                          @NotBlank @Size(max=120) String responsavel) {}

    public record Saida(@NotNull @Positive @Digits(integer=6, fraction=3) BigDecimal quantidade,
                        @NotBlank @Size(max=120) String responsavel) {}
}
