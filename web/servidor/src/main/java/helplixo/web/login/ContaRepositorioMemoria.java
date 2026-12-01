package helplixo.web.login;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.login.SessaoServico.Sessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Comparator;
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
    public record Cadastro(String login, String nome, String cargo, String email, boolean administrador) {}

    private final Map<String, Conta> contas = new ConcurrentHashMap<>();
    private final Map<String, Sessao> sessoes = new ConcurrentHashMap<>();

    public ContaRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.usuarios}") Resource arquivo) {
        for (Cadastro c : ler(json, arquivo)) {
            String login = c.login().toLowerCase();
            contas.put(login, new Conta(new Usuario(login, c.nome(), c.cargo(), c.administrador(), false), null, c.email(), true));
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
        return contas.values().stream().sorted(Comparator.comparing(c -> c.usuario().login())).toList();
    }

    @Override
    public void criar(Conta conta) {
        contas.put(conta.usuario().login(), conta);
    }

    @Override
    public void atualizar(String login, String nome, String cargo, String email, boolean administrador) {
        contas.computeIfPresent(login, (k, c) -> new Conta(new Usuario(login, nome, cargo, administrador, c.usuario().trocarSenha()),
                c.hash(), email, c.ativo()));
    }

    @Override
    public void definirSenha(String login, String hash, boolean trocar) {
        contas.computeIfPresent(login, (k, c) -> {
            Usuario u = c.usuario();
            return new Conta(new Usuario(u.login(), u.nome(), u.cargo(), u.administrador(), trocar), hash, c.email(), c.ativo());
        });
    }

    @Override
    public void ativar(String login, boolean ativo) {
        contas.computeIfPresent(login, (k, c) -> new Conta(c.usuario(), c.hash(), c.email(), ativo));
    }

    @Override
    public void guardar(Sessao s) {
        sessoes.put(s.chave(), s);
    }

    @Override
    public Optional<Sessao> sessao(String chave, Instant agora) {
        Sessao s = sessoes.get(chave);
        if (s == null) return Optional.empty();
        Conta conta = contas.get(s.usuario().login());
        if (!agora.isBefore(s.validaAte()) || conta == null || !conta.ativo()) {
            sessoes.remove(chave);
            return Optional.empty();
        }
        // os dados da conta como estão agora (ex.: a senha temporária já foi trocada)
        return Optional.of(new Sessao(s.chave(), s.validaAte(), conta.usuario()));
    }

    @Override
    public void removerSessao(String chave) {
        sessoes.remove(chave);
    }

    @Override
    public void removerSessoesDe(String login) {
        sessoes.values().removeIf(s -> s.usuario().login().equals(login));
    }
}
