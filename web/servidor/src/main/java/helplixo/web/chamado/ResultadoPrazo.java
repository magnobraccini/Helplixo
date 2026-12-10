package helplixo.web.chamado;

import java.time.LocalDateTime;

/**
 * O prazo de um chamado fechado, gravado no fechamento para consultas posteriores (decisão de 09/12/2026: sem painel,
 * basta a informação estar no banco). Minutos em tempo de expediente; usados já descontam as pausas.
 */
public record ResultadoPrazo(String numero, String urgencia, int prazoMinutos, long usadosMinutos, boolean noPrazo, LocalDateTime fechadoEm) {}
