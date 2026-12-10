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

    /**
     * Uma conta. hash null = a pessoa ainda não trocou a senha: vale a senha inicial (HELPLIXO_SENHA_INICIAL).
     * ativo false = desativada (não entra, mas continua no histórico dos chamados).
     */
    record Conta(Usuario usuario, String hash, String email, boolean ativo) {}

    /** A conta pelo login (já em minúsculas), ativa ou não. */
    Optional<Conta> conta(String login);

    /** Todas as contas, ativas e desativadas, por login. */
    List<Conta> todas();

    void criar(Conta conta);

    /** Troca nome, cargo, e-mail e a permissão de administrador. */
    void atualizar(String login, String nome, String cargo, String email, boolean administrador);

    /** Grava o hash; trocar = true quando é uma senha temporária (a pessoa troca no próximo acesso). */
    void definirSenha(String login, String hash, boolean trocar);

    void ativar(String login, boolean ativo);

    void guardar(Sessao sessao);

    /** A sessão da chave, se ainda vale em "agora" e a conta está ativa, com os dados atuais da conta. */
    Optional<Sessao> sessao(String chave, Instant agora);

    void removerSessao(String chave);

    /** Encerra todas as sessões de um login (senha redefinida, conta desativada). */
    void removerSessoesDe(String login);
}
