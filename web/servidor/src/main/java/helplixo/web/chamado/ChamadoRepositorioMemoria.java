package helplixo.web.chamado;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/**
 * Chamados na memória, a partir dos dados de teste. Vale sem o perfil "banco" (testes automáticos).
 * Também serve à carga inicial do banco: ela lê os exemplos por aqui.
 */
@Repository
@Profile("!banco")
public class ChamadoRepositorioMemoria implements ChamadoRepositorio {

    private final List<Chamado> chamados = new CopyOnWriteArrayList<>();

    public ChamadoRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.chamados}") Resource arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            chamados.addAll(json.readValue(entrada, new TypeReference<List<Chamado>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os dados de teste dos chamados: " + arquivo, e);
        }
    }

    /**
     * Chamados abertos dentro do período (de, ate), do mais novo para o mais antigo.
     * O filtro acontece aqui no servidor: a tela só recebe o período pedido.
     */
    /** Todos, na ordem do arquivo (para a carga inicial do banco). */
    public List<Chamado> todos() {
        return List.copyOf(chamados);
    }

    @Override
    public List<Chamado> buscar(LocalDateTime de, LocalDateTime ate, StatusChamado status) {
        return chamados.stream()
                .filter(c -> !c.abertoEm().isBefore(de) && c.abertoEm().isBefore(ate))
                .filter(c -> status == null || c.status() == status)
                .sorted(Comparator.comparing(Chamado::abertoEm).reversed())
                .toList();
    }

    @Override
    public Optional<Chamado> porNumero(String numero) {
        return chamados.stream().filter(c -> c.numero().equals(numero)).findFirst();
    }

    /** Todos os chamados de uma máquina, do mais novo para o mais antigo. */
    @Override
    public List<Chamado> daMaquina(String nSemin) {
        return chamados.stream()
                .filter(c -> c.nSemin() != null && c.nSemin().equalsIgnoreCase(nSemin))
                .sorted(Comparator.comparing(Chamado::abertoEm).reversed())
                .toList();
    }

    /** O número do próximo chamado: o maior número guardado mais 1. */
    @Override
    public synchronized String proximoNumero() {
        long maior = chamados.stream().map(Chamado::numero).filter(n -> n.matches("\\d+")).mapToLong(Long::parseLong).max().orElse(0);
        return String.valueOf(maior + 1);
    }

    /** Guarda um chamado novo com o próximo número (o número nunca se repete, mesmo com dois registros ao mesmo tempo). */
    @Override
    public synchronized Chamado adicionar(Function<String, Chamado> criarComNumero) {
        Chamado novo = criarComNumero.apply(proximoNumero());
        chamados.add(novo);
        return novo;
    }

    @Override
    public synchronized <T> T comTrava(String numero, Supplier<T> acao) {
        return acao.get();
    }

    /** Troca o chamado guardado pela versão nova (mesmo número). */
    @Override
    public void salvar(Chamado atualizado) {
        chamados.replaceAll(c -> c.numero().equals(atualizado.numero()) ? atualizado : c);
    }
}
