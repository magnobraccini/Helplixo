package helplixo.web.cadastro;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Listas no PostgreSQL (perfil "banco"). A primeira carga vem da CargaInicial; nome repetido é barrado também pelo índice. */
@Repository
@Profile("banco")
public class CadastroRepositorioBanco implements CadastroRepositorio {

    private final JdbcClient sql;

    public CadastroRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public List<Cadastro> todos() {
        return sql.sql("select lista, nome, ativo, ordem from cadastro order by lista, ordem, nome")
                .query((r, i) -> new Cadastro(r.getString("lista"), r.getString("nome"), r.getBoolean("ativo"), r.getInt("ordem"))).list();
    }

    @Override
    public void adicionar(Cadastro c) {
        sql.sql("insert into cadastro (lista, nome, ativo, ordem) values (:l, :n, :a, :o)")
                .param("l", c.lista()).param("n", c.nome()).param("a", c.ativo()).param("o", c.ordem()).update();
    }

    @Override
    public void ativar(String lista, String nome, boolean ativo) {
        sql.sql("update cadastro set ativo = :a where lista = :l and nome = :n").param("a", ativo).param("l", lista).param("n", nome).update();
    }
}
