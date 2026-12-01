package helplixo.web.login;

import helplixo.web.RegraVioladaException;
import helplixo.web.login.ContaRepositorio.Conta;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Login com usuário e senha do próprio app (decisão de 30/11/2026).
 * - As senhas ficam só como hash BCrypt (lento de propósito: adivinhar por força bruta fica caro).
 * - Quem ainda não trocou a senha (hash null) entra com a senha inicial, que vem de HELPLIXO_SENHA_INICIAL
 *   (nunca do código, do Git nem do banco). Sem a variável, essas pessoas não entram.
 * - Entrar dá uma chave de sessão de 8 horas; 5 erros seguidos no mesmo usuário fazem esperar 1 minuto.
 * Usuários e sessões ficam no ContaRepositorio (memória ou banco); as tentativas erradas, só na memória.
 */
@Service
public class SessaoServico {

    /** Quem está usando o sistema. */
    public record Usuario(String login, String nome, String cargo) {}

    public record Sessao(String chave, Instant validaAte, Usuario usuario) {}

    private record Tentativas(int erros, Instant esperarAte) {}

    static final int ERROS_ATE_ESPERAR = 5;
    static final Duration ESPERA_APOS_ERROS = Duration.ofMinutes(1);
    static final int MINIMO_SENHA = 8;

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecureRandom aleatorio = new SecureRandom();
    private final Map<String, Tentativas> tentativas = new ConcurrentHashMap<>();
    private final ContaRepositorio contas;
    private final String hashInicial;
    private final Duration validade;
    private final Clock relogio;

    public SessaoServico(ContaRepositorio contas, @Value("${helplixo.login.senha-inicial:}") String senhaInicial,
                         @Value("${helplixo.login.validade-horas:8}") long horas, Clock relogio) {
        this.contas = contas;
        this.validade = Duration.ofHours(horas);
        this.relogio = relogio;
        // sem a variável, quem não trocou a senha não entra (como o modo edição sem HELPLIXO_SENHA_EDICAO)
        this.hashInicial = senhaInicial == null || senhaInicial.isBlank() ? null : bcrypt.encode(senhaInicial);
    }

    /** O hash que vale para a conta: o dela ou, se ainda não trocou, o da senha inicial. */
    private String hashDe(Conta conta) {
        return conta.hash() != null ? conta.hash() : hashInicial;
    }

    private boolean confere(Conta conta, String senha) {
        String hash = conta == null ? null : hashDe(conta);
        return hash != null && senha != null && bcrypt.matches(senha, hash);
    }

    public Sessao entrar(String login, String senha) {
        String chaveLogin = login == null ? "" : login.trim().toLowerCase();
        Instant agora = relogio.instant();
        Tentativas t = tentativas.getOrDefault(chaveLogin, new Tentativas(0, Instant.MIN));
        if (agora.isBefore(t.esperarAte())) {
            long seg = Math.max(1, Duration.between(agora, t.esperarAte()).toSeconds());
            throw new RegraVioladaException(List.of("Muitas tentativas erradas. Tente de novo em " + seg + " segundos."));
        }
        Conta conta = contas.conta(chaveLogin).orElse(null);
        // mesma mensagem para usuário que não existe e senha errada: não revela quais usuários existem
        if (!confere(conta, senha)) {
            int erros = t.erros() + 1;
            if (erros >= ERROS_ATE_ESPERAR) {
                tentativas.put(chaveLogin, new Tentativas(0, agora.plus(ESPERA_APOS_ERROS)));
                throw new LoginRecusado("Usuário ou senha incorretos. Foram " + ERROS_ATE_ESPERAR + " erros seguidos: espere 1 minuto.");
            }
            tentativas.put(chaveLogin, new Tentativas(erros, Instant.MIN));
            throw new LoginRecusado("Usuário ou senha incorretos.");
        }
        tentativas.remove(chaveLogin);
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        Sessao s = new Sessao(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), agora.plus(validade), conta.usuario());
        contas.guardar(s);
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

    /** Troca a própria senha: confere a atual; a nova tem pelo menos 8 letras e é diferente. */
    public void trocarSenha(Usuario quem, String atual, String nova) {
        Conta conta = contas.conta(quem.login()).orElse(null);
        if (!confere(conta, atual)) throw new RegraVioladaException(List.of("A senha atual está errada."));
        if (nova == null || nova.length() < MINIMO_SENHA) throw new RegraVioladaException(List.of("A senha nova precisa de pelo menos " + MINIMO_SENHA + " letras."));
        if (nova.equals(atual)) throw new RegraVioladaException(List.of("A senha nova precisa ser diferente da atual."));
        contas.trocarHash(quem.login(), bcrypt.encode(nova));
    }

    /** Técnicos que podem receber chamados (Técnico e Chefe de TI), por nome. */
    public List<String> tecnicos() {
        return contas.todas().stream().map(Conta::usuario)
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
