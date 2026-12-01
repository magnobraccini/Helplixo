package helplixo.web.inventario;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Máquinas na memória, a partir dos dados de teste (sem o perfil "banco"). Também alimenta a carga inicial do banco. */
@Repository
@Profile("!banco")
public class MaquinaRepositorioMemoria implements MaquinaRepositorio {

    private final List<Maquina> maquinas = new CopyOnWriteArrayList<>();
    // movimentações e alterações de cadastro (no sistema real, tabelas do banco)
    private final List<Movimentacao> movimentacoes = new CopyOnWriteArrayList<>();
    private final List<RegistroCadastro> registros = new CopyOnWriteArrayList<>();

    public MaquinaRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.maquinas}") Resource arquivo,
                              @Value("${helplixo.dados.movimentacoes}") Resource arquivoMovimentacoes) {
        try (InputStream entrada = arquivo.getInputStream()) {
            maquinas.addAll(json.readValue(entrada, new TypeReference<List<Maquina>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os dados de teste das máquinas: " + arquivo, e);
        }
        try (InputStream entrada = arquivoMovimentacoes.getInputStream()) {
            movimentacoes.addAll(json.readValue(entrada, new TypeReference<List<Movimentacao>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os dados de teste das movimentações: " + arquivoMovimentacoes, e);
        }
    }

    /** As movimentações de exemplo, na ordem do arquivo (para a carga inicial do banco). */
    public List<Movimentacao> movimentacoes() {
        return List.copyOf(movimentacoes);
    }

    @Override
    public List<Maquina> todas() {
        return maquinas.stream().sorted(Comparator.comparing(Maquina::nSemin)).toList();
    }

    /** Busca pelo Nº Semin sem diferenciar maiúsculas (ic21 = IC21). */
    @Override
    public Optional<Maquina> porNSemin(String nSemin) {
        return maquinas.stream().filter(m -> m.nSemin().equalsIgnoreCase(nSemin.trim())).findFirst();
    }

    @Override
    public Optional<Maquina> porPatrimonio(String patrimonio) {
        return maquinas.stream().filter(m -> m.patrimonio() != null && m.patrimonio().equalsIgnoreCase(patrimonio.trim())).findFirst();
    }

    /** Guarda a máquina: troca a que tem o mesmo Nº Semin, ou acrescenta se for nova. */
    @Override
    public synchronized void salvar(Maquina maquina) {
        boolean existia = maquinas.stream().anyMatch(m -> m.nSemin().equals(maquina.nSemin()));
        if (existia) maquinas.replaceAll(m -> m.nSemin().equals(maquina.nSemin()) ? maquina : m);
        else maquinas.add(maquina);
    }

    /** Todas as movimentações feitas entre de (inclusive) e ate (exclusive), da mais nova para a mais antiga. */
    @Override
    public List<Movimentacao> movimentacoesEntre(LocalDateTime de, LocalDateTime ate) {
        return movimentacoes.stream()
                .filter(m -> !m.quando().isBefore(de) && m.quando().isBefore(ate))
                .sorted(Comparator.comparing(Movimentacao::quando).reversed())
                .toList();
    }

    @Override
    public void registrar(Movimentacao m) {
        movimentacoes.add(m);
    }

    @Override
    public void registrar(RegistroCadastro r) {
        registros.add(r);
    }

    @Override
    public List<Movimentacao> movimentacoesDe(String nSemin) {
        return movimentacoes.stream().filter(m -> m.nSemin().equalsIgnoreCase(nSemin)).toList();
    }

    @Override
    public List<RegistroCadastro> registrosDe(String nSemin) {
        return registros.stream().filter(r -> r.nSemin().equalsIgnoreCase(nSemin)).toList();
    }
}
