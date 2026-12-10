package helplixo.web.login;

import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import helplixo.web.RegraVioladaException;
import helplixo.web.correio.Correio;
import helplixo.web.login.ContaRepositorio.Conta;
import helplixo.web.tentativa.TentativaRepositorio;
import helplixo.web.tentativa.TentativaRepositorio.Tentativas;
import helplixo.web.tentativa.TentativaRepositorio.Tipo;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Login com usuário e senha do próprio app (decisão de 30/11/2026).
 * - As senhas ficam só como hash BCrypt (lento de propósito: adivinhar por força bruta fica caro).
 * - Quem ainda não trocou a senha (hash null) entra com a senha inicial, que vem de HELPLIXO_SENHA_INICIAL
 *   (nunca do código, do Git nem do banco). Sem a variável, essas pessoas não entram.
 * - Senha temporária (dada pelo administrador): a pessoa entra, mas só consegue trocar a senha até escolher a dela.
 * - Conta desativada não entra (e as sessões dela são encerradas).
 * - Entrar dá uma chave de sessão de 8 horas; 5 erros seguidos no mesmo usuário fazem esperar 1 minuto.
 */
@Service
public class SessaoServico {

    private static final Logger log = LoggerFactory.getLogger(SessaoServico.class);

    /**
     * Quem está usando o sistema. administrador = pode entrar no Helplixo Admin.
     * trocarSenha = está com senha temporária e precisa trocar antes de usar o resto.
     */
    public record Usuario(String login, String nome, String cargo, boolean administrador, boolean trocarSenha) {}

    public record Sessao(String chave, Instant validaAte, Usuario usuario) {}

    static final int ERROS_ATE_ESPERAR = 5;
    static final Duration ESPERA_APOS_ERROS = Duration.ofMinutes(1);
    static final int MINIMO_SENHA = 8;
    // sem letras que se confundem (l, 1, o, 0): a senha temporária é ditada ou copiada à mão
    private static final String LETRAS_TEMPORARIA = "abcdefghjkmnpqrstuvwxyz23456789";

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecureRandom aleatorio = new SecureRandom();
    private final TentativaRepositorio tentativas;
    private final ContaRepositorio contas;
    private final Correio correio;
    private final String hashInicial;
    private final String adminInicial;
    private final Duration validade;
    private final Clock relogio;
    private final Trilha trilha;

    public SessaoServico(ContaRepositorio contas, TentativaRepositorio tentativas, Correio correio, @Value("${helplixo.login.senha-inicial:}") String senhaInicial,
                         @Value("${helplixo.login.admin-inicial:}") String adminInicial,
                         @Value("${helplixo.login.validade-horas:8}") long horas, Clock relogio, Trilha trilha) {
        this.trilha = trilha;
        this.contas = contas;
        this.tentativas = tentativas;
        this.correio = correio;
        this.validade = Duration.ofHours(horas);
        this.relogio = relogio;
        this.adminInicial = adminInicial == null ? "" : adminInicial.trim().toLowerCase();
        // sem a variável, quem não trocou a senha não entra (como o modo edição sem HELPLIXO_SENHA_EDICAO)
        this.hashInicial = senhaInicial == null || senhaInicial.isBlank() ? null : bcrypt.encode(senhaInicial);
    }

    /**
     * O primeiro administrador: se não houver nenhum administrador ativo e HELPLIXO_ADMIN_INICIAL disser um login que existe,
     * ele vira administrador. Depois disso, quem dá a permissão é o próprio Helplixo Admin.
     * Roda quando o servidor termina de subir (depois da carga inicial do banco).
     */
    @EventListener(ApplicationReadyEvent.class)
    public void garantirAdministrador() {
        if (adminInicial.isEmpty()) return;
        boolean temAdmin = contas.todas().stream().anyMatch(c -> c.ativo() && c.usuario().administrador());
        if (temAdmin) return;
        contas.conta(adminInicial).filter(Conta::ativo).ifPresentOrElse(c -> {
            Usuario u = c.usuario();
            contas.atualizar(u.login(), u.nome(), u.cargo(), c.email(), true);
            log.info("Nenhum administrador ativo: {} virou administrador (HELPLIXO_ADMIN_INICIAL).", u.login());
        }, () -> log.warn("HELPLIXO_ADMIN_INICIAL={} não é uma conta ativa: ninguém virou administrador.", adminInicial));
    }

    /** O hash que vale para a conta: o dela ou, se ainda não trocou, o da senha inicial. */
    private String hashDe(Conta conta) {
        return conta.hash() != null ? conta.hash() : hashInicial;
    }

    private boolean confere(Conta conta, String senha) {
        String hash = conta == null || !conta.ativo() ? null : hashDe(conta);
        return hash != null && senha != null && bcrypt.matches(senha, hash);
    }

