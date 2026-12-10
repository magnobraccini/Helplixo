-- Prazo (SLA) por urgência (PROJECAO.md, fase 1, item 4). O prazo é calculado pelo servidor a partir da abertura,
-- da urgência, do expediente (seg a sex, 8h às 14h, sem feriados) e destas pausas "Aguardando solicitante".
create table pausa_chamado (
  id           bigserial primary key,
  numero       text not null references chamado(numero),
  inicio       timestamp not null,
  fim          timestamp,                     -- null = pausa aberta (o relógio está parado)
  motivo       text not null,
  quem         text not null,
  quem_retomou text
);
create index pausa_numero on pausa_chamado (numero, inicio);
-- no máximo uma pausa aberta por chamado
create unique index pausa_aberta_unica on pausa_chamado (numero) where fim is null;

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table pausa_chamado enable row level security;
