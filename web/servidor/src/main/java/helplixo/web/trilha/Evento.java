package helplixo.web.trilha;

import java.time.LocalDateTime;

/**
 * Uma linha da trilha de auditoria: quem fez o quê, quando e em quê. Nunca muda nem é apagada.
 * tipo agrupa (usuario, sessao, edicao, contato, calendario, processo, anexo, cadastro, estoque); objeto diz qual (login, nome, número...);
 * detalhe guarda o que mudou ("cargo: Técnico → Chefe de TI") ou o resumo da ação.
 */
public record Evento(long id, LocalDateTime em, String quem, String cargo, String tipo, String acao, String objeto, String detalhe) {

    public static final String USUARIO = "usuario";
    public static final String SESSAO = "sessao";
    public static final String EDICAO = "edicao";
    public static final String CONTATO = "contato";
    public static final String CALENDARIO = "calendario";
    public static final String PROCESSO = "processo";
    public static final String ANEXO = "anexo";
    public static final String CADASTRO = "cadastro";
    public static final String ESTOQUE = "estoque";
}
