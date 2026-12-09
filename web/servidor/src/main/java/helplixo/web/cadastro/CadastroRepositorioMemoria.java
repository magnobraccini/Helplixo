package helplixo.web.cadastro;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Listas na memória (sem o perfil "banco"): começam com as de exemplo e voltam a elas ao reiniciar. */
@Repository
@Profile("!banco")
public class CadastroRepositorioMemoria implements CadastroRepositorio {

    private final List<Cadastro> itens;

    public CadastroRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.opcoes-chamado}") Resource arquivo) {
        this.itens = new ArrayList<>(Cadastro.padrao(json, arquivo));
    }

    @Override
    public synchronized List<Cadastro> todos() {
        return itens.stream().sorted(Comparator.comparing(Cadastro::lista).thenComparingInt(Cadastro::ordem)).toList();
    }

    @Override
    public synchronized void adicionar(Cadastro item) {
        itens.add(item);
    }

    @Override
    public synchronized void ativar(String lista, String nome, boolean ativo) {
        itens.replaceAll(c -> c.lista().equals(lista) && c.nome().equals(nome) ? new Cadastro(lista, nome, ativo, c.ordem()) : c);
    }
}
