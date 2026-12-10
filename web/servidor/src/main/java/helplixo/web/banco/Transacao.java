package helplixo.web.banco;

import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "Tudo ou nada" para operações que gravam em mais de um lugar (ex.: fechar o chamado E movimentar a máquina).
 * - Com o banco (perfil "banco"): abre uma transação; se algo falhar no meio, o banco desfaz tudo.
 * - Na memória (testes): só executa. As regras são conferidas antes de gravar, então não sobra nada pela metade.
 */
@Component
public class Transacao {

    private final TransactionTemplate modelo;

    public Transacao(ObjectProvider<PlatformTransactionManager> gerente) {
        PlatformTransactionManager g = gerente.getIfAvailable();
        this.modelo = g == null ? null : new TransactionTemplate(g);
    }

    public <T> T executar(Supplier<T> acao) {
        return modelo == null ? acao.get() : modelo.execute(estado -> acao.get());
    }

    public void executar(Runnable acao) {
        executar(() -> {
            acao.run();
            return null;
        });
    }
}
