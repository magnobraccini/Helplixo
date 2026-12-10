package helplixo.web.estoque;

import helplixo.web.estoque.Estoque.Deposito;
import helplixo.web.estoque.Estoque.Entrada;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.Estoque.Movimento;
import helplixo.web.estoque.Estoque.Saldo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Estoque no PostgreSQL (perfil "banco"), tabelas estoque_* da migração V10. */
@Repository
@Profile("banco")
public class EstoqueRepositorioBanco implements EstoqueRepositorio {

    /** Número fixo que identifica a trava do estoque no PostgreSQL (a do chamado é 4202). */
    static final int TRAVA_DO_ESTOQUE = 4203;

    private static final String COLUNAS_MOVIMENTO = "id, quando, tipo, codigo, deposito, quantidade, valor_unitario, entrada_id, outro_deposito, "
            + "chamado, n_semin, estorno_de, motivo, quem, cargo";

    private final JdbcClient sql;

    public EstoqueRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Item> itens() {
        Map<String, List<String>> compativeis = new LinkedHashMap<>();
        sql.sql("select codigo, modelo from estoque_compativel order by codigo, modelo").query((r, i) -> {
            compativeis.computeIfAbsent(r.getString("codigo"), k -> new ArrayList<>()).add(r.getString("modelo"));
            return null;
        }).list();
        return sql.sql("select codigo, nome, categoria, unidade, ativo, criado_em, criado_por from estoque_item order by lower(nome)")
                .query((r, i) -> item(r, compativeis.getOrDefault(r.getString("codigo"), List.of()))).list();
    }

    @Override
    public Optional<Item> item(String codigo) {
        List<String> compativeis = sql.sql("select modelo from estoque_compativel where codigo = :c order by modelo")
                .param("c", codigo).query(String.class).list();
        return sql.sql("select codigo, nome, categoria, unidade, ativo, criado_em, criado_por from estoque_item where codigo = :c")
                .param("c", codigo).query((r, i) -> item(r, compativeis)).optional();
    }

    private static Item item(ResultSet r, List<String> compativeis) throws SQLException {
        return new Item(r.getString("codigo"), r.getString("nome"), r.getString("categoria"), r.getString("unidade"), compativeis,
                r.getBoolean("ativo"), r.getObject("criado_em", LocalDateTime.class), r.getString("criado_por"));
    }

    @Override
    @Transactional
    public void salvar(Item i) {
        sql.sql("insert into estoque_item (codigo, nome, categoria, unidade, ativo, criado_em, criado_por) values (:c, :n, :cat, :u, :a, :em, :por) "
                        + "on conflict (codigo) do update set nome = excluded.nome, categoria = excluded.categoria, unidade = excluded.unidade, "
                        + "ativo = excluded.ativo")
                .param("c", i.codigo()).param("n", i.nome()).param("cat", i.categoria()).param("u", i.unidade()).param("a", i.ativo())
                .param("em", i.criadoEm()).param("por", i.criadoPor()).update();
        sql.sql("delete from estoque_compativel where codigo = :c").param("c", i.codigo()).update();
        for (String modelo : i.compativeis()) {
            sql.sql("insert into estoque_compativel (codigo, modelo) values (:c, :m)").param("c", i.codigo()).param("m", modelo).update();
        }
    }

    @Override
    public List<Deposito> depositos() {
        return sql.sql("select nome, setor, ativo from estoque_deposito order by nome")
                .query((r, i) -> new Deposito(r.getString("nome"), r.getString("setor"), r.getBoolean("ativo"))).list();
    }

    @Override
    public List<Saldo> saldos() {
        return sql.sql("select codigo, deposito, quantidade, minimo, custo_medio from estoque_saldo").query((r, i) -> saldo(r)).list();
    }

    @Override
    public Optional<Saldo> saldo(String codigo, String deposito) {
        return sql.sql("select codigo, deposito, quantidade, minimo, custo_medio from estoque_saldo where codigo = :c and deposito = :d")
                .param("c", codigo).param("d", deposito).query((r, i) -> saldo(r)).optional();
    }

    private static Saldo saldo(ResultSet r) throws SQLException {
        return new Saldo(r.getString("codigo"), r.getString("deposito"), r.getInt("quantidade"), r.getInt("minimo"), r.getBigDecimal("custo_medio"));
    }

    @Override
    public void salvarMinimo(Saldo s) {
        sql.sql("insert into estoque_saldo (codigo, deposito, minimo) values (:c, :d, :m) on conflict (codigo, deposito) do update set minimo = excluded.minimo")
                .param("c", s.codigo()).param("d", s.deposito()).param("m", s.minimo()).update();
    }

    @Override
    public long guardar(Entrada e) {
        return sql.sql("insert into estoque_entrada (dia, origem, fornecedor, nota_fiscal, processo, contrato, quem, registrada_em) "
                        + "values (:dia, :o, :f, :nf, :p, :c, :q, :em) returning id")
                .param("dia", e.dia()).param("o", e.origem()).param("f", e.fornecedor()).param("nf", e.notaFiscal()).param("p", e.processo())
                .param("c", e.contrato()).param("q", e.quem()).param("em", e.registradaEm())
                .query(Long.class).single();
    }

