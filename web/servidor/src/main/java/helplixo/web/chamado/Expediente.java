package helplixo.web.chamado;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.function.Predicate;

/**
 * O expediente da TI: segunda a sexta, das 8h às 14h, fora os feriados do Calendário.
 * É o relógio do prazo dos chamados: só anda dentro dele (como um taxímetro que para à noite e no fim de semana).
 */
public final class Expediente {

    public static final LocalTime INICIO = LocalTime.of(8, 0);
    public static final LocalTime FIM = LocalTime.of(14, 0);
    /** Limite de segurança para as contas (10 anos de dias). */
    private static final int MAXIMO_DIAS = 3660;

    private Expediente() {}

    public static boolean diaUtil(LocalDate d, Predicate<LocalDate> feriado) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !feriado.test(d);
    }

    /** Minutos de expediente entre dois momentos (0 se "ate" não for depois de "de"). */
    public static long minutos(LocalDateTime de, LocalDateTime ate, Predicate<LocalDate> feriado) {
        if (de == null || ate == null || !ate.isAfter(de)) return 0;
        long total = 0;
        int dias = 0;
        for (LocalDate d = de.toLocalDate(); !d.isAfter(ate.toLocalDate()) && dias++ < MAXIMO_DIAS; d = d.plusDays(1)) {
            if (!diaUtil(d, feriado)) continue;
            LocalDateTime a = maior(de, d.atTime(INICIO));
            LocalDateTime b = menor(ate, d.atTime(FIM));
            if (b.isAfter(a)) total += Duration.between(a, b).toMinutes();
        }
        return total;
    }

    /** O momento em que se completam "minutos" de expediente a partir de "de". */
    public static LocalDateTime somar(LocalDateTime de, long minutos, Predicate<LocalDate> feriado) {
        LocalDateTime t = de;
        long falta = Math.max(0, minutos);
        for (int i = 0; i < MAXIMO_DIAS; i++) {
            LocalDate d = t.toLocalDate();
            if (diaUtil(d, feriado)) {
                LocalDateTime a = maior(t, d.atTime(INICIO));
                LocalDateTime b = d.atTime(FIM);
                if (!b.isBefore(a)) {
                    long cabe = Duration.between(a, b).toMinutes();
                    if (falta <= cabe) return a.plusMinutes(falta);
                    falta -= cabe;
                }
            }
            t = d.plusDays(1).atStartOfDay();
        }
        throw new IllegalStateException("Prazo longo demais para calcular.");
    }

    private static LocalDateTime maior(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime menor(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
