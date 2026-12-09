package helplixo.web.chamado;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Resultados do prazo no PostgreSQL (perfil "banco"), tabela prazo_resultado. */
@Repository
@Profile("banco")
public class ResultadoPrazoRepositorioBanco implements ResultadoPrazoRepositorio {

    private final JdbcClient sql;

    public ResultadoPrazoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<ResultadoPrazo> todos() {
        return sql.sql("select numero, urgencia, prazo_minutos, usados_minutos, no_prazo, fechado_em from prazo_resultado order by fechado_em")
                .query((r, i) -> new ResultadoPrazo(r.getString("numero"), r.getString("urgencia"), r.getInt("prazo_minutos"),
                        r.getLong("usados_minutos"), r.getBoolean("no_prazo"), r.getTimestamp("fechado_em").toLocalDateTime()))
                .list();
    }

    @Override
    public void gravar(ResultadoPrazo p) {
        sql.sql("""
                insert into prazo_resultado (numero, urgencia, prazo_minutos, usados_minutos, no_prazo, fechado_em)
                values (:n, :u, :p, :usados, :ok, :f)
                on conflict (numero) do update set urgencia = excluded.urgencia, prazo_minutos = excluded.prazo_minutos,
                  usados_minutos = excluded.usados_minutos, no_prazo = excluded.no_prazo, fechado_em = excluded.fechado_em
                """)
                .param("n", p.numero()).param("u", p.urgencia()).param("p", p.prazoMinutos()).param("usados", p.usadosMinutos())
                .param("ok", p.noPrazo()).param("f", p.fechadoEm()).update();
    }

    @Override
    public void apagar(String numero) {
        sql.sql("delete from prazo_resultado where numero = :n").param("n", numero).update();
    }
}
