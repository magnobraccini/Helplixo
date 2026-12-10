package helplixo.web.chamado;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chamados no PostgreSQL (perfil "banco"). Tabelas: chamado (uma linha por chamado) e anotacao (o andamento).
 * O "balcão" é o mesmo da versão de memória: quem usa não sabe onde os dados estão.
 */
@Repository
@Profile("banco")
public class ChamadoRepositorioBanco implements ChamadoRepositorio {

    private static final String COLUNAS = "numero, n_semin, setor, contato, email, problema, descricao, observacao, tecnico, area, status, "
            + "urgencia, ocorrencia, nao_computavel, aberto_em, registrado_por, fechado_descricao, fechado_em, fechado_tecnico";

    private final JdbcClient sql;

    public ChamadoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Chamado> buscar(LocalDateTime de, LocalDateTime ate, StatusChamado status) {
        return comAndamento(sql.sql("select " + COLUNAS + " from chamado where aberto_em >= :de and aberto_em < :ate"
                        + " and (cast(:status as text) is null or status = :status) order by aberto_em desc")
                .param("de", de).param("ate", ate).param("status", status == null ? null : status.rotulo())
                .query(ChamadoRepositorioBanco::linha).list());
    }

    @Override
    public Optional<Chamado> porNumero(String numero) {
        return comAndamento(sql.sql("select " + COLUNAS + " from chamado where numero = :n").param("n", numero)
                .query(ChamadoRepositorioBanco::linha).list()).stream().findFirst();
    }

    @Override
    public List<Chamado> daMaquina(String nSemin) {
        return comAndamento(sql.sql("select " + COLUNAS + " from chamado where upper(n_semin) = upper(:m) order by aberto_em desc")
                .param("m", nSemin).query(ChamadoRepositorioBanco::linha).list());
    }

    @Override
    public String proximoNumero() {
        long maior = sql.sql("select coalesce(max(cast(numero as bigint)), 0) from chamado where numero ~ '^[0-9]+$'")
                .query(Long.class).single();
        return String.valueOf(maior + 1);
    }

    /**
     * A trava (advisory lock) faz dois registros ao mesmo tempo esperarem um pelo outro: o segundo só calcula o
     * número depois que o primeiro gravou. A trava se solta sozinha no fim da transação.
     */
    @Override
    @Transactional
    public Chamado adicionar(Function<String, Chamado> criarComNumero) {
        sql.sql("select pg_advisory_xact_lock(4201)").query().singleRow();
        Chamado novo = criarComNumero.apply(proximoNumero());
        salvar(novo);
        return novo;
    }

    /** Trava só este chamado (chave 4202 + número) até o fim da transação; os outros chamados seguem livres. */
    @Override
    @Transactional
    public <T> T comTrava(String numero, Supplier<T> acao) {
        sql.sql("select pg_advisory_xact_lock(4202, hashtext(:n))").param("n", numero).query().singleRow();
        return acao.get();
    }

