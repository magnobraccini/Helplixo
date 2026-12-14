# Prompt da migração do sistema legado ("Dolphin") para o banco do Helplixo

10/12/2026. Este arquivo serve para duas coisas:

1. **Guia de leitura:** mostra, do começo ao fim, o procedimento e a lógica para levar os dados do sistema antigo para o PostgreSQL do Helplixo Web.
2. **Prompt pronto:** tudo abaixo da linha pode ser colado numa conversa nova do Claude Code para executar a migração junto comigo, fase por fase.

Para usar o prompt:

- **Na nuvem:** abra a conversa a partir do repositório `magnobraccini/Helplixo`. Os dados reais **não** vão junto: na nuvem trabalhe só com amostras anonimizadas (veja "Regras que nunca podem ser quebradas").
- **No computador da prefeitura (recomendado para os dados reais):** abra a conversa na pasta do clone do Helplixo, com acesso de leitura à pasta ou ao servidor do sistema antigo.
- Junte à primeira mensagem o que você já tiver: o caminho da pasta do sistema antigo, o nome do executável, prints das telas, um arquivo exportado, o nome do fornecedor.

---

Vamos migrar os dados de um **sistema legado** da prefeitura para o **Helplixo Web**. Eu (Magno) acho que o sistema antigo é feito em **"Dolphin"**, mas não tenho certeza do que isso quer dizer. Sua primeira tarefa é descobrir a tecnologia de verdade. Depois vamos extrair, traduzir, limpar, carregar no PostgreSQL e conferir, nessa ordem, sem pular fase.

## Como trabalhar comigo

- Fale em **português**, em modo ensino: um passo de cada vez, explicações curtas e o porquê de cada decisão.
- No fim de cada fase, entregue o **produto da fase** (listado em cada uma abaixo) e faça **perguntas numeradas** para eu responder. Só passe para a fase seguinte quando eu aprovar.
- Peça minha permissão antes de: criar migração Flyway nova, gravar qualquer coisa no banco que não seja o esquema `legado`, rodar a carga final, apagar o esquema `legado`, e fazer push.
- Quando não souber o que um campo antigo significa, **pergunte**. Nunca invente o significado de um código ("S", "2", "X") só porque parece óbvio.

## Situação de hoje (10/12/2026)

