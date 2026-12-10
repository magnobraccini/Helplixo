-- Helplixo Web: esquema inicial do banco (PostgreSQL / Supabase).
-- Espelha os "repositórios" da memória. Aplicado pelo Flyway quando o servidor sobe com o perfil "banco".
-- Segurança: RLS ligado em todas as tabelas e nenhuma política criada. Assim, a API pública do Supabase (chave anon)
-- não lê nem escreve nada; só o servidor Java, conectado direto ao banco, acessa os dados.

-- ---------- usuários e login ----------
create table usuario (
  login        text primary key,                 -- minúsculas: "lucia"
  nome         text not null,
  cargo        text not null check (cargo in ('Triagem', 'Técnico', 'Chefe de TI')),
  senha_hash   text,                             -- só o hash BCrypt; null = ainda sem senha
  ativo        boolean not null default true,
  criado_em    timestamptz not null default now()
);

create table sessao (
  chave        text primary key,                 -- 32 bytes aleatórios em base64url
  login        text not null references usuario(login) on delete cascade,
  valida_ate   timestamptz not null
);
create index sessao_valida_ate on sessao (valida_ate);

-- ---------- inventário ----------
create table maquina (
  n_semin        text primary key check (n_semin ~ '^[A-Z]{2}[0-9]{1,4}$'),
  patrimonio     text not null unique,
  tipo           text not null,
  modelo         text, serie text, processador text, memoria text, armazenamento text, sistema text, ip text, mac text,
  local          text not null,
  usuario        text,
  situacao       text not null,
  observacao     text,
  -- compra
  fornecedor     text, nota_fiscal text, data_compra date, valor text, processo_compra text,
  garantia_ate   date check (garantia_ate is null or data_compra is null or garantia_ate >= data_compra),
  -- baixa (null = ativa)
  baixa_motivo   text, baixa_observacao text, baixa_dia date, baixa_quem text
);

create table software (
  id          bigint generated always as identity primary key,
  n_semin     text not null references maquina(n_semin) on delete cascade,
  categoria   text not null check (categoria in ('comercial', 'pmsl')),
  nome        text not null,
  licenca     text,                              -- comercial
  tipo        text,                              -- comercial: OEM, Volume, Assinatura, Gratuito
  linguagem   text,                              -- pmsl
  unique (n_semin, categoria, nome)
);

create table conserto (
  id        bigint generated always as identity primary key,
  n_semin   text not null references maquina(n_semin) on delete cascade,
  data      date not null, defeito text not null, solucao text, onde text, custo text
);

-- ---------- chamados ----------
create table chamado (
  numero          text primary key,
  n_semin         text references maquina(n_semin),     -- null = sem máquina
  setor           text not null,
  contato         text not null,
  email           text,
  problema        text not null,
  descricao       text not null,
  observacao      text,
  tecnico         text,
  area            text not null,
  status          text not null check (status in ('Aberto', 'Em andamento', 'Fechado')),
  urgencia        text not null,
  ocorrencia      text not null,
  nao_computavel  boolean not null default false,
  aberto_em       timestamp not null,
  registrado_por  text,
  -- fechamento (só enquanto Fechado)
  fechado_descricao text, fechado_em timestamp, fechado_tecnico text
);
create index chamado_aberto_em on chamado (aberto_em desc);
create index chamado_maquina on chamado (n_semin);

create table anotacao (
  id        bigint generated always as identity primary key,
  numero    text not null references chamado(numero) on delete cascade,
  texto     text not null,
  em        timestamp not null,
  tecnico   text not null
);
create index anotacao_chamado on anotacao (numero, em);

create table movimentacao (
  id        bigint generated always as identity primary key,
  n_semin   text not null references maquina(n_semin),
  de        text not null,
  para      text not null check (para <> de),
  motivo    text not null,
  quando    timestamp not null,
  tecnico   text not null,
  chamado   text references chamado(numero)
);
create index movimentacao_quando on movimentacao (quando desc);

create table registro_cadastro (                    -- histórico de edições da máquina
  id        bigint generated always as identity primary key,
  n_semin   text not null references maquina(n_semin),
  quando    timestamp not null,
  tipo      text not null,                          -- Cadastro ou Baixa
  texto     text not null,
  quem      text not null
);

-- ---------- contatos ----------
create table contato_interno (
  id      bigint generated always as identity primary key,
  nome    text not null, setor text not null, andar text, ramal text not null, email text
);
create table contato_externo (
  id      bigint generated always as identity primary key,
  categoria text not null, empresa text not null, servico text not null, contato text, telefone text, email text,
  contrato text, vence date
);

-- ---------- calendário ----------
create sequence marcacao_numero;                     -- ids "ev-1", "ev-2"... continuam depois de reiniciar
create table marcacao (
  id           text primary key,
  titulo       text not null,
  tipo         text not null,
  inicio       date not null,
  fim          date,
  hora_inicio  time, hora_fim time,
  repete       text not null default '',             -- '', semanal, mensal, anual
  repete_ate   date,
  lembrete     text not null default '',
  descricao    text,
  autor        text, cargo text,
  urgente      boolean not null default false
);

-- ---------- processos ----------
create table pasta (
  id        uuid primary key,
  pasta_pai uuid references pasta(id) deferrable initially deferred,  -- adiável: a árvore pode chegar fora de ordem
  nome      text not null,
  descricao text,
  visivel   boolean,                                  -- null = visível
  ordem     int not null default 0,
  apagada   boolean not null default false
);

create table processo (
  id           uuid primary key,
  pasta        uuid references pasta(id) deferrable initially deferred,
  titulo       text not null,
  descricao    text, objetivo text, pre_requisitos text, responsavel text, categoria text, observacoes text,
  links        jsonb not null default '[]',
  tags         jsonb not null default '[]',
  conteudo     jsonb not null default '[]',           -- os blocos do Helplixo atual, como estão
  passos       jsonb not null default '[]',           -- formato antigo
  criado_em    timestamp, atualizado_em timestamp,
  arquivado    boolean not null default false,
  apagado      boolean not null default false
);

create table anexo (                                 -- a ficha; o arquivo fica numa pasta local (helplixo.anexos.pasta)
  id            uuid primary key,
  processo      uuid not null references processo(id) on delete cascade,
  nome          text not null,
  categoria     text not null check (categoria in ('imagem', 'documento', 'pacote')),
  tipo_conteudo text not null,
  tamanho       bigint not null check (tamanho > 0),
  hash          text not null,                        -- SHA-256
  quem          text not null,
  em            timestamp not null
);

-- RLS em tudo, sem políticas: nada passa pela API pública do Supabase.
alter table usuario enable row level security;
alter table sessao enable row level security;
alter table maquina enable row level security;
alter table software enable row level security;
alter table conserto enable row level security;
alter table chamado enable row level security;
alter table anotacao enable row level security;
alter table movimentacao enable row level security;
alter table registro_cadastro enable row level security;
alter table contato_interno enable row level security;
alter table contato_externo enable row level security;
alter table marcacao enable row level security;
alter table pasta enable row level security;
alter table processo enable row level security;
alter table anexo enable row level security;
