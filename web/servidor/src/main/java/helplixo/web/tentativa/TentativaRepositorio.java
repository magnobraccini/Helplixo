package helplixo.web.tentativa;

import java.time.Instant;

/**
 * As senhas erradas seguidas, do login e do modo edição.
 * Versões: TentativaRepositorioMemoria (testes) e TentativaRepositorioBanco (perfil "banco": vale para todas as cópias do servidor).
 */
public interface TentativaRepositorio {

    enum Tipo { LOGIN, EDICAO }

    /** Quantos erros seguidos e até quando esperar (EPOCH = não precisa esperar). */
    record Tentativas(int erros, Instant esperarAte) {
        public static final Tentativas NENHUMA = new Tentativas(0, Instant.EPOCH);
    }

    /** As tentativas de quem (o login ou o endereço do computador); NENHUMA se não errou. */
    Tentativas de(Tipo tipo, String quem);

    void guardar(Tipo tipo, String quem, Tentativas t);

    void limpar(Tipo tipo, String quem);
}
