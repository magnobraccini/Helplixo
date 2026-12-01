package helplixo.web.inventario;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Máquinas no PostgreSQL (perfil "banco"). A máquina se espalha em 3 tabelas: maquina (os dados e a compra/baixa),
 * software (comerciais e sistemas PMSL) e conserto. Movimentações e histórico têm tabelas próprias.
 */
@Repository
@Profile("banco")
public class MaquinaRepositorioBanco implements MaquinaRepositorio {

    private static final String COLUNAS = "n_semin, patrimonio, tipo, modelo, serie, processador, memoria, armazenamento, sistema, ip, mac, "
            + "local, usuario, situacao, observacao, fornecedor, nota_fiscal, data_compra, valor, processo_compra, garantia_ate, "
            + "baixa_motivo, baixa_observacao, baixa_dia, baixa_quem";

    private final JdbcClient sql;

    public MaquinaRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Maquina> todas() {
        return completas(sql.sql("select " + COLUNAS + " from maquina order by n_semin").query(MaquinaRepositorioBanco::linha).list());
    }

    @Override
    public Optional<Maquina> porNSemin(String nSemin) {
        return completas(sql.sql("select " + COLUNAS + " from maquina where n_semin = upper(trim(:n))").param("n", nSemin)
                .query(MaquinaRepositorioBanco::linha).list()).stream().findFirst();
    }

    @Override
    public Optional<Maquina> porPatrimonio(String patrimonio) {
        return completas(sql.sql("select " + COLUNAS + " from maquina where upper(patrimonio) = upper(trim(:p))").param("p", patrimonio)
                .query(MaquinaRepositorioBanco::linha).list()).stream().findFirst();
    }

    /** Grava a linha da máquina (nova ou trocada) e reescreve os softwares e consertos dela. */
    @Override
    @Transactional
    public void salvar(Maquina m) {
        Maquina.Compra c = m.compra();
        Maquina.Baixa b = m.baixa();
        sql.sql("insert into maquina (" + COLUNAS + ") values (:nSemin, :patrimonio, :tipo, :modelo, :serie, :processador, :memoria, "
                        + ":armazenamento, :sistema, :ip, :mac, :local, :usuario, :situacao, :observacao, :fornecedor, :notaFiscal, :dataCompra, "
                        + ":valor, :processoCompra, :garantiaAte, :baixaMotivo, :baixaObservacao, :baixaDia, :baixaQuem) "
                        + "on conflict (n_semin) do update set patrimonio = excluded.patrimonio, tipo = excluded.tipo, modelo = excluded.modelo, "
                        + "serie = excluded.serie, processador = excluded.processador, memoria = excluded.memoria, armazenamento = excluded.armazenamento, "
                        + "sistema = excluded.sistema, ip = excluded.ip, mac = excluded.mac, local = excluded.local, usuario = excluded.usuario, "
                        + "situacao = excluded.situacao, observacao = excluded.observacao, fornecedor = excluded.fornecedor, "
                        + "nota_fiscal = excluded.nota_fiscal, data_compra = excluded.data_compra, valor = excluded.valor, "
                        + "processo_compra = excluded.processo_compra, garantia_ate = excluded.garantia_ate, baixa_motivo = excluded.baixa_motivo, "
                        + "baixa_observacao = excluded.baixa_observacao, baixa_dia = excluded.baixa_dia, baixa_quem = excluded.baixa_quem")
                .param("nSemin", m.nSemin()).param("patrimonio", m.patrimonio()).param("tipo", m.tipo()).param("modelo", m.modelo())
                .param("serie", m.serie()).param("processador", m.processador()).param("memoria", m.memoria())
                .param("armazenamento", m.armazenamento()).param("sistema", m.sistema()).param("ip", m.ip()).param("mac", m.mac())
                .param("local", m.local()).param("usuario", m.usuario()).param("situacao", m.situacao()).param("observacao", m.observacao())
                .param("fornecedor", c == null ? null : c.fornecedor()).param("notaFiscal", c == null ? null : c.notaFiscal())
                .param("dataCompra", c == null ? null : c.data()).param("valor", c == null ? null : c.valor())
                .param("processoCompra", c == null ? null : c.processo()).param("garantiaAte", c == null ? null : c.garantiaAte())
                .param("baixaMotivo", b == null ? null : b.motivo()).param("baixaObservacao", b == null ? null : b.observacao())
                .param("baixaDia", b == null ? null : b.dia()).param("baixaQuem", b == null ? null : b.quem())
                .update();
        sql.sql("delete from software where n_semin = :n").param("n", m.nSemin()).update();
        for (Maquina.Software s : m.softwares()) {
            sql.sql("insert into software (n_semin, categoria, nome, licenca, tipo) values (:n, 'comercial', :nome, :licenca, :tipo)")
                    .param("n", m.nSemin()).param("nome", s.nome()).param("licenca", s.licenca()).param("tipo", s.tipo()).update();
        }
        for (Maquina.SistemaPmsl s : m.sistemasPmsl()) {
            sql.sql("insert into software (n_semin, categoria, nome, linguagem) values (:n, 'pmsl', :nome, :linguagem)")
                    .param("n", m.nSemin()).param("nome", s.nome()).param("linguagem", s.linguagem()).update();
        }
        sql.sql("delete from conserto where n_semin = :n").param("n", m.nSemin()).update();
        for (Maquina.Conserto k : m.consertos()) {
            sql.sql("insert into conserto (n_semin, data, defeito, solucao, onde, custo) values (:n, :data, :defeito, :solucao, :onde, :custo)")
                    .param("n", m.nSemin()).param("data", k.data()).param("defeito", k.defeito()).param("solucao", k.solucao())
                    .param("onde", k.onde()).param("custo", k.custo()).update();
        }
    }

