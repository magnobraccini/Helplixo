package helplixo.web.trilha;

import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Trilha no PostgreSQL (perfil "banco"). A tabela recusa update, delete e truncate (V6__trilha.sql). */
@Repository
@Profile("banco")
public class EventoRepositorioBanco implements EventoRepositorio {

    private final JdbcClient sql;

    public EventoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public void guardar(Evento e) {
        sql.sql("insert into evento (em, quem, cargo, tipo, acao, objeto, detalhe) values (:em, :quem, :cargo, :tipo, :acao, :objeto, :detalhe)")
                .param("em", e.em()).param("quem", e.quem()).param("cargo", e.cargo()).param("tipo", e.tipo())
                .param("acao", e.acao()).param("objeto", e.objeto()).param("detalhe", e.detalhe())
                .update();
    }

    @Override
    public List<Evento> buscar(String tipo, String texto, Long antesDe, int limite) {
        List<String> condicoes = new ArrayList<>();
        if (tipo != null) condicoes.add("tipo = :tipo");
        if (antesDe != null) condicoes.add("id < :antes");
        if (texto != null && !texto.isEmpty()) {
            condicoes.add("(strpos(lower(quem), :texto) > 0 or strpos(lower(acao), :texto) > 0 "
                    + "or strpos(lower(objeto), :texto) > 0 or strpos(lower(coalesce(detalhe, '')), :texto) > 0)");
        }
        String onde = condicoes.isEmpty() ? "" : " where " + String.join(" and ", condicoes);
        var consulta = sql.sql("select id, em, quem, cargo, tipo, acao, objeto, detalhe from evento" + onde + " order by id desc limit :limite")
                .param("limite", limite);
        if (tipo != null) consulta = consulta.param("tipo", tipo);
        if (antesDe != null) consulta = consulta.param("antes", antesDe);
        if (texto != null && !texto.isEmpty()) consulta = consulta.param("texto", texto.toLowerCase());
        return consulta.query((r, i) -> new Evento(r.getLong("id"), r.getTimestamp("em").toLocalDateTime(), r.getString("quem"),
                r.getString("cargo"), r.getString("tipo"), r.getString("acao"), r.getString("objeto"), r.getString("detalhe"))).list();
    }
}