    public Sessao entrar(String login, String senha) {
        String chaveLogin = login == null ? "" : login.replace("\0", "").trim().toLowerCase(); // o PostgreSQL não aceita o caractere nulo
        Instant agora = relogio.instant();
        Tentativas t = tentativas.de(Tipo.LOGIN, chaveLogin);
        if (agora.isBefore(t.esperarAte())) {
            long seg = Math.max(1, Duration.between(agora, t.esperarAte()).toSeconds());
            throw new RegraVioladaException(List.of("Muitas tentativas erradas. Tente de novo em " + seg + " segundos."));
        }
        Conta conta = contas.conta(chaveLogin).orElse(null);
        // mesma mensagem para usuário que não existe, desativado e senha errada: não revela quais usuários existem
        if (!confere(conta, senha)) {
            int erros = t.erros() + 1;
            if (erros >= ERROS_ATE_ESPERAR) {
                tentativas.guardar(Tipo.LOGIN, chaveLogin, new Tentativas(0, agora.plus(ESPERA_APOS_ERROS)));
                trilha.registrar(null, null, Evento.SESSAO, "login bloqueado por 1 minuto", chaveLogin, ERROS_ATE_ESPERAR + " senhas erradas seguidas");
                throw new LoginRecusado("Usuário ou senha incorretos. Foram " + ERROS_ATE_ESPERAR + " erros seguidos: espere 1 minuto.");
            }
            tentativas.guardar(Tipo.LOGIN, chaveLogin, new Tentativas(erros, Instant.EPOCH));
            throw new LoginRecusado("Usuário ou senha incorretos.");
        }
        tentativas.limpar(Tipo.LOGIN, chaveLogin);
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        Sessao s = new Sessao(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), agora.plus(validade), conta.usuario());
        contas.guardar(s);
        trilha.registrar(conta.usuario().nome(), conta.usuario().cargo(), Evento.SESSAO, "entrou", conta.usuario().login(), null);
        return s;
    }

    /** Quanto tempo a sessão vale (também a idade do cookie). */
    public Duration validade() {
        return validade;
    }

    public void sair(String chave) {
        if (chave != null) contas.removerSessao(chave);
    }

    /** A sessão da chave, se ainda vale. */
    public Optional<Sessao> sessao(String chave) {
        if (chave == null || chave.isBlank()) return Optional.empty();
        return contas.sessao(chave, relogio.instant());
    }

    /** Troca a própria senha: confere a atual; a nova tem pelo menos 8 letras e é diferente. Tira a marca de "temporária". */
    public void trocarSenha(Usuario quem, String atual, String nova) {
        Conta conta = contas.conta(quem.login()).orElse(null);
        if (!confere(conta, atual)) throw new RegraVioladaException(List.of("A senha atual está errada."));
        if (nova == null || nova.length() < MINIMO_SENHA) throw new RegraVioladaException(List.of("A senha nova precisa de pelo menos " + MINIMO_SENHA + " letras."));
        if (nova.equals(atual)) throw new RegraVioladaException(List.of("A senha nova precisa ser diferente da atual."));
        contas.definirSenha(quem.login(), bcrypt.encode(nova), false);
        trilha.registrar(quem.nome(), quem.cargo(), Evento.SESSAO, "trocou a própria senha", quem.login(), null);
        correio.enviar(conta.email(), "Sua senha foi trocada",
                "Olá, " + conta.usuario().nome() + ".\n\nA senha do seu login (" + quem.login() + ") no Helplixo acabou de ser trocada.\n"
                        + "Se não foi você, avise a TI.");
    }

    /** Uma senha temporária nova, legível ("k7mq-x4hp-9tdw"). Só o administrador a vê, uma vez. */
    String gerarSenhaTemporaria() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) s.append('-');
            s.append(LETRAS_TEMPORARIA.charAt(aleatorio.nextInt(LETRAS_TEMPORARIA.length())));
        }
        return s.toString();
    }

    String hash(String senha) {
        return bcrypt.encode(senha);
    }

    /** Técnicos ativos que podem receber chamados (Técnico e Chefe de TI), por nome. */
    public List<String> tecnicos() {
        return contas.todas().stream().filter(Conta::ativo).map(Conta::usuario)
                .filter(u -> u.cargo().equals("Técnico") || u.cargo().equals("Chefe de TI"))
                .map(Usuario::nome).sorted(Comparator.naturalOrder()).toList();
    }

    /** Usuário ou senha errados (401). */
    public static class LoginRecusado extends RuntimeException {
        public LoginRecusado(String mensagem) {
            super(mensagem);
        }
    }
}