    // ---------- movimentações e histórico ----------

    @Override
    public List<Movimentacao> movimentacoesEntre(LocalDateTime de, LocalDateTime ate) {
        return sql.sql("select * from movimentacao where quando >= :de and quando < :ate order by quando desc, id desc")
                .param("de", de).param("ate", ate).query(MaquinaRepositorioBanco::movimentacao).list();
    }

    @Override
    public void registrar(Movimentacao m) {
        sql.sql("insert into movimentacao (n_semin, de, para, motivo, quando, tecnico, chamado) values (:n, :de, :para, :motivo, :quando, :tecnico, :chamado)")
                .param("n", m.nSemin()).param("de", m.de()).param("para", m.para()).param("motivo", m.motivo()).param("quando", m.quando())
                .param("tecnico", m.tecnico()).param("chamado", m.chamado() == null || m.chamado().isBlank() ? null : m.chamado())
                .update();
    }

    @Override
    public void registrar(RegistroCadastro r) {
        sql.sql("insert into registro_cadastro (n_semin, quando, tipo, texto, quem) values (:n, :quando, :tipo, :texto, :quem)")
                .param("n", r.nSemin()).param("quando", r.quando()).param("tipo", r.tipo()).param("texto", r.texto()).param("quem", r.quem())
                .update();
    }

    @Override
    public List<Movimentacao> movimentacoesDe(String nSemin) {
        return sql.sql("select * from movimentacao where n_semin = upper(:n) order by id").param("n", nSemin)
                .query(MaquinaRepositorioBanco::movimentacao).list();
    }

    @Override
    public List<RegistroCadastro> registrosDe(String nSemin) {
        return sql.sql("select * from registro_cadastro where n_semin = upper(:n) order by id").param("n", nSemin)
                .query((r, i) -> new RegistroCadastro(r.getString("n_semin"), r.getObject("quando", LocalDateTime.class), r.getString("tipo"),
                        r.getString("texto"), r.getString("quem")))
                .list();
    }

    // ---------- leitura ----------

