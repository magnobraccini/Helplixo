package helplixo.web.contato;

import java.time.LocalDate;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Contatos no PostgreSQL (perfil "banco"): tabelas contato_interno e contato_externo, na ordem em que entraram. */
@Repository
@Profile("banco")
public class ContatoRepositorioBanco implements ContatoRepositorio {

    private final JdbcClient sql;

    public ContatoRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Interno> internos() {
        return sql.sql("select * from contato_interno order by id")
                .query((r, i) -> new Interno(r.getString("nome"), r.getString("setor"), r.getString("andar"), r.getString("ramal"), r.getString("email")))
                .list();
    }

    @Override
    public List<Externo> externos() {
        return sql.sql("select * from contato_externo order by id")
                .query((r, i) -> new Externo(r.getString("categoria"), r.getString("empresa"), r.getString("servico"), r.getString("contato"),
                        r.getString("telefone"), r.getString("email"), r.getString("contrato"), r.getObject("vence", LocalDate.class)))
                .list();
    }

    @Override
    public void adicionar(Interno c) {
        sql.sql("insert into contato_interno (nome, setor, andar, ramal, email) values (:nome, :setor, :andar, :ramal, :email)")
                .param("nome", c.nome()).param("setor", c.setor()).param("andar", c.andar()).param("ramal", c.ramal()).param("email", c.email())
                .update();
    }

    @Override
    public void adicionar(Externo c) {
        sql.sql("insert into contato_externo (categoria, empresa, servico, contato, telefone, email, contrato, vence) "
                        + "values (:categoria, :empresa, :servico, :contato, :telefone, :email, :contrato, :vence)")
                .param("categoria", c.categoria()).param("empresa", c.empresa()).param("servico", c.servico()).param("contato", c.contato())
                .param("telefone", c.telefone()).param("email", c.email()).param("contrato", c.contrato()).param("vence", c.vence())
                .update();
    }
}