    @Override
    public Optional<Entrada> entrada(long id) {
        return sql.sql("select id, dia, origem, fornecedor, nota_fiscal, processo, contrato, quem, registrada_em from estoque_entrada where id = :id")
                .param("id", id)
                .query((r, i) -> new Entrada(r.getLong("id"), r.getObject("dia", java.time.LocalDate.class), r.getString("origem"),
                        r.getString("fornecedor"), r.getString("nota_fiscal"), r.getString("processo"), r.getString("contrato"), r.getString("quem"),
                        r.getObject("registrada_em", LocalDateTime.class)))
                .optional();
    }

    @Override
    @Transactional
    public Movimento registrar(Movimento m, Saldo s) {
        long id = sql.sql("insert into estoque_movimento (quando, tipo, codigo, deposito, quantidade, valor_unitario, entrada_id, outro_deposito, "
                        + "chamado, n_semin, estorno_de, motivo, quem, cargo) values (:quando, :tipo, :codigo, :deposito, :qtd, :valor, :entrada, "
                        + ":outro, :chamado, :nSemin, :estornoDe, :motivo, :quem, :cargo) returning id")
                .param("quando", m.quando()).param("tipo", m.tipo()).param("codigo", m.codigo()).param("deposito", m.deposito())
                .param("qtd", m.quantidade()).param("valor", m.valorUnitario()).param("entrada", m.entradaId())
                .param("outro", m.outroDeposito()).param("chamado", m.chamado()).param("nSemin", m.nSemin()).param("estornoDe", m.estornoDe())
                .param("motivo", m.motivo()).param("quem", m.quem()).param("cargo", m.cargo())
                .query(Long.class).single();
        sql.sql("insert into estoque_saldo (codigo, deposito, quantidade, minimo, custo_medio) values (:c, :d, :q, :m, :cm) "
                        + "on conflict (codigo, deposito) do update set quantidade = excluded.quantidade, custo_medio = excluded.custo_medio")
                .param("c", s.codigo()).param("d", s.deposito()).param("q", s.quantidade()).param("m", s.minimo()).param("cm", s.custoMedio())
                .update();
        return new Movimento(id, m.quando(), m.tipo(), m.codigo(), m.deposito(), m.quantidade(), m.valorUnitario(), m.entradaId(),
                m.outroDeposito(), m.chamado(), m.nSemin(), m.estornoDe(), m.motivo(), m.quem(), m.cargo());
    }

    @Override
    public Optional<Movimento> movimento(long id) {
        return sql.sql("select " + COLUNAS_MOVIMENTO + " from estoque_movimento where id = :id").param("id", id)
                .query((r, i) -> movimento(r)).optional();
    }

    @Override
    public Optional<Movimento> estornoDe(long id) {
        return sql.sql("select " + COLUNAS_MOVIMENTO + " from estoque_movimento where estorno_de = :id").param("id", id)
                .query((r, i) -> movimento(r)).optional();
    }

    @Override
    public List<Movimento> movimentosDoItem(String codigo, int limite) {
        return sql.sql("select " + COLUNAS_MOVIMENTO + " from estoque_movimento where codigo = :c order by id desc limit :l")
                .param("c", codigo).param("l", limite).query((r, i) -> movimento(r)).list();
    }

    @Override
    public List<Movimento> movimentos(LocalDateTime de, LocalDateTime ate) {
        return sql.sql("select " + COLUNAS_MOVIMENTO + " from estoque_movimento where quando >= :de and quando < :ate order by quando desc, id desc")
                .param("de", de).param("ate", ate).query((r, i) -> movimento(r)).list();
    }

    @Override
    public List<Movimento> entradasComValor(String codigo) {
        return sql.sql("select " + COLUNAS_MOVIMENTO + " from estoque_movimento where codigo = :c and valor_unitario is not null "
                        + "and quantidade > 0 and tipo in ('Entrada', 'Saldo inicial') order by id desc")
                .param("c", codigo).query((r, i) -> movimento(r)).list();
    }

    private static Movimento movimento(ResultSet r) throws SQLException {
        long entrada = r.getLong("entrada_id");
        Long entradaId = r.wasNull() ? null : entrada;
        long estorno = r.getLong("estorno_de");
        Long estornoDe = r.wasNull() ? null : estorno;
        return new Movimento(r.getLong("id"), r.getObject("quando", LocalDateTime.class), r.getString("tipo"), r.getString("codigo"),
                r.getString("deposito"), r.getInt("quantidade"), r.getBigDecimal("valor_unitario"), entradaId, r.getString("outro_deposito"),
                r.getString("chamado"), r.getString("n_semin"), estornoDe, r.getString("motivo"), r.getString("quem"), r.getString("cargo"));
    }

    @Override
    public <T> T comTrava(Supplier<T> acao) {
        sql.sql("select count(*) from (select pg_advisory_xact_lock(" + TRAVA_DO_ESTOQUE + ", 0)) t").query(Long.class).single();
        return acao.get();
    }
}