    /** Grava a linha do chamado (nova ou trocada) e reescreve o andamento dele. */
    @Override
    @Transactional
    public void salvar(Chamado c) {
        Chamado.Fechamento f = c.fechamento();
        sql.sql("insert into chamado (" + COLUNAS + ") values (:numero, :nSemin, :setor, :contato, :email, :problema, :descricao, "
                        + ":observacao, :tecnico, :area, :status, :urgencia, :ocorrencia, :naoComputavel, :abertoEm, :registradoPor, "
                        + ":fDescricao, :fEm, :fTecnico) on conflict (numero) do update set n_semin = excluded.n_semin, setor = excluded.setor, "
                        + "contato = excluded.contato, email = excluded.email, problema = excluded.problema, descricao = excluded.descricao, "
                        + "observacao = excluded.observacao, tecnico = excluded.tecnico, area = excluded.area, status = excluded.status, "
                        + "urgencia = excluded.urgencia, ocorrencia = excluded.ocorrencia, nao_computavel = excluded.nao_computavel, "
                        + "aberto_em = excluded.aberto_em, registrado_por = excluded.registrado_por, fechado_descricao = excluded.fechado_descricao, "
                        + "fechado_em = excluded.fechado_em, fechado_tecnico = excluded.fechado_tecnico")
                .param("numero", c.numero()).param("nSemin", c.semMaquina() ? null : c.nSemin()).param("setor", c.setor())
                .param("contato", c.contato()).param("email", c.email()).param("problema", c.problema()).param("descricao", c.descricao())
                .param("observacao", c.observacao()).param("tecnico", c.tecnico()).param("area", c.area()).param("status", c.status().rotulo())
                .param("urgencia", c.urgencia()).param("ocorrencia", c.ocorrencia()).param("naoComputavel", c.naoComputavel())
                .param("abertoEm", c.abertoEm()).param("registradoPor", c.registradoPor())
                .param("fDescricao", f == null ? null : f.descricao()).param("fEm", f == null ? null : f.em())
                .param("fTecnico", f == null ? null : f.tecnico())
                .update();
        sql.sql("delete from anotacao where numero = :n").param("n", c.numero()).update();
        for (Chamado.Anotacao a : c.andamento()) {
            sql.sql("insert into anotacao (numero, texto, em, tecnico) values (:n, :texto, :em, :tecnico)")
                    .param("n", c.numero()).param("texto", a.texto()).param("em", a.em()).param("tecnico", a.tecnico()).update();
        }
    }

    // ---------- leitura ----------

    /** A linha sem o andamento (ele vem numa segunda consulta, de uma vez para todos). */
    private static Chamado linha(ResultSet r, int i) throws SQLException {
        String fDescricao = r.getString("fechado_descricao");
        Chamado.Fechamento f = fDescricao == null ? null
                : new Chamado.Fechamento(fDescricao, r.getObject("fechado_em", LocalDateTime.class), r.getString("fechado_tecnico"));
        String nSemin = r.getString("n_semin");
        return new Chamado(r.getString("numero"), nSemin == null ? "" : nSemin, r.getString("setor"), r.getString("contato"),
                r.getString("email"), r.getString("problema"), r.getString("descricao"), r.getString("observacao"), r.getString("tecnico"),
                r.getString("area"), StatusChamado.de(r.getString("status")), r.getString("urgencia"), r.getString("ocorrencia"),
                r.getBoolean("nao_computavel"), r.getObject("aberto_em", LocalDateTime.class), List.of(), f, r.getString("registrado_por"));
    }

    /** Busca o andamento de todos os chamados da lista numa consulta só (em vez de uma por chamado). */
    private List<Chamado> comAndamento(List<Chamado> chamados) {
        if (chamados.isEmpty()) return chamados;
        Map<String, List<Chamado.Anotacao>> porNumero = new HashMap<>();
        // ordem de gravação (id), igual à lista: uma anotação "Fechado antes por..." pode ter data mais antiga que a anterior
        sql.sql("select numero, texto, em, tecnico from anotacao where numero in (:numeros) order by id")
                .param("numeros", chamados.stream().map(Chamado::numero).toList())
                .query(r -> {
                    porNumero.computeIfAbsent(r.getString("numero"), k -> new ArrayList<>())
                            .add(new Chamado.Anotacao(r.getString("texto"), r.getObject("em", LocalDateTime.class), r.getString("tecnico")));
                });
        return chamados.stream()
                .map(c -> new Chamado(c.numero(), c.nSemin(), c.setor(), c.contato(), c.email(), c.problema(), c.descricao(), c.observacao(),
                        c.tecnico(), c.area(), c.status(), c.urgencia(), c.ocorrencia(), c.naoComputavel(), c.abertoEm(),
                        porNumero.getOrDefault(c.numero(), List.of()), c.fechamento(), c.registradoPor()))
                .toList();
    }
}
