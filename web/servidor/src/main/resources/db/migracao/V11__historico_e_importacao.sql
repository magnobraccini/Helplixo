-- Histórico de processos por usuário: o que cada pessoa abriu por último (como o history.json do Helplixo desktop,
-- mas guardado pelo login, e não pelo computador). Uma linha por pessoa e processo, com a última abertura.
create table processo_aberto (
  login    text not null references usuario(login) on delete cascade,
  processo uuid not null references processo(id) on delete cascade,
  em       timestamp not null,
  primary key (login, processo)
);
create index processo_aberto_recentes on processo_aberto (login, em desc);

-- Cópias de dados de outros sistemas já feitas. Cada cópia roda uma vez só: depois disso, o que for mudado no
-- Helplixo Web não é mais sobrescrito pela origem.
create table importacao (
  nome    text primary key,
  origem  text not null,
  em      timestamp not null,
  resumo  text not null
);

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table processo_aberto enable row level security;
alter table importacao enable row level security;
