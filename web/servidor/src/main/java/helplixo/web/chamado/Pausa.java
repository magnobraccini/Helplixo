package helplixo.web.chamado;

import java.time.LocalDateTime;

/**
 * "Aguardando solicitante": enquanto a pausa está aberta (fim nulo), o relógio do prazo para.
 * quem = quem pausou; quemRetomou = quem tirou a pausa (vazio se o fechamento encerrou).
 */
public record Pausa(String numero, LocalDateTime inicio, LocalDateTime fim, String motivo, String quem, String quemRetomou) {

    public boolean aberta() {
        return fim == null;
    }
}
