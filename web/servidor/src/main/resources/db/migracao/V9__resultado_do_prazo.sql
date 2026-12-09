-- Resultado do prazo (SLA) de cada chamado fechado, gravado no fechamento, para consultas posteriores.
-- Decisão de 09/12/2026: sem painel de indicadores; basta a informação estar no banco. Reabrir o chamado apaga a linha.
-- Ex.: % no prazo por urgência:
--   select urgencia, round(100.0 * avg(no_prazo::int), 1) from prazo_resultado group by urgencia;
create table prazo_resultado (
  numero          text primary key references chamado(numero) on delete cascade,
  urgencia        text not null,
  prazo_minutos   integer not null,   -- prazo da urgência, em minutos de expediente (seg a sex, 8h às 14h)
  usados_minutos  integer not null,   -- minutos de expediente da abertura ao fechamento, menos as pausas
  no_prazo        boolean not null,
  fechado_em      timestamp not null
);
create index prazo_resultado_fechado_em on prazo_resultado (fechado_em);

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table prazo_resultado enable row level security;
