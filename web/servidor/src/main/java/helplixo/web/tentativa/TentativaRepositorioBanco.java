package helplixo.web.tentativa;

import java.sql.Timestamp;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Tentativas no banco (perfil "banco"). Linhas com mais de 1 dia são apagadas: a espera é de 1 minuto. */
@Repository
@Profile("banco")
public class TentativaRepositorioBanco implements TentativaRepositorio {

    /** O que foi digitado como login pode ser enorme; só o começo é guardado. */
    private static final int MAXIMO_QUEM = 100;

    private final JdbcClient sql;

    public TentativaRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    private static String tipo(Tipo t) {
        return t.name().toLowerCase();
    }

    private static String curto(String quem) {
        String semNulo = quem.replace("\0", ""); // o PostgreSQL não aceita o caractere nulo em texto
        return semNulo.length() > MAXIMO_QUEM ? semNulo.substring(0, MAXIMO_QUEM) : semNulo;
    }

    @Override
    public Tentativas de(Tipo tipo, String quem) {
        return sql.sql("select erros, esperar_ate from tentativa where tipo = :t and quem = :q").param("t", tipo(tipo)).param("q", curto(quem))
                .query((r, i) -> new Tentativas(r.getInt("erros"), r.getTimestamp("esperar_ate").toInstant())).optional()
                .orElse(Tentativas.NENHUMA);
    }

    @Override
    public void guardar(Tipo tipo, String quem, Tentativas t) {
        sql.sql("delete from tentativa where em < now() - interval '1 day'").update();
        sql.sql("insert into tentativa (tipo, quem, erros, esperar_ate) values (:t, :q, :e, :a) "
                        + "on conflict (tipo, quem) do update set erros = excluded.erros, esperar_ate = excluded.esperar_ate, em = now()")
                .param("t", tipo(tipo)).param("q", curto(quem)).param("e", t.erros()).param("a", Timestamp.from(t.esperarAte()))
                .update();
    }

    @Override
    public void limpar(Tipo tipo, String quem) {
        sql.sql("delete from tentativa where tipo = :t and quem = :q").param("t", tipo(tipo)).param("q", curto(quem)).update();
    }
}
