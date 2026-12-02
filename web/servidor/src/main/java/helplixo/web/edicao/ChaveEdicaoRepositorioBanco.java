package helplixo.web.edicao;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Chaves de edição no banco (perfil "banco"): valem em todas as cópias do servidor e depois de reiniciar. */
@Repository
@Profile("banco")
public class ChaveEdicaoRepositorioBanco implements ChaveEdicaoRepositorio {

    private final JdbcClient sql;

    public ChaveEdicaoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public void guardar(String chave, Instant validaAte) {
        sql.sql("delete from chave_edicao where valida_ate < now() - interval '1 day'").update(); // as vencidas não se acumulam
        sql.sql("insert into chave_edicao (chave, valida_ate) values (:c, :v)").param("c", chave).param("v", Timestamp.from(validaAte)).update();
    }

    @Override
    public Optional<Instant> validaAte(String chave) {
        return sql.sql("select valida_ate from chave_edicao where chave = :c").param("c", chave)
                .query((r, i) -> r.getTimestamp("valida_ate").toInstant()).optional();
    }

    @Override
    public void remover(String chave) {
        sql.sql("delete from chave_edicao where chave = :c").param("c", chave).update();
    }
}
