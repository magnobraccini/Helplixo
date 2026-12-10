package helplixo.web.login;

import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import helplixo.web.Cargos;
import helplixo.web.RegraVioladaException;
import helplixo.web.banco.Transacao;
import helplixo.web.correio.Correio;
import helplixo.web.login.ContaRepositorio.Conta;
import helplixo.web.login.SessaoServico.Usuario;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Helplixo Admin: criar, editar, desativar e reativar logins, e redefinir senhas (decisões de 01/12/2026).
 * - Só quem tem a permissão de administrador (independe do cargo). O servidor confere em todo pedido.
 * - "Deletar" é desativar: a pessoa não entra mais, mas continua no histórico dos chamados.
 * - Senha nova ou redefinida é temporária: aparece UMA vez para o administrador e a pessoa troca no primeiro acesso.
 * - A pessoa recebe um aviso por e-mail (se tiver e-mail), nunca com a senha.
 */
@Service
public class AdministracaoServico {

    private static final Logger log = LoggerFactory.getLogger(AdministracaoServico.class);
    static final Pattern LOGIN = Pattern.compile("^[a-z][a-z0-9._-]{2,29}$");
    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** Uma linha da lista do Helplixo Admin (nunca leva o hash). */
    public record Linha(String login, String nome, String cargo, String email, boolean administrador, boolean ativo, boolean senhaTemporaria) {
        static Linha de(Conta c) {
            Usuario u = c.usuario();
            return new Linha(u.login(), u.nome(), u.cargo(), c.email(), u.administrador(), c.ativo(), u.trocarSenha() || c.hash() == null);
        }
    }

    public record PedidoConta(String login, String nome, String cargo, String email, boolean administrador) {}

    /** A conta e a senha temporária, que a tela mostra uma vez só. */
    public record ComSenha(Linha conta, String senhaTemporaria) {}

    private final ContaRepositorio contas;
    private final SessaoServico sessoes;
    private final Correio correio;
    private final Transacao transacao;
    private final Trilha trilha;

    public AdministracaoServico(ContaRepositorio contas, SessaoServico sessoes, Correio correio, Transacao transacao, Trilha trilha) {
        this.trilha = trilha;
        this.contas = contas;
        this.sessoes = sessoes;
        this.correio = correio;
        this.transacao = transacao;
    }

    /** Barra quem não é administrador ativo (403). Vale para todo pedido do Helplixo Admin. */
    public void exigirAdministrador(Usuario quem) {
        boolean pode = quem != null && contas.conta(quem.login()).filter(Conta::ativo).map(c -> c.usuario().administrador()).orElse(false);
        if (!pode) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Este login não tem acesso ao Helplixo Admin.");
    }

    public List<Linha> listar() {
        return contas.todas().stream().map(Linha::de).toList();
    }

