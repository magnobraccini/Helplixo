-- Trilha de auditoria (PROJECAO.md, fase 1, item 2): quem fez o quê e quando.
-- Só acrescenta: os gatilhos abaixo recusam alterar, apagar e esvaziar a tabela, até para o dono do banco
-- (tirar o gatilho exigiria uma migração nova, que fica no Git).
create table evento (
  id      bigserial primary key,
  em      timestamp not null,
  quem    text not null,
  cargo   text,
  tipo    text not null,
  acao    text not null,
  objeto  text not null,
  detalhe text
);
create index evento_tipo on evento (tipo, id);

create function evento_so_acrescenta() returns trigger language plpgsql set search_path = '' as $$
begin
  raise exception 'A trilha de auditoria não pode ser alterada nem apagada.';
end;
$$;
create trigger evento_sem_alterar before update or delete on evento for each row execute function evento_so_acrescenta();
create trigger evento_sem_esvaziar before truncate on evento for each statement execute function evento_so_acrescenta();

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table evento enable row level security;
