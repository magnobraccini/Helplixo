package helplixo.web.edicao;

import java.time.Instant;
import java.util.Optional;

/** As chaves do modo edição que estão valendo. Versões: …Memoria (testes) e …Banco (perfil "banco"). */
public interface ChaveEdicaoRepositorio {

    void guardar(String chave, Instant validaAte);

    /** Até quando a chave vale, ou vazio se não existe. Quem confere se já venceu é o EdicaoServico. */
    Optional<Instant> validaAte(String chave);

    void remover(String chave);
}
