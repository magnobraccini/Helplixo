-- Listas mestres (PROJECAO.md, fase 1, item 3): setores, problemas, áreas e ocorrências, mantidas no Helplixo Admin.
-- Desativar, nunca apagar: chamados e máquinas guardam o texto, então nada aponta para esta tabela.
-- Na primeira subida, a CargaInicial copia as listas de exemplo (dados-teste/opcoes-chamado.json).
create table cadastro (
  lista text not null check (lista in ('setor', 'problema', 'area', 'ocorrencia')),
  nome  text not null,
  ativo boolean not null default true,
  ordem int not null default 0,
  primary key (lista, nome)
);
-- o mesmo nome com outras maiúsculas também é repetido
create unique index cadastro_nome_unico on cadastro (lista, lower(nome));

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table cadastro enable row level security;
