-- O que o servidor guardava só na memória: com isto no banco, várias cópias do servidor (nuvem) enxergam a mesma coisa,
-- e reiniciar não desliga o modo edição nem zera a espera de quem errou a senha.
create table chave_edicao (
  chave       text primary key,                  -- 32 bytes aleatórios em base64url, como a da sessão
  valida_ate  timestamptz not null
);
create index chave_edicao_valida_ate on chave_edicao (valida_ate);

create table tentativa (                         -- senhas erradas seguidas
  tipo        text not null check (tipo in ('login', 'edicao')),
  quem        text not null,                     -- o login (tipo login) ou o endereço do computador (tipo edicao)
  erros       integer not null,
  esperar_ate timestamptz not null,
  em          timestamptz not null default now(),
  primary key (tipo, quem)
);
create index tentativa_em on tentativa (em);

alter table chave_edicao enable row level security;
alter table tentativa enable row level security;
