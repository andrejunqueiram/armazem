package br.com.armazem.dominio;

import java.math.BigDecimal;
import java.util.Locale;
import com.fasterxml.jackson.annotation.JsonCreator;

public enum Tipo {
    SECO(600), LIQUIDO(500), REFRIGERADO(400);

    private final BigDecimal capacidade;

    Tipo(int capacidade) {
        this.capacidade = BigDecimal.valueOf(capacidade);
    }

    public BigDecimal capacidade() {
        return capacidade;
    }

    @JsonCreator
    public static Tipo ler(String texto) {
        String nome = texto.strip().toUpperCase(Locale.ROOT);
        if (nome.endsWith("S")) {
            nome = nome.substring(0, nome.length() - 1);
        }
        try {
            return valueOf(nome);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo aceito: SECO, LIQUIDO ou REFRIGERADO.");
        }
    }
}
