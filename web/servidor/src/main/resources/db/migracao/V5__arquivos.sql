-- Arquivos anexados a chamados e máquinas ("anexos em tudo", PROJECAO.md, fase 1).
-- Uma tabela só para todos os donos: dono diz o tipo, dono_id diz qual (número do chamado ou Nº Semin).
-- Os anexos dos processos continuam na tabela anexo (V1/V3), sem mudança.
create table arquivo (
  id            uuid primary key,
  dono          text not null check (dono in ('chamado', 'maquina')),
  dono_id       text not null,
  nome          text not null,
  categoria     text not null check (categoria in ('imagem', 'documento', 'pacote')),
  tipo_conteudo text not null,
  tamanho       bigint not null check (tamanho > 0),
  hash          text not null,                        -- SHA-256: o mesmo arquivo não entra duas vezes no mesmo dono
  quem          text not null,
  em            timestamp not null
);
create index arquivo_dono on arquivo (dono, dono_id, em);

-- O conteúdo dentro do banco: só com helplixo.anexos.onde=banco (nuvem). No uso normal, fica na pasta e esta tabela fica vazia.
create table arquivo_conteudo (
  arquivo  uuid primary key references arquivo(id) on delete cascade,
  conteudo bytea not null
);

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table arquivo enable row level security;
alter table arquivo_conteudo enable row level security;
