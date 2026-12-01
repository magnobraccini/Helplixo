package helplixo.web.login;

import helplixo.web.login.SessaoServico.Sessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Usuários e sessões no PostgreSQL (perfil "banco"). A senha nunca vai para o banco: só o hash BCrypt.
 * Sessões no banco sobrevivem a um reinício do servidor (ninguém precisa entrar de novo).
 */
@Repository
@Profile("banco")
public class ContaRepositorioBanco implements ContaRepositorio {

    private final JdbcClient sql;

    public ContaRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    @Override
    public Optional<Conta> conta(String login) {
        return sql.sql("select login, nome, cargo, senha_hash from usuario where login = :l and ativo").param("l", login)
                .query((r, i) -> new Conta(new Usuario(r.getString("login"), r.getString("nome"), r.getString("cargo")), r.getString("senha_hash")))
                .optional();
    }

    @Override
    public List<Conta> todas() {
        return sql.sql("select login, nome, cargo, senha_hash from usuario where ativo order by login")
                .query((r, i) -> new Conta(new Usuario(r.getString("login"), r.getString("nome"), r.getString("cargo")), r.getString("senha_hash")))
                .list();
    }

    @Override
    public void trocarHash(String login, String hash) {
        sql.sql("update usuario set senha_hash = :h where login = :l").param("h", hash).param("l", login).update();
    }

    @Override
    public void guardar(Sessao s) {
        sql.sql("insert into sessao (chave, login, valida_ate) values (:c, :l, :v)")
                .param("c", s.chave()).param("l", s.usuario().login()).param("v", Timestamp.from(s.validaAte())).update();
    }

    @Override
    public Optional<Sessao> sessao(String chave, Instant agora) {
        Optional<Sessao> s = sql.sql("select s.chave, s.valida_ate, u.login, u.nome, u.cargo from sessao s join usuario u on u.login = s.login "
                        + "where s.chave = :c and u.ativo")
                .param("c", chave)
                .query((r, i) -> new Sessao(r.getString("chave"), r.getTimestamp("valida_ate").toInstant(),
                        new Usuario(r.getString("login"), r.getString("nome"), r.getString("cargo"))))
                .optional();
        if (s.isPresent() && !agora.isBefore(s.get().validaAte())) {
            removerSessao(chave); // venceu: esquece
            return Optional.empty();
        }
        return s;
    }

    @Override
    public void removerSessao(String chave) {
        sql.sql("delete from sessao where chave = :c").param("c", chave).update();
    }
}
