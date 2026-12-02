package br.com.armazem.persistencia;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import br.com.armazem.dominio.Estoque.*;
import br.com.armazem.dominio.Tipo;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EstoqueRepository {
    private final JdbcClient db;

    public EstoqueRepository(JdbcClient db) {
        this.db = db;
    }

    private static final String OCUPACAO = """
        select c.id, c.nome, c.ultimo_dia_seco, max(i.tipo) tipo, coalesce(sum(i.quantidade),0) ocupado
        from compartimento c left join ingrediente i on i.compartimento_id=c.id and i.quantidade>0
        """;
    private static final String AGRUPAR = " group by c.id, c.nome, c.ultimo_dia_seco order by c.id";

    public List<Compartimento> compartimentos() {
        return db.sql(OCUPACAO + AGRUPAR).query(Compartimento.class).list();
    }

    public Compartimento ocupacao(int id) {
        return db.sql(OCUPACAO + " where c.id=?" + AGRUPAR).param(id).query(Compartimento.class).single();
    }

    public boolean bloquear(int id) {
        return db.sql("select id from compartimento where id=? for update").param(id)
                .query(Integer.class).optional().isPresent();
    }

    public void marcarSeco(int id, LocalDate dia) {
        db.sql("update compartimento set ultimo_dia_seco=? where id=?").params(dia, id).update();
    }

    public Ingrediente inserir(String nome, Tipo tipo, BigDecimal quantidade, int compartimentoId) {
        long id = db.sql("select next value for ingrediente_seq").query(Long.class).single();
        db.sql("insert into ingrediente (id,nome,tipo,quantidade,compartimento_id) values (?,?,?,?,?)")
                .params(id, nome, tipo.name(), quantidade, compartimentoId).update();
        return new Ingrediente(id, nome, tipo, quantidade, compartimentoId);
    }

    public Optional<Ingrediente> buscar(long id) {
        return db.sql("select * from ingrediente where id=?").param(id).query(Ingrediente.class).optional();
    }

    public List<Ingrediente> ingredientes() {
        return db.sql("select * from ingrediente order by id").query(Ingrediente.class).list();
    }

    public void retirar(long id, BigDecimal quantidade) {
        db.sql("update ingrediente set quantidade=quantidade-? where id=?").params(quantidade, id).update();
    }

    public void registrar(Ingrediente item, Instant data, String operacao, BigDecimal quantidade, String responsavel) {
        db.sql("""
            insert into movimento (data,operacao,ingrediente_id,compartimento_id,tipo,quantidade,responsavel)
            values (?,?,?,?,?,?,?)
            """).params(data, operacao, item.id(), item.compartimentoId(), item.tipo().name(),
                        quantidade, responsavel).update();
    }

    public List<Volume> volumes() {
        return db.sql("select tipo as type, sum(quantidade) as total_quantity from ingrediente group by tipo")
                .query(Volume.class).list();
    }

    public List<Movimento> historico(boolean porData, boolean crescente) {
        String direcao = crescente ? " asc" : " desc";
        String primeiro = porData ? "data" : "compartimento_id";
        String segundo = porData ? "compartimento_id" : "data";
        String ordem = primeiro + direcao + ", " + segundo + direcao + ", id" + direcao;
        return db.sql("select * from movimento order by " + ordem).query(Movimento.class).list();
    }
}
