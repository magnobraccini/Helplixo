package helplixo.web.chamado;

import java.time.LocalDateTime;

/**
 * O prazo (SLA) de um chamado, calculado pelo servidor; não é gravado.
 * minutos = prazo da urgência em minutos de expediente; restante = quanto falta (negativo = atrasado).
 * venceEm = quando vence, se ninguém pausar (só enquanto corre).
 * situacao: "no prazo", "vence logo", "atrasado", "pausado" (chamado aberto ou em andamento),
 * "cumprido" ou "fora do prazo" (fechado).
 * pausa = a pausa "Aguardando solicitante" aberta, se houver.
 */
public record Prazo(int minutos, long restante, LocalDateTime venceEm, String situacao, PausaAtual pausa) {

    public record PausaAtual(LocalDateTime desde, String motivo, String quem) {}
}
