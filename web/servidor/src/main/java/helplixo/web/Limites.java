package helplixo.web;

import java.util.List;

/**
 * Tamanho máximo dos textos digitados. Generosos para o uso normal; servem para barrar colagens acidentais enormes
 * (um log inteiro na descrição) e textos feitos para pesar no banco ou na tela.
 */
public final class Limites {

    /** Nomes, setores, contato, e-mail, técnico, motivo curto. */
    public static final int CURTO = 200;
    /** Descrição, observação, anotação, texto de fechamento. */
    public static final int LONGO = 4000;

    private Limites() {}

    /** Põe um erro na lista se o texto passar do limite. "campo" começa com maiúscula: "A descrição". */
    public static void conferir(List<String> erros, String valor, int maximo, String campo) {
        if (valor != null && valor.length() > maximo) {
            erros.add(campo + " passa do limite de " + maximo + " letras (tem " + valor.length() + ").");
        }
    }
}