- Repositório `magnobraccini/Helplixo`. O Helplixo Web fica em `web/`; o programa Swing, fora de `web/`, **não muda**.
- Banco: **PostgreSQL** (Supabase na nuvem; Docker `helplixo-banco` na máquina, porta 54322, perfil `banco`).
- Estrutura do banco: migrações **Flyway** em `web/servidor/src/main/resources/db/migracao/`, de `V1__esquema_inicial.sql` a `V10__estoque.sql` (o V10 está no pull request #6). **A próxima livre é a V11.** Arquivo aplicado nunca muda: mudança nova é arquivo novo.
- Todas as tabelas têm RLS ligado e nenhuma política: só o servidor Java acessa os dados.
- Ao subir com o banco vazio, a classe `CargaInicial` (`web/servidor/src/main/java/helplixo/web/banco/CargaInicial.java`) copia os **dados de exemplo** de `dados-teste/` para cada tabela que estiver vazia. **Isso não pode acontecer no banco de produção** (veja a Fase 5).
- As regras de negócio estão em `web/docs/regras-de-negocio.md`. Os dados de exemplo em `web/servidor/src/main/resources/dados-teste/` mostram o formato que cada tabela espera.

## Regras que nunca podem ser quebradas

1. **O sistema antigo é só leitura.** Nunca grave, altere ou "conserte" nada nele. Trabalhe sempre numa **cópia** dos arquivos ou com um usuário de banco só de leitura.
2. **Dados reais nunca vão para o Git** nem para fora da rede da prefeitura: nem CSV, nem amostra, nem print com nome de pessoa. Eles ficam numa pasta fora do repositório (sugestão: `C:\migracao-legado\AAAA-MM-DD\`). São dados pessoais (LGPD). Para mostrar um exemplo na conversa ou no Git, use dados anonimizados.
3. **Senhas não migram.** Nem em texto, nem em hash antigo. Quem entrar no Helplixo recebe a senha inicial e troca no primeiro acesso.
4. **Dado real não entra por migração Flyway.** Flyway é só estrutura (tabelas, colunas, índices) e vai para o Git. A carga dos dados é feita por scripts separados que leem os arquivos da pasta de fora.
5. **Nada se perde em silêncio.** Toda linha da origem termina em um de dois lugares: carregada no Helplixo ou na tabela de rejeitados, com o motivo. A conta tem que fechar (Fase 6).
6. **Backup antes da carga:** `pg_dump` do banco de destino antes de rodar a carga final, guardado fora do repositório.
7. As tabelas `evento` (trilha) e `estoque_movimento` **só aceitam acréscimo**: os gatilhos recusam alterar e apagar. Por isso, ensaie a carga num banco de teste até dar tudo certo; no banco real ela roda **uma vez**.

---

## Fase 1. Descobrir o que é o "Dolphin"

"Dolphin" pode ser várias coisas. Investigue as hipóteses nesta ordem, com provas (nome de arquivo, cabeçalho de arquivo, tela "Sobre"), e não com palpite:

| Hipótese | Como reconhecer | Onde os dados costumam estar |
|---|---|---|
| **Delphi** (muito comum em prefeituras; "Dolphin" é uma confusão frequente de nome) | Executável `.exe` Windows com telas cinzas típicas; arquivos `.dpr`, `.dfm`, `.bpl`; `IDAPI32.CFG` (BDE); `gds32.dll` ou `fbclient.dll` | Banco separado: **Firebird/InterBase** (`.fdb`, `.gdb`), **Paradox** (`.db` + `.px`), **dBase** (`.dbf`), Access (`.mdb`), SQL Server, Oracle |
| **Dolphin Smalltalk** (Object Arts) | `Dolphin*.exe`, imagem `.img`/`.img7`, `.chg`, `.sml`, pacotes `.pac`/`.pax`, arquivos `.stb`; "Smalltalk" nas telas de erro | Dentro da **imagem** (objetos na memória salvos no `.img`), em arquivos **STB** (objetos gravados em binário), ou num banco externo via **ODBC** |
| **DolphinDB** (banco de séries temporais) | Serviço `dolphindb`, porta 8848, scripts `.dos`, interface web | No próprio servidor DolphinDB |
| Outro produto com "Dolphin" no nome | Tela "Sobre", fornecedor, contrato | Depende: pergunte ao fornecedor |

Passos:

1. Peça para mim o caminho da pasta do sistema e do atalho que o pessoal usa. Liste as extensões encontradas e quantos arquivos de cada (no PowerShell: `Get-ChildItem -Recurse | Group-Object Extension | Sort-Object Count -Descending`).
2. Leia os primeiros bytes dos arquivos grandes para identificar o formato: `SQLite format 3`, `Standard Jet DB` (Access), primeiro byte `0x03`/`0x83`/`0x30` (dBase), cabeçalho Firebird/InterBase, Paradox, e assim por diante.
3. Procure a **conexão**: arquivos `.ini`, `.cfg`, `.udl`, `.xml` com `Database=`, `DSN=`, `Server=`; fontes ODBC no Windows (`odbcad32`, 32 e 64 bits); chaves do Registro do programa.
4. Veja a tela **Ajuda > Sobre** do sistema e pergunte quem mantém o sistema (fornecedor ou servidor da prefeitura). Às vezes o fornecedor entrega um export pronto.

**Produto da fase:** uma "ficha da origem" curta: tecnologia confirmada (com a prova), onde os dados estão, como conectar, volume aproximado (tabelas e linhas), codificação de texto (quase sempre Windows-1252 em sistemas antigos) e o caminho de extração escolhido.

## Fase 2. Extrair (sem mexer na origem)

Escolha o caminho pela ficha da origem. Em todos, a saída é a mesma: **um CSV por tabela**, em **UTF-8**, separador `;`, com cabeçalho, aspas onde precisar, numa pasta datada fora do Git.

- **A. Banco relacional por trás do sistema** (Firebird, Paradox, dBase, Access, SQL Server): exporte cada tabela inteira, sem filtro.
  - Firebird: `isql` ou FlameRobin/DBeaver, com usuário só de leitura, numa cópia do `.fdb` com o sistema fechado.
  - dBase/Paradox: Python (`dbfread` para `.dbf`; `pypxlib` ou ODBC para Paradox) ou DBeaver.
  - Access: DBeaver (driver UCanAccess) ou `mdbtools`.
  - SQL Server: `bcp` ou DBeaver.
- **B. Dolphin Smalltalk com os dados dentro da imagem ou em `.stb`:** só o próprio Dolphin lê esses objetos com segurança. Numa **cópia** da imagem, abra um Workspace e escreva um script que percorre as coleções do sistema e grava CSV. Primeiro descubra as classes (Class Browser) e onde ficam as coleções (variáveis globais, classe "Repositório"/"Sistema"). Esqueleto, a ajustar aos nomes reais:

  ```smalltalk
  | arq |
  arq := FileStream write: 'C:\migracao-legado\chamados.csv' text: true.
  [ arq nextPutAll: 'numero;aberto_em;setor;descricao'; cr.
    Chamado allInstances do: [:c |
        arq nextPutAll: c numero printString; nextPut: $;;
            nextPutAll: c dataAbertura printString; nextPut: $;;
            nextPutAll: (c setor ifNil: ['']); nextPut: $;;
            nextPutAll: ((c descricao ifNil: ['']) copyReplaceAll: ';' with: ','); cr ] ]
      ensure: [ arq close ].
  ```

  Se o sistema usa o pacote de banco do Dolphin (classes `DBConnection`, ODBC), os dados estão num banco externo: volte para o caminho A.
- **C. DolphinDB:** `saveText(tabela, "caminho.csv")` para cada tabela.
- **D. Sem acesso aos dados:** use os relatórios e as exportações do próprio sistema (Excel, CSV, PDF). É o último recurso, porque costuma perder campos e histórico.

Ao terminar, registre num arquivo `extracao.txt` na pasta datada: data e hora, de onde veio, **quantas linhas cada tabela tem na origem** (contadas na origem, não no CSV) e o SHA-256 de cada CSV. É a base da conferência da Fase 6.

**Produto da fase:** a pasta com os CSVs, o `extracao.txt` e a confirmação de que a contagem do CSV bate com a da origem.

## Fase 3. Entender e mapear

1. **Perfil de cada coluna da origem:** tipo aparente, % de vazios, nº de valores distintos, mínimo e máximo, 5 exemplos, valores estranhos. Com isso, monte o **dicionário de dados da origem** (o que cada tabela e coluna significa). O que não der para deduzir, vira pergunta para mim.
2. **Tabela de-para** (um arquivo `mapeamento.md`, este pode ir para o Git porque não tem dados): para cada coluna de destino, a coluna de origem, a transformação e o que fazer quando o valor não serve.

   | Tabela.coluna no Helplixo | Origem | Transformação | Se não servir |
   |---|---|---|---|
   | `chamado.numero` | `OS.NUM_OS` | texto, sem zeros à esquerda | rejeitar a linha |
   | `chamado.urgencia` | `OS.PRIORIDADE` | 1→Urgente, 2→Alta, 3→Normal, 4→Baixa | Normal + nota na observação |

3. **Traduza os tipos** com estas regras:

   | Origem | PostgreSQL do Helplixo | Cuidado |
   |---|---|---|
   | Texto (`VARCHAR`, `CHAR`, `String`, `Symbol`) | `text` | tirar espaços das pontas (`CHAR` vem com espaços à direita); converter Windows-1252 → UTF-8 |
   | Data (`DATE`, `TDate`, Smalltalk `Date`) | `date` | `30/12/1899` é a "data zero" do Delphi = vazio; `00/00/0000` = vazio; ano com 2 dígitos: decidir o século |
   | Data e hora (`TIMESTAMP`, `TDateTime`, `TimeStamp`) | `timestamp` (sem fuso, horário de São Leopoldo) | o Helplixo guarda hora local; não converter para UTC |
   | Lógico (`S/N`, `T/F`, `1/0`, `true/false`) | `boolean` | listar todos os valores que aparecem antes de mapear |
   | Número com vírgula, dinheiro | `numeric(14,4)` no estoque; **texto** em `maquina.valor` e `conserto.custo` (o Helplixo guarda "R$ 5.480,00") | não confundir `1.234,56` com `1.234` |
   | Código interno (inteiro, autoincremento) | quase sempre **não** vai para o Helplixo | guardar no de-para (`legado.de_para`) para ligar tabelas |
   | Memo, BLOB de texto, RTF | `text` | RTF: converter para texto simples |
   | BLOB de arquivo (foto, PDF) | tabela `arquivo` (Fase 5) | calcular SHA-256 |
   | Objeto composto (Smalltalk) | uma ou mais tabelas | uma coleção dentro do objeto vira tabela filha |

**Produto da fase:** dicionário da origem, `mapeamento.md` preenchido e a lista de perguntas.

## Fase 4. Lógica de mapeamento para as tabelas do Helplixo

A ordem de carga respeita as chaves estrangeiras. Carregue nesta ordem e confira cada regra antes de inserir.

| Ordem | Tabela | Chave | Regras que a origem precisa cumprir |
|---|---|---|---|
| 1 | `usuario` | `login` | Só quem vai **usar** o Helplixo. Login em minúsculas, `^[a-z][a-z0-9._-]{2,29}$`. `cargo` ∈ `Triagem`, `Técnico`, `Chefe de TI`. `senha_hash` nulo e `trocar_senha` verdadeiro. Técnicos antigos que saíram **não** viram usuário: o nome fica como texto no chamado. |
| 2 | `cadastro` | (`lista`, `nome`) | `lista` ∈ `setor`, `problema`, `area`, `ocorrencia`. Tire os valores distintos dos chamados antigos, normalize (espaços, maiúsculas) e una os repetidos (o índice recusa o mesmo nome com outras maiúsculas). Valores que não se usam mais entram com `ativo = false`. |
| 3 | `maquina` | `n_semin` | `n_semin` em maiúsculas, `^[A-Z]{2}[0-9]{1,4}$` (não tirar zeros: `IM04` é diferente de `IM4`). `patrimonio` obrigatório e único. `tipo`, `local` e `situacao` obrigatórios; situação nos valores do Helplixo (`Em uso`, `Reserva`, `Em manutenção`, `Aguardando baixa`). `garantia_ate` ≥ `data_compra`. Máquina baixada: preencher `baixa_motivo`, `baixa_dia`, `baixa_quem`. |
| 4 | `software`, `conserto` | `id` gerado | `software.categoria` ∈ `comercial`, `pmsl`; sem repetir (`n_semin`, `categoria`, `nome`). `conserto.data` e `defeito` obrigatórios. |
| 5 | `registro_cadastro` | `id` gerado | Uma linha por máquina: `tipo = 'Cadastro'`, texto "Importada do sistema legado em DD/MM/AAAA", `quem = 'migracao'`. Se a origem tiver histórico de alterações, cada alteração vira uma linha. |
| 6 | `chamado` | `numero` | **Mantenha o número antigo.** O Helplixo dá ao próximo chamado o maior número + 1, então a numeração continua sozinha. `status` ∈ `Aberto`, `Em andamento`, `Fechado`. `urgencia` ∈ `Baixa`, `Normal`, `Alta`, `Urgente`. `setor`, `contato`, `problema`, `descricao`, `area`, `ocorrencia` e `aberto_em` obrigatórios: vazio vira "(não informado no legado)", cadastrado como inativo. `n_semin` precisa existir em `maquina`; se não existir, fica nulo e o código antigo vai para `observacao` ("Máquina no legado: XX123"). Campos `fechado_*` só quando `Fechado`. `registrado_por = 'migracao'`. |
| 7 | `anotacao` | `id` gerado | `texto`, `em` e `tecnico` obrigatórios; o chamado precisa existir. Histórico do chamado antigo vira anotações em ordem de data. |
| 8 | `pausa_chamado` | `id` gerado | Só se a origem tiver pausas. No máximo uma pausa aberta por chamado. |
| 9 | `prazo_resultado` | `numero` | **Decidido em 14/12/2026: não preencher para chamados antigos**, porque o prazo (SLA) não existia na época e distorceria os números. |
| 10 | `movimentacao` | `id` gerado | `de` ≠ `para`; `motivo`, `quando`, `tecnico` obrigatórios; `chamado` opcional, mas, se vier, precisa existir. |
| 11 | `contato_interno`, `contato_externo` | `id` gerado | Interno: `nome`, `setor`, `ramal` obrigatórios. Externo: `categoria`, `empresa`, `servico` obrigatórios; `vence` é data. |
| 12 | `marcacao` | `id` (`ev-N`) | Gere o id com `'ev-' \|\| nextval('marcacao_numero')`. `repete` ∈ vazio, `semanal`, `mensal`, `anual`. |
| 13 | `estoque_item`, `estoque_compativel` | `codigo` | Nome único sem diferenciar maiúsculas. `criado_por = 'migracao'`. |
| 14 | `estoque_saldo` + `estoque_movimento` | (`codigo`, `deposito`) | Como a `CargaInicial` faz: o saldo de hoje entra como **um movimento `Saldo inicial`** por item, no `Depósito da TI`, com `valor_unitario` = custo médio. A linha de `estoque_saldo` tem que bater com a soma dos movimentos. O histórico antigo de entradas e saídas **não** é recriado como movimento (se precisar consultar, fica num relatório à parte). |
| 15 | `arquivo` (+ arquivos na pasta) | `id` uuid | `dono` ∈ `chamado`, `maquina`; `tamanho` > 0; `hash` SHA-256; o arquivo vai para `helplixo.anexos.pasta` com o id como nome (ou para `arquivo_conteudo` na nuvem). |
| 16 | `evento` | `id` gerado | Uma linha por carga, resumindo o que entrou (ex.: "carregou 41.237 chamados do legado"). |

Não migram: `sessao`, `chave_edicao`, `tentativa` (são do funcionamento do sistema). `pasta`, `processo` e `anexo` (Processos) só se o sistema antigo tiver algo equivalente.

Colunas `generated always as identity` (os `id` numéricos): não reaproveite o código antigo. Deixe o banco gerar e guarde a ligação em `legado.de_para (tabela, id_antigo, id_novo)` para achar o pai das tabelas filhas.

Se a origem tiver uma informação importante que **não cabe** em nenhuma coluna do Helplixo: primeiro tente `observacao`. Se for algo que as pessoas vão consultar ou filtrar, proponha uma migração **V11** (coluna ou tabela nova), espere minha aprovação e crie antes da carga.

## Fase 5. Limpar e carregar (scripts)

Trabalhe num esquema separado, `legado`, no mesmo banco. Ele é andaime: não faz parte do produto, não entra no Flyway e é apagado no fim.

Crie os scripts em `web/servidor/migracao-legado/` (estes vão para o Git; os dados não):

| Script | O que faz |
|---|---|
| `01_bruto.sql` | Cria o esquema `legado`, uma tabela `legado.bruto_<nome>` por CSV, **todas as colunas `text`** (assim nada é recusado na entrada), e as tabelas `legado.de_para` e `legado.rejeitado (tabela, chave, motivo, linha jsonb)`. |
| `02_importar.ps1` | Lê a pasta datada (caminho por parâmetro, nunca fixo no script) e roda `\copy legado.bruto_<nome> from '...' with (format csv, header true, delimiter ';', encoding 'UTF8')`. Senha só pela variável `PGPASSWORD` do terminal. |
| `03_limpar.sql` | Cria `legado.pronto_<tabela>` com os dados já no formato do Helplixo: espaços tirados, datas convertidas (data zero vira nulo), lógicos convertidos, códigos traduzidos pelo de-para, repetidos unidos. Toda linha que falha numa regra da Fase 4 vai para `legado.rejeitado` com o motivo. |
| `04_conferir_antes.sql` | Consultas que **precisam voltar vazias**: chave repetida, obrigatório vazio, valor fora da lista, filho sem pai, data no futuro. Se alguma voltar com linha, pare e me mostre. |
| `05_carregar.sql` | Uma **transação só** (`begin; ... commit;`), na ordem da Fase 4, `insert into public.<tabela> select ... from legado.pronto_<tabela>`. Qualquer erro desfaz tudo. |
| `06_conferir_depois.sql` | As conferências da Fase 6. |
| `07_apagar_andaime.sql` | `drop schema legado cascade;` (só com minha ordem, depois da conferência aprovada). |

Ordem de execução no **banco real**:

1. Backup (`pg_dump`) e guarde fora do repositório.
2. Crie as tabelas **só com o Flyway**, sem subir o servidor (Flyway CLI apontando para `db/migracao` e para a URL do banco; o `pom.xml` ainda não tem o plugin do Flyway para Maven), para a `CargaInicial` não encher o banco com os dados de exemplo. Outra opção é acrescentar ao servidor uma chave (ex.: `helplixo.carga-inicial=false`) que desliga a `CargaInicial`; proponha e espere aprovação.
3. Rode os scripts 01 a 06. Primeiro **num banco de teste** (Docker), quantas vezes for preciso; no banco real, uma vez.
4. Suba o servidor e confira pelas telas (Fase 6).
5. Com a conferência aprovada, rode o 07.

## Fase 6. Conferir

Uma carga só está pronta quando todas as conferências fecham:

1. **Contagem:** para cada tabela, `linhas na origem = carregadas + rejeitadas`. Mostre numa tabela.
2. **Rejeitados:** lista agrupada por motivo, com exemplos, para eu decidir o que corrigir (na origem, no de-para ou aceitando a perda).
3. **Somas de controle:** soma de quantidades do estoque, total de chamados por status e por ano, número de máquinas por situação, na origem e no Helplixo.
4. **Integridade:** nenhum filho sem pai; `estoque_saldo.quantidade` = soma dos movimentos de cada item; nenhum chamado `Fechado` sem `fechado_em`.
5. **Amostra a olho:** sorteie 20 chamados e 10 máquinas e compare campo a campo, tela do sistema antigo × tela do Helplixo.
6. **Uso:** abra o Helplixo, registre um chamado novo e confira que o número veio depois do maior número antigo; busque uma máquina antiga e veja os chamados dela.

**Produto da fase:** um relatório curto (`relatorio-carga.md`, sem dados pessoais) com as contagens, os rejeitados por motivo, as decisões tomadas e a data da carga.

## Ao terminar cada sessão de trabalho

- Atualize `web/PROXIMOS-PASSOS.md` com o que foi feito e o que falta da migração.
- Faça commit dos scripts e do `mapeamento.md`, conferindo antes que nenhum dado real ou senha está nos arquivos.
- Termine as mensagens de commit com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