    private static Movimentacao movimentacao(ResultSet r, int i) throws SQLException {
        String chamado = r.getString("chamado");
        return new Movimentacao(r.getString("n_semin"), r.getString("de"), r.getString("para"), r.getString("motivo"),
                r.getObject("quando", LocalDateTime.class), r.getString("tecnico"), chamado == null ? "" : chamado);
    }

    /** Só a linha da tabela maquina; softwares e consertos chegam depois, em completas(). */
    private static Maquina linha(ResultSet r, int i) throws SQLException {
        LocalDate dataCompra = r.getObject("data_compra", LocalDate.class);
        String fornecedor = r.getString("fornecedor"), notaFiscal = r.getString("nota_fiscal"), valor = r.getString("valor"),
                processo = r.getString("processo_compra");
        LocalDate garantia = r.getObject("garantia_ate", LocalDate.class);
        boolean temCompra = fornecedor != null || notaFiscal != null || dataCompra != null || valor != null || processo != null || garantia != null;
        Maquina.Compra compra = temCompra ? new Maquina.Compra(fornecedor, notaFiscal, dataCompra, valor, processo, garantia) : null;
        String motivo = r.getString("baixa_motivo");
        Maquina.Baixa baixa = motivo == null ? null
                : new Maquina.Baixa(motivo, r.getString("baixa_observacao"), r.getObject("baixa_dia", LocalDate.class), r.getString("baixa_quem"));
        return new Maquina(r.getString("n_semin"), r.getString("patrimonio"), r.getString("tipo"), r.getString("modelo"), r.getString("serie"),
                r.getString("processador"), r.getString("memoria"), r.getString("armazenamento"), r.getString("sistema"), r.getString("ip"),
                r.getString("mac"), r.getString("local"), r.getString("usuario"), r.getString("situacao"), r.getString("observacao"),
                compra, List.of(), List.of(), List.of(), baixa);
    }

    /** Junta softwares e consertos às máquinas, com uma consulta para cada tabela (não uma por máquina). */
    private List<Maquina> completas(List<Maquina> maquinas) {
        if (maquinas.isEmpty()) return maquinas;
        List<String> codigos = maquinas.stream().map(Maquina::nSemin).toList();
        Map<String, List<Maquina.Software>> softwares = new HashMap<>();
        Map<String, List<Maquina.SistemaPmsl>> sistemas = new HashMap<>();
        Map<String, List<Maquina.Conserto>> consertos = new HashMap<>();
        sql.sql("select * from software where n_semin in (:c) order by id").param("c", codigos).query(r -> {
            String n = r.getString("n_semin");
            if ("pmsl".equals(r.getString("categoria"))) {
                sistemas.computeIfAbsent(n, k -> new ArrayList<>()).add(new Maquina.SistemaPmsl(r.getString("nome"), r.getString("linguagem")));
            } else {
                softwares.computeIfAbsent(n, k -> new ArrayList<>()).add(new Maquina.Software(r.getString("nome"), r.getString("licenca"), r.getString("tipo")));
            }
        });
        sql.sql("select * from conserto where n_semin in (:c) order by id").param("c", codigos).query(r -> {
            consertos.computeIfAbsent(r.getString("n_semin"), k -> new ArrayList<>())
                    .add(new Maquina.Conserto(r.getObject("data", LocalDate.class), r.getString("defeito"), r.getString("solucao"),
                            r.getString("onde"), r.getString("custo")));
        });
        return maquinas.stream()
                .map(m -> new Maquina(m.nSemin(), m.patrimonio(), m.tipo(), m.modelo(), m.serie(), m.processador(), m.memoria(), m.armazenamento(),
                        m.sistema(), m.ip(), m.mac(), m.local(), m.usuario(), m.situacao(), m.observacao(), m.compra(),
                        softwares.getOrDefault(m.nSemin(), List.of()), sistemas.getOrDefault(m.nSemin(), List.of()),
                        consertos.getOrDefault(m.nSemin(), List.of()), m.baixa()))
                .toList();
    }
}
