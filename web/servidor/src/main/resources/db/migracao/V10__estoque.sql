-- Estoque (PROJECAO.md, fase 2, item 7; proposta "módulo de controle de estoque").
-- O que se conta em unidades (toner, cabos, mouses, memórias, SSDs). O que tem patrimônio continua no Inventário.
--
-- Multissetor desde o início: cada depósito tem um setor dono. Enquanto só a TI usa o sistema, o setor é sempre
-- "Informática", mas a coluna já existe para não precisar migrar os dados quando outro setor entrar.
--
-- O saldo só muda por movimento. Movimento nunca é alterado nem apagado (os gatilhos abaixo recusam);
-- um erro se corrige com um estorno, que aponta para o movimento original.

-- Catálogo comum a toda a prefeitura: o mesmo código em todos os setores.
create table estoque_item (
  codigo     text primary key,
  nome       text not null,
  categoria  text not null,
  unidade    text not null,
  ativo      boolean not null default true,
  criado_em  timestamp not null,
  criado_por text not null
);
create unique index estoque_item_nome_unico on estoque_item (lower(nome));

-- "Compatível com": modelos do Inventário em que o item serve ("Toner HP 58A" ↔ "HP LaserJet M428").
create table estoque_compativel (
  codigo text not null references estoque_item(codigo),
  modelo text not null,
  primary key (codigo, modelo)
);

create table estoque_deposito (
  nome  text primary key,
  setor text not null,
  ativo boolean not null default true
);
insert into estoque_deposito (nome, setor) values ('Depósito da TI', 'Informática');

-- Quantidade por item e depósito. Nunca negativa. custo_medio = custo médio ponderado (R$ por unidade).
create table estoque_saldo (
  codigo      text not null references estoque_item(codigo),
  deposito    text not null references estoque_deposito(nome),
  quantidade  int not null default 0 check (quantidade >= 0),
  minimo      int not null default 0 check (minimo >= 0),
  custo_medio numeric(14, 4) not null default 0 check (custo_medio >= 0),
  primary key (codigo, deposito)
);

-- Entrada com nota (compra) ou por contrato (reserva de toner do contrato de impressão).
create table estoque_entrada (
  id           bigserial primary key,
  dia          date not null,
  origem       text not null check (origem in ('nota', 'contrato')),
  fornecedor   text not null,
  nota_fiscal  text,
  processo     text,
  contrato     text,
  quem         text not null,
  registrada_em timestamp not null
);

create table estoque_movimento (
  id              bigserial primary key,
  quando          timestamp not null,
  tipo            text not null check (tipo in ('Saldo inicial', 'Entrada', 'Entrada por contrato', 'Saída', 'Saída para chamado',
                                                'Perda ou avaria', 'Devolução', 'Transferência', 'Estorno')),
  codigo          text not null references estoque_item(codigo),
  deposito        text not null references estoque_deposito(nome),
  quantidade      int not null check (quantidade <> 0),   -- com sinal: + entra no depósito, − sai
  valor_unitario  numeric(14, 4),                          -- entrada: o preço pago; saída: o custo médio da hora
  entrada_id      bigint references estoque_entrada(id),
  outro_deposito  text references estoque_deposito(nome), -- transferência: de onde veio ou para onde foi
  chamado         text references chamado(numero),
  n_semin         text,
  estorno_de      bigint unique references estoque_movimento(id),
  motivo          text,
  quem            text not null,
  cargo           text
);
create index estoque_movimento_item on estoque_movimento (codigo, deposito, id);
create index estoque_movimento_quando on estoque_movimento (quando);
create index estoque_movimento_chamado on estoque_movimento (chamado) where chamado is not null;

create function estoque_movimento_so_acrescenta() returns trigger language plpgsql set search_path = '' as $$
begin
  raise exception 'Movimento de estoque não pode ser alterado nem apagado: corrija com um estorno.';
end;
$$;
create trigger estoque_movimento_sem_alterar before update or delete on estoque_movimento
  for each row execute function estoque_movimento_so_acrescenta();
create trigger estoque_movimento_sem_esvaziar before truncate on estoque_movimento
  for each statement execute function estoque_movimento_so_acrescenta();

-- Como as outras tabelas: RLS ligado e nenhuma política (nada passa pela API pública do Supabase).
alter table estoque_item enable row level security;
alter table estoque_compativel enable row level security;
alter table estoque_deposito enable row level security;
alter table estoque_saldo enable row level security;
alter table estoque_entrada enable row level security;
alter table estoque_movimento enable row level security;
