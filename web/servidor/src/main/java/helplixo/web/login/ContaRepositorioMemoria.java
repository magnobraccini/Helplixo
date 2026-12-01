package helplixo.web.login;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.login.SessaoServico.Sessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Usuários de teste (dados-teste/usuarios.json) e sessões na memória (sem o perfil "banco"). */
@Repository
@Profile("!banco")
public class ContaRepositorioMemoria implements ContaRepositorio {

    /** Uma linha do usuarios.json. */
    public record Cadastro(String login, String nome, String cargo) {}

    private final Map<String, Conta> contas = new ConcurrentHashMap<>();
    private final Map<String, Sessao> sessoes = new ConcurrentHashMap<>();

    public ContaRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.usuarios}") Resource arquivo) {
        for (Cadastro c : ler(json, arquivo)) {
            String login = c.login().toLowerCase();
            contas.put(login, new Conta(new Usuario(login, c.nome(), c.cargo()), null));
        }
    }

    /** Os usuários do arquivo de teste (também para a carga inicial do banco). */
    public static List<Cadastro> ler(ObjectMapper json, Resource arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            return json.readValue(entrada, new TypeReference<List<Cadastro>>() {});
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os usuários de teste: " + arquivo, e);
        }
    }

    @Override
    public Optional<Conta> conta(String login) {
        return Optional.ofNullable(contas.get(login));
    }

    @Override
    public List<Conta> todas() {
        return List.copyOf(contas.values());
    }

    @Override
    public void trocarHash(String login, String hash) {
        contas.computeIfPresent(login, (k, c) -> new Conta(c.usuario(), hash));
    }

    @Override
    public void guardar(Sessao s) {
        sessoes.put(s.chave(), s);
    }

    @Override
    public Optional<Sessao> sessao(String chave, Instant agora) {
        Sessao s = sessoes.get(chave);
        if (s == null) return Optional.empty();
        if (!agora.isBefore(s.validaAte())) {
            sessoes.remove(chave);
            return Optional.empty();
        }
        return Optional.of(s);
    }

    @Override
    public void removerSessao(String chave) {
        sessoes.remove(chave);
    }
}