    public ComSenha criar(PedidoConta p, Usuario quem) {
        String login = p.login() == null ? "" : p.login().trim().toLowerCase();
        List<String> erros = conferir(p.nome(), p.cargo(), p.email());
        if (!LOGIN.matcher(login).matches()) {
            erros.add(0, "O login precisa ter de 3 a 30 letras minúsculas, números, ponto, hífen ou _, começando com letra.");
        } else if (contas.conta(login).isPresent()) {
            erros.add(0, "Já existe o login " + login + " (talvez desativado: reative-o em vez de criar outro).");
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        String temporaria = sessoes.gerarSenhaTemporaria();
        Conta nova = new Conta(new Usuario(login, p.nome().trim(), p.cargo(), p.administrador(), true), sessoes.hash(temporaria), limpo(p.email()), true);
        contas.criar(nova);
        log.info("Helplixo Admin: {} criou o login {}.", quem.login(), login);
        trilha.registrar(quem.nome(), quem.cargo(), Evento.USUARIO, "criou o login", login,
                Trilha.juntar("nome: " + nova.usuario().nome(), "cargo: " + p.cargo(), p.administrador() ? "administrador" : null));
        correio.enviar(nova.email(), "Sua conta no Helplixo foi criada",
                "Olá, " + nova.usuario().nome() + ".\n\nFoi criado o seu login no Helplixo: " + login + ".\n"
                        + "A senha temporária será passada pelo administrador. No primeiro acesso, você escolhe a sua.");
        return new ComSenha(Linha.de(nova), temporaria);
    }

    public Linha editar(String login, PedidoConta p, Usuario quem) {
        Conta atual = existente(login);
        List<String> erros = conferir(p.nome(), p.cargo(), p.email());
        if (atual.usuario().administrador() && !p.administrador()) {
            if (atual.usuario().login().equals(quem.login())) erros.add("Você não pode tirar a sua própria permissão de administrador.");
            else if (atual.ativo() && administradoresAtivos() <= 1) erros.add("Precisa sobrar pelo menos um administrador ativo.");
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        contas.atualizar(atual.usuario().login(), p.nome().trim(), p.cargo(), limpo(p.email()), p.administrador());
        log.info("Helplixo Admin: {} editou o login {}.", quem.login(), atual.usuario().login());
        String mudancas = Trilha.juntar(Trilha.mudou("nome", atual.usuario().nome(), p.nome().trim()),
                Trilha.mudou("cargo", atual.usuario().cargo(), p.cargo()), Trilha.mudou("e-mail", atual.email(), limpo(p.email())),
                Trilha.mudou("administrador", atual.usuario().administrador(), p.administrador()));
        trilha.registrar(quem.nome(), quem.cargo(), Evento.USUARIO, "editou o login", atual.usuario().login(),
                mudancas == null ? "nada mudou" : mudancas);
        return Linha.de(existente(login));
    }

    /** Senha temporária nova: as sessões abertas da pessoa são encerradas. */
    public ComSenha redefinirSenha(String login, Usuario quem) {
        Conta c = existente(login);
        if (!c.ativo()) throw new RegraVioladaException(List.of("Reative o login antes de redefinir a senha."));
        String temporaria = sessoes.gerarSenhaTemporaria();
        transacao.executar(() -> {
            contas.definirSenha(c.usuario().login(), sessoes.hash(temporaria), true);
            contas.removerSessoesDe(c.usuario().login());
        });
        log.info("Helplixo Admin: {} redefiniu a senha de {}.", quem.login(), c.usuario().login());
        trilha.registrar(quem.nome(), quem.cargo(), Evento.USUARIO, "redefiniu a senha", c.usuario().login(), "senha temporária nova; sessões encerradas");
        correio.enviar(c.email(), "Sua senha foi redefinida",
                "Olá, " + c.usuario().nome() + ".\n\nO administrador redefiniu a senha do seu login (" + c.usuario().login() + ") no Helplixo.\n"
                        + "Ele vai passar a senha temporária para você. Se você não pediu isso, avise a TI.");
        return new ComSenha(Linha.de(existente(login)), temporaria);
    }

    public Linha desativar(String login, Usuario quem) {
        Conta c = existente(login);
        List<String> erros = new ArrayList<>();
        if (!c.ativo()) erros.add("O login " + c.usuario().login() + " já está desativado.");
        else if (c.usuario().login().equals(quem.login())) erros.add("Você não pode desativar o seu próprio login.");
        else if (c.usuario().administrador() && administradoresAtivos() <= 1) erros.add("Precisa sobrar pelo menos um administrador ativo.");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        transacao.executar(() -> {
            contas.ativar(c.usuario().login(), false);
            contas.removerSessoesDe(c.usuario().login());
        });
        log.info("Helplixo Admin: {} desativou o login {}.", quem.login(), c.usuario().login());
        trilha.registrar(quem.nome(), quem.cargo(), Evento.USUARIO, "desativou o login", c.usuario().login(), "sessões encerradas");
        correio.enviar(c.email(), "Seu login foi desativado",
                "Olá, " + c.usuario().nome() + ".\n\nO seu login (" + c.usuario().login() + ") no Helplixo foi desativado. Se for um engano, avise a TI.");
        return Linha.de(existente(login));
    }

    public Linha reativar(String login, Usuario quem) {
        Conta c = existente(login);
        if (c.ativo()) throw new RegraVioladaException(List.of("O login " + c.usuario().login() + " já está ativo."));
        contas.ativar(c.usuario().login(), true);
        log.info("Helplixo Admin: {} reativou o login {}.", quem.login(), c.usuario().login());
        trilha.registrar(quem.nome(), quem.cargo(), Evento.USUARIO, "reativou o login", c.usuario().login(), null);
        correio.enviar(c.email(), "Seu login foi reativado",
                "Olá, " + c.usuario().nome() + ".\n\nO seu login (" + c.usuario().login() + ") no Helplixo foi reativado.");
        return Linha.de(existente(login));
    }

    // ---------- ajudantes ----------

    private List<String> conferir(String nome, String cargo, String email) {
        List<String> erros = new ArrayList<>();
        if (nome == null || nome.isBlank()) erros.add("Informe o nome.");
        if (!Cargos.existe(cargo)) erros.add("Escolha o cargo: Triagem, Técnico ou Chefe de TI.");
        String e = limpo(email);
        if (e != null && !EMAIL.matcher(e).matches()) erros.add("O e-mail não parece válido (ex.: nome@prefeitura.gov.br).");
        return erros;
    }

    private Conta existente(String login) {
        String l = login == null ? "" : login.trim().toLowerCase();
        return contas.conta(l).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Login " + l + " não encontrado."));
    }

    private long administradoresAtivos() {
        return contas.todas().stream().filter(c -> c.ativo() && c.usuario().administrador()).count();
    }

    private static String limpo(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
