package helplixo.web.login;

import helplixo.web.login.SessaoServico.Sessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Usuários (com o hash da senha) e sessões abertas.
 * Versões: ContaRepositorioMemoria (testes) e ContaRepositorioBanco (perfil "banco": tabelas usuario e sessao).
 */
public interface ContaRepositorio {

    /** hash null = a pessoa ainda não trocou a senha: vale a senha inicial (HELPLIXO_SENHA_INICIAL). */
    record Conta(Usuario usuario, String hash) {}

    /** A conta pelo login, já em minúsculas. */
    Optional<Conta> conta(String login);

    List<Conta> todas();

    void trocarHash(String login, String hash);

    void guardar(Sessao sessao);

    /** A sessão da chave, se ainda vale em "agora" (as vencidas são esquecidas). */
    Optional<Sessao> sessao(String chave, Instant agora);

    void removerSessao(String chave);
}
