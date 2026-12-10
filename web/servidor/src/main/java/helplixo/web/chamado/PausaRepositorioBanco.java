package helplixo.web.chamado;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Pausas no PostgreSQL (perfil "banco"). O índice pausa_aberta_unica garante uma só aberta por chamado. */
@Repository
@Profile("banco")
public class PausaRepositorioBanco implements PausaRepositorio {

    private static final String COLUNAS = "numero, inicio, fim, motivo, quem, quem_retomou";

    private final JdbcClient sql;

    public PausaRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    private static Pausa pausa(ResultSet r, int i) throws SQLException {
        Timestamp fim = r.getTimestamp("fim");
        return new Pausa(r.getString("numero"), r.getTimestamp("inicio").toLocalDateTime(), fim == null ? null : fim.toLocalDateTime(),
                r.getString("motivo"), r.getString("quem"), r.getString("quem_retomou"));
    }

    @Override
    public List<Pausa> todas() {
        return sql.sql("select " + COLUNAS + " from pausa_chamado order by numero, inicio").query(PausaRepositorioBanco::pausa).list();
    }

    @Override
    public List<Pausa> doChamado(String numero) {
        return sql.sql("select " + COLUNAS + " from pausa_chamado where numero = :n order by inicio").param("n", numero)
                .query(PausaRepositorioBanco::pausa).list();
    }

    @Override
    public void abrir(Pausa p) {
        sql.sql("insert into pausa_chamado (numero, inicio, motivo, quem) values (:n, :i, :m, :q)")
                .param("n", p.numero()).param("i", p.inicio()).param("m", p.motivo()).param("q", p.quem()).update();
    }

    @Override
    public void fechar(String numero, LocalDateTime fim, String quemRetomou) {
        sql.sql("update pausa_chamado set fim = :f, quem_retomou = :q where numero = :n and fim is null")
                .param("f", fim).param("q", quemRetomou).param("n", numero).update();
    }
}
