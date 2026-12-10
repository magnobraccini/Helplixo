package helplixo.web.arquivo;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A ficha de um arquivo anexado a um chamado ou a uma máquina (o conteúdo fica à parte).
 * dono = "chamado" ou "maquina"; donoId = o número do chamado ou o Nº Semin.
 */
public record Arquivo(UUID id, String dono, String donoId, String nome, String categoria, String tipoConteudo, long tamanho,
                      String hash, String quem, LocalDateTime em) {

    public static final String CHAMADO = "chamado", MAQUINA = "maquina";
}
