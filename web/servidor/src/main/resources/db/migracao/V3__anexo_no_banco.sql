-- O conteúdo do anexo dentro do banco. Só é usado com helplixo.anexos.onde=banco (nuvem, onde o disco é apagado).
-- No uso normal, o arquivo continua na pasta helplixo.anexos.pasta e esta tabela fica vazia.
create table anexo_conteudo (
  anexo    uuid primary key references anexo(id) on delete cascade,
  conteudo bytea not null
);
alter table anexo_conteudo enable row level security;
