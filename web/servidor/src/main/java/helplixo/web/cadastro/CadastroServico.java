package helplixo.web.cadastro;

import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.login.SessaoServico.Usuario;
import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Listas mestres (PROJECAO.md, fase 1, item 3), mantidas pelo administrador no Helplixo Admin.
 * - Desativar, nunca apagar: some das sugestões, mas chamados e máquinas antigos continuam com o texto que tinham.
 * - Sem renomear: para corrigir, cria-se o nome certo e desativa-se o errado (o histórico não muda de nome sozinho).
 * - Nome repetido (sem ligar para maiúsculas) é recusado; setor no formato "Setor - Secretaria".
 * - Cada lista precisa de pelo menos um item ativo (o registro de chamado depende delas).
 * - Toda mudança vai para a trilha de auditoria.
 */
@Service
public class CadastroServico {

    /** O que as telas usam: só os ativos. locais = setores ativos + os lugares fixos da TI. */
    public record Listas(List<String> setores, List<String> problemas, List<String> areas, List<String> ocorrencias, List<String> locais) {}

    private final CadastroRepositorio repositorio;
    private final Trilha trilha;

    public CadastroServico(CadastroRepositorio repositorio, Trilha trilha) {
        this.repositorio = repositorio;
        this.trilha = trilha;
    }

    public List<String> ativos(String lista) {
        return repositorio.todos().stream().filter(c -> c.lista().equals(lista) && c.ativo()).map(Cadastro::nome).toList();
    }

    public Listas listas() {
        List<String> setores = ativos(Cadastro.SETOR);
        List<String> locais = Stream.concat(setores.stream(), Cadastro.LOCAIS_FIXOS.stream()).toList();
        return new Listas(setores, ativos(Cadastro.PROBLEMA), ativos(Cadastro.AREA), ativos(Cadastro.OCORRENCIA), locais);
    }

    /** Para o Admin: tudo, inclusive os desativados. */
    public List<Cadastro> todos() {
        return repositorio.todos();
    }

    public synchronized Cadastro adicionar(String lista, String nomeDigitado, Usuario quem) {
        String l = listaValida(lista);
        String nome = nomeDigitado == null ? "" : nomeDigitado.trim().replaceAll("\\s+", " ");
        List<String> erros = new ArrayList<>();
        if (nome.isEmpty()) erros.add("Escreva o nome.");
        Limites.conferir(erros, nome, Limites.CURTO, "O nome");
        if (l.equals(Cadastro.SETOR) && !nome.isEmpty() && !nome.matches(".+ - .+")) {
            erros.add("Use o formato Setor - Secretaria (ex.: Protocolo - SEAD): a secretaria é o que vem depois do traço.");
        }
        if (l.equals(Cadastro.SETOR) && Cadastro.LOCAIS_FIXOS.stream().anyMatch(nome::equalsIgnoreCase)) {
            erros.add(nome + " já é um lugar fixo da TI.");
        }
        doNome(l, nome).ifPresent(c -> erros.add(c.ativo() ? "Já existe " + c.nome() + " nesta lista."
                : c.nome() + " já existe, desativado: reative-o em vez de criar outro."));
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        int ordem = (int) repositorio.todos().stream().filter(c -> c.lista().equals(l)).count();
        Cadastro novo = new Cadastro(l, nome, true, ordem);
        repositorio.adicionar(novo);
        trilha.registrar(quem.nome(), quem.cargo(), Evento.CADASTRO, "adicionou", nome, Cadastro.LISTAS.get(l));
        return novo;
    }

    public synchronized Cadastro desativar(String lista, String nome, Usuario quem) {
        String l = listaValida(lista);
        Cadastro c = existente(l, nome);
        if (!c.ativo()) throw new RegraVioladaException(List.of(c.nome() + " já está desativado."));
        if (ativos(l).size() <= 1) {
            throw new RegraVioladaException(List.of("Precisa sobrar pelo menos um item ativo em " + Cadastro.LISTAS.get(l) + "."));
        }
        repositorio.ativar(l, c.nome(), false);
        trilha.registrar(quem.nome(), quem.cargo(), Evento.CADASTRO, "desativou", c.nome(), Cadastro.LISTAS.get(l));
        return new Cadastro(l, c.nome(), false, c.ordem());
    }

    public synchronized Cadastro reativar(String lista, String nome, Usuario quem) {
        String l = listaValida(lista);
        Cadastro c = existente(l, nome);
        if (c.ativo()) throw new RegraVioladaException(List.of(c.nome() + " já está ativo."));
        repositorio.ativar(l, c.nome(), true);
        trilha.registrar(quem.nome(), quem.cargo(), Evento.CADASTRO, "reativou", c.nome(), Cadastro.LISTAS.get(l));
        return new Cadastro(l, c.nome(), true, c.ordem());
    }

    private Optional<Cadastro> doNome(String lista, String nome) {
        return repositorio.todos().stream().filter(c -> c.lista().equals(lista) && c.nome().equalsIgnoreCase(nome == null ? "" : nome.trim())).findFirst();
    }

    private Cadastro existente(String lista, String nome) {
        return doNome(lista, nome).orElseThrow(() -> new RegraVioladaException(List.of("Não encontrei " + nome + " em " + Cadastro.LISTAS.get(lista) + ".")));
    }

    private static String listaValida(String lista) {
        if (lista == null || !Cadastro.LISTAS.containsKey(lista)) {
            throw new RegraVioladaException(List.of("Escolha a lista: " + String.join(", ", Cadastro.LISTAS.values()) + "."));
        }
        return lista;
    }
}
