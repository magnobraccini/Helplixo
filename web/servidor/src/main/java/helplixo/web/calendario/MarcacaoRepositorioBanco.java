package helplixo.web.calendario;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Marcações no PostgreSQL (perfil "banco"). Os ids novos vêm de uma sequência do banco: continuam depois de reiniciar. */
@Repository
@Profile("banco")
public class MarcacaoRepositorioBanco implements MarcacaoRepositorio {

    private final JdbcClient sql;

    public MarcacaoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Marcacao> todas() {
        return sql.sql("select * from marcacao order by inicio, id")
                .query((r, i) -> new Marcacao(r.getString("id"), r.getString("titulo"), r.getString("tipo"), r.getObject("inicio", LocalDate.class),
                        r.getObject("fim", LocalDate.class), r.getObject("hora_inicio", LocalTime.class), r.getObject("hora_fim", LocalTime.class),
                        r.getString("repete"), r.getObject("repete_ate", LocalDate.class), r.getString("lembrete"), r.getString("descricao"),
                        r.getString("autor"), r.getString("cargo"), r.getBoolean("urgente"), false))
                .list();
    }

    @Override
    public String novoId() {
        return "ev-" + sql.sql("select nextval('marcacao_numero')").query(Long.class).single();
    }

    @Override
    public void adicionar(Marcacao m) {
        sql.sql("insert into marcacao (id, titulo, tipo, inicio, fim, hora_inicio, hora_fim, repete, repete_ate, lembrete, descricao, autor, cargo, urgente) "
                        + "values (:id, :titulo, :tipo, :inicio, :fim, :horaInicio, :horaFim, :repete, :repeteAte, :lembrete, :descricao, :autor, :cargo, :urgente)")
                .param("id", m.id()).param("titulo", m.titulo()).param("tipo", m.tipo()).param("inicio", m.inicio()).param("fim", m.fim())
                .param("horaInicio", m.horaInicio()).param("horaFim", m.horaFim()).param("repete", m.repete()).param("repeteAte", m.repeteAte())
                .param("lembrete", m.lembrete()).param("descricao", m.descricao()).param("autor", m.autor()).param("cargo", m.cargo())
                .param("urgente", m.urgente())
                .update();
    }

    @Override
    public void remover(String id) {
        sql.sql("delete from marcacao where id = :id").param("id", id).update();
    }
}
