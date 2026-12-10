package helplixo.web.login;

import helplixo.web.login.SessaoServico.Sessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.sql.ResultSet;
import java.sql.SQLException;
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

    private static final String COLUNAS = "u.login, u.nome, u.cargo, u.administrador, u.trocar_senha, u.senha_hash, u.email, u.ativo";

    private final JdbcClient sql;

    public ContaRepositorioBanco(JdbcClient sql) {
        this.sql = sql;
    }

    private static Usuario usuario(ResultSet r) throws SQLException {
        return new Usuario(r.getString("login"), r.getString("nome"), r.getString("cargo"), r.getBoolean("administrador"), r.getBoolean("trocar_senha"));
    }

    private static Conta conta(ResultSet r, int i) throws SQLException {
        return new Conta(usuario(r), r.getString("senha_hash"), r.getString("email"), r.getBoolean("ativo"));
    }

    @Override
    public Optional<Conta> conta(String login) {
        return sql.sql("select " + COLUNAS + " from usuario u where u.login = :l").param("l", login).query(ContaRepositorioBanco::conta).optional();
    }

    @Override
    public List<Conta> todas() {
        return sql.sql("select " + COLUNAS + " from usuario u order by u.login").query(ContaRepositorioBanco::conta).list();
    }

    @Override
    public void criar(Conta c) {
        Usuario u = c.usuario();
        sql.sql("insert into usuario (login, nome, cargo, administrador, trocar_senha, senha_hash, email, ativo) "
                        + "values (:l, :n, :c, :a, :t, :h, :e, :ativo)")
                .param("l", u.login()).param("n", u.nome()).param("c", u.cargo()).param("a", u.administrador()).param("t", u.trocarSenha())
                .param("h", c.hash()).param("e", c.email()).param("ativo", c.ativo())
                .update();
    }

    @Override
    public void atualizar(String login, String nome, String cargo, String email, boolean administrador) {
        sql.sql("update usuario set nome = :n, cargo = :c, email = :e, administrador = :a where login = :l")
                .param("n", nome).param("c", cargo).param("e", email).param("a", administrador).param("l", login).update();
    }

    @Override
    public void definirSenha(String login, String hash, boolean trocar) {
        sql.sql("update usuario set senha_hash = :h, trocar_senha = :t where login = :l").param("h", hash).param("t", trocar).param("l", login).update();
    }

    @Override
    public void ativar(String login, boolean ativo) {
        sql.sql("update usuario set ativo = :a where login = :l").param("a", ativo).param("l", login).update();
    }

    @Override
    public void guardar(Sessao s) {
        sql.sql("insert into sessao (chave, login, valida_ate) values (:c, :l, :v)")
                .param("c", s.chave()).param("l", s.usuario().login()).param("v", Timestamp.from(s.validaAte())).update();
    }

    @Override
    public Optional<Sessao> sessao(String chave, Instant agora) {
        Optional<Sessao> s = sql.sql("select s.chave, s.valida_ate, " + COLUNAS + " from sessao s join usuario u on u.login = s.login "
                        + "where s.chave = :c and u.ativo")
                .param("c", chave)
                .query((r, i) -> new Sessao(r.getString("chave"), r.getTimestamp("valida_ate").toInstant(), usuario(r)))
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

    @Override
    public void removerSessoesDe(String login) {
        sql.sql("delete from sessao where login = :l").param("l", login).update();
    }
}
