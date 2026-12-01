package helplixo.web.correio;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Avisos simples do Helplixo por e-mail (texto puro, sem links nem integrações).
 * - O servidor de e-mail vem das variáveis SPRING_MAIL_HOST, SPRING_MAIL_PORT, SPRING_MAIL_USERNAME e SPRING_MAIL_PASSWORD
 *   (nunca do Git). Sem SPRING_MAIL_HOST, nada é enviado: o aviso só aparece no log.
 * - O envio acontece em segundo plano: um servidor de e-mail lento ou fora do ar não trava nem desfaz a ação de quem usa.
 * - Nunca mande senha por e-mail: e-mail pode ser lido por outras pessoas e fica guardado.
 */
@Component
public class Correio {

    private static final Logger log = LoggerFactory.getLogger(Correio.class);

    private final ObjectProvider<JavaMailSender> carteiro;
    private final TaskExecutor fila;
    private final String remetente;

    public Correio(ObjectProvider<JavaMailSender> carteiro, TaskExecutor fila,
                   @Value("${helplixo.correio.remetente:helplixo@prefeitura.local}") String remetente) {
        this.carteiro = carteiro;
        this.fila = fila;
        this.remetente = remetente;
    }

    /** Manda o aviso se houver e-mail; para quem não tem e-mail, não faz nada. */
    public void enviar(String para, String assunto, String texto) {
        if (para == null || para.isBlank()) return;
        JavaMailSender c = carteiro.getIfAvailable();
        if (c == null) {
            log.info("E-mail não enviado (SMTP não configurado) para {}: {}", para, assunto);
            return;
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remetente);
        m.setTo(para.trim());
        m.setSubject("[Helplixo] " + assunto);
        m.setText(texto + "\n\n— Helplixo, suporte da TI. Esta é uma mensagem automática.");
        fila.execute(() -> {
            try {
                c.send(m);
                log.info("E-mail enviado para {}: {}", para, assunto);
            } catch (RuntimeException e) {
                log.warn("Não consegui enviar o e-mail para {} ({}): {}", para, assunto, e.getMessage());
            }
        });
    }
}
