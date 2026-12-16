package helplixo.web.processo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Histórico no PostgreSQL (perfil "banco"): tabela processo_aberto, uma linha por pessoa e processo. */
@Repository
@Profile("banco")
public class HistoricoRepositorioBanco implements HistoricoRepositorio {

    private final JdbcClient sql;

    public HistoricoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public void registrar(String login, UUID processo, LocalDateTime em) {
        sql.sql("insert into processo_aberto (login, processo, em) values (:l, :p, :em) on conflict (login, processo) do update set em = excluded.em")
                .param("l", login).param("p", processo).param("em", em).update();
        // só os mais recentes ficam
        sql.sql("delete from processo_aberto where login = :l and processo not in "
                        + "(select processo from processo_aberto where login = :l order by em desc limit :n)")
                .param("l", login).param("n", GUARDADOS).update();
    }

    @Override
    public List<Aberto> recentes(String login, int limite) {
        return sql.sql("select processo, em from processo_aberto where login = :l order by em desc limit :n")
                .param("l", login).param("n", limite)
                .query((r, i) -> new Aberto(r.getObject("processo", UUID.class), r.getObject("em", LocalDateTime.class)))
                .list();
    }
}
