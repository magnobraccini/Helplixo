package helplixo.web.cadastro;

import java.util.List;

/** Onde as listas mestres ficam. Não existe apagar: só desativar. */
public interface CadastroRepositorio {

    /** Todos os itens (ativos e desativados), pela lista e pela ordem. */
    List<Cadastro> todos();

    void adicionar(Cadastro item);

    void ativar(String lista, String nome, boolean ativo);
}
