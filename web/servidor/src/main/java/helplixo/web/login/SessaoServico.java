package helplixo.web.login;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.RegraVioladaException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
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
import org.springframework.core.io.Resource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Login com usuário e senha do próprio app (decisão de 30/11/2026).
 * - As senhas ficam só como hash BCrypt (lento de propósito: adivinhar por força bruta fica caro).
 * - A senha inicial dos usuários de teste vem de HELPLIXO_SENHA_INICIAL (nunca do código nem do Git).
 * - Entrar dá uma chave de sessão de 8 horas; 5 erros seguidos no mesmo usuário fazem esperar 1 minuto.
 * Por enquanto tudo fica na memória; com o banco, os usuários vão para uma tabela.
 */
@Service
public class SessaoServico {

    /** Quem está usando o sistema. */
    public record Usuario(String login, String nome, String cargo) {}

    public record Sessao(String chave, Instant validaAte, Usuario usuario) {}

    record Cadastro(String login, String nome, String cargo) {}

    private record Conta(Usuario usuario, String hash) {}

    private record Tentativas(int erros, Instant esperarAte) {}

    static final int ERROS_ATE_ESPERAR = 5;
    static final Duration ESPERA_APOS_ERROS = Duration.ofMinutes(1);
    static final int MINIMO_SENHA = 8;

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecureRandom aleatorio = new SecureRandom();
    private final Map<String, Conta> contas = new ConcurrentHashMap<>();
    private final Map<String, Sessao> sessoes = new ConcurrentHashMap<>();
    private final Map<String, Tentativas> tentativas = new ConcurrentHashMap<>();
    private final Duration validade;
    private final Clock relogio;

    public SessaoServico(ObjectMapper json, @Value("${helplixo.dados.usuarios}") Resource arquivo,
                         @Value("${helplixo.login.senha-inicial:}") String senhaInicial,
                         @Value("${helplixo.login.validade-horas:8}") long horas, Clock relogio) {
        this.validade = Duration.ofHours(horas);
        this.relogio = relogio;
        // sem a variável, ninguém entra (como o modo edição sem HELPLIXO_SENHA_EDICAO)
        String hashInicial = senhaInicial == null || senhaInicial.isBlank() ? null : bcrypt.encode(senhaInicial);
        try (InputStream entrada = arquivo.getInputStream()) {
            for (Cadastro c : json.readValue(entrada, new TypeReference<List<Cadastro>>() {})) {
                contas.put(c.login().toLowerCase(), new Conta(new Usuario(c.login().toLowerCase(), c.nome(), c.cargo()), hashInicial));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os usuários de teste: " + arquivo, e);
        }
    }

    public Sessao entrar(String login, String senha) {
        String chaveLogin = login == null ? "" : login.trim().toLowerCase();
        Instant agora = relogio.instant();
        Tentativas t = tentativas.getOrDefault(chaveLogin, new Tentativas(0, Instant.MIN));
        if (agora.isBefore(t.esperarAte())) {
            long seg = Math.max(1, Duration.between(agora, t.esperarAte()).toSeconds());
            throw new RegraVioladaException(List.of("Muitas tentativas erradas. Tente de novo em " + seg + " segundos."));
        }
        Conta conta = contas.get(chaveLogin);
        // mesma mensagem para usuário que não existe e senha errada: não revela quais usuários existem
        boolean certa = conta != null && conta.hash() != null && senha != null && bcrypt.matches(senha, conta.hash());
        if (!certa) {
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
        sessoes.put(s.chave(), s);
        return s;
    }

    /** Quanto tempo a sessão vale (também a idade do cookie). */
    public Duration validade() {
        return validade;
    }

    public void sair(String chave) {
        if (chave != null) sessoes.remove(chave);
    }

    /** A sessão da chave, se ainda vale. */
    public Optional<Sessao> sessao(String chave) {
        if (chave == null || chave.isBlank()) return Optional.empty();
        Sessao s = sessoes.get(chave);
        if (s == null) return Optional.empty();
        if (!relogio.instant().isBefore(s.validaAte())) {
            sessoes.remove(chave);
            return Optional.empty();
        }
        return Optional.of(s);
    }

    /** Troca a própria senha: confere a atual; a nova tem pelo menos 8 letras e é diferente. */
    public void trocarSenha(Usuario quem, String atual, String nova) {
        Conta conta = contas.get(quem.login());
        if (conta == null || conta.hash() == null || atual == null || !bcrypt.matches(atual, conta.hash())) {
            throw new RegraVioladaException(List.of("A senha atual está errada."));
        }
        if (nova == null || nova.length() < MINIMO_SENHA) throw new RegraVioladaException(List.of("A senha nova precisa de pelo menos " + MINIMO_SENHA + " letras."));
        if (nova.equals(atual)) throw new RegraVioladaException(List.of("A senha nova precisa ser diferente da atual."));
        contas.put(quem.login(), new Conta(conta.usuario(), bcrypt.encode(nova)));
    }

    /** Técnicos que podem receber chamados (Técnico e Chefe de TI), por nome. */
    public List<String> tecnicos() {
        return contas.values().stream().map(Conta::usuario)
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
