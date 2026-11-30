# Helplixo Web: próximos passos

Pausa em 25/11/2026. Este arquivo diz onde paramos e o que fazer ao voltar.

> **Onde o projeto mora agora (26/11/2026):** na pasta `web/` do repositório `magnobraccini/Helplixo`, branch `helplixo-web`, com todo o histórico trazido por `git subtree`. O código Swing do Helplixo atual continua fora de `web/`, sem mudanças. O repositório local `C:\Users\magnoC.dgi\Projetos\Helplixo-Web` ficou só como cópia de segurança. Os caminhos citados abaixo (como `servidor/`) são relativos a `web/`.

## Onde paramos

- A maquete está aprovada e publicada (v32): https://claude.ai/artifact/YKUfPne25G3Kt8vu67gsUd
- As regras de negócio estão no documento: https://claude.ai/artifact/5rud8uZ6ugMsvGSfwDCoaz
- O projeto web começou nesta pasta. Só existe o esqueleto do servidor:
  - `servidor/pom.xml` (Spring Boot 3.5.0, Java 21)
  - `servidor/src/main/java/helplixo/web/HelplixoWebApplication.java`
  - `servidor/src/main/resources/application.properties`
- Nada foi compilado, testado nem enviado ao Git ainda.

## Antes de continuar (com você)

1. Instalar o **Node.js LTS** pelo site oficial (nodejs.org). Depois, conferir num terminal novo:
   `node -v` e `npm -v`.
2. ✅ O Maven baixa dependências pela rede da prefeitura sem problema.

## Passo a passo do servidor

Feito em 26/11/2026 (ainda sem commit):

1. ✅ **Git**: repositório iniciado (branch `main`) com `.gitignore` (target, node_modules, arquivos de senha e `.env`).
2. ✅ **Chamados**: `Chamado`, `StatusChamado` e os 11 chamados de teste da maquete em `src/main/resources/dados-teste/chamados.json`.
3. ✅ **API de chamados**: `GET /api/chamados?de=&ate=&status=` (sem datas = últimos 30 dias, filtro no servidor), `GET /api/chamados/{n}`, `GET /api/saude`.
4. ✅ **Testes**: 8 testes passando (`mvn test` na pasta `servidor`).

5. ✅ **Atualizar chamado**: `POST /api/chamados/{n}/resultado` com o formulário único (status, anotação, data e hora, técnico). Anotação obrigatória só para fechar; reabrir guarda o fechamento anterior no andamento; fora do expediente só avisa. Erros de regra voltam como 422 `{"erros": [...]}`. 18 testes passando. Falta: movimentação de equipamento junto do fechamento e a permissão por perfil (depois do login).

A seguir:

6. ✅ **Processos** (só leitura): lê `folders.json` e `processes/*.json` no formato do Helplixo atual. `GET /api/processos/arvore`, `GET /api/processos/{id}` (com o caminho de pastas) e `GET /api/processos?q=` (ignora acentos). Amostra em `src/main/resources/dados-teste/helplixo`; para ler a cópia de teste, mudar `helplixo.dados.processos` no `application.properties` (nunca a pasta da rede). 27 testes passando. Falta: criar e editar processos, anexos e processos parecidos.
7. ✅ **Senha de edição** conferida no servidor, vinda da variável de ambiente `HELPLIXO_SENHA_EDICAO` (nunca no código nem no Git; sem a variável, o modo edição fica desligado). `POST /api/edicao/entrar` dá uma chave de edição de 8 horas, `POST /api/edicao/sair`, `GET /api/edicao`. As ações de edição vão mandar a chave no cabeçalho `X-Chave-Edicao`. 5 erros seguidos: espera de 1 minuto. 36 testes passando.
8. ✅ **Inventário (leitura)**: as 14 máquinas da maquete em `dados-teste/maquinas.json`. `GET /api/inventario/resumo`, `GET /api/inventario?q=` (pelo menos 2 letras; Nº Semin exato primeiro; até 20 resultados) e `GET /api/inventario/{nSemin}` (ficha com Office, garantia e histórico de consertos e chamados). 44 testes passando.
9. ✅ **Inventário (edição)**: `POST /api/inventario` (adicionar), `PUT /api/inventario/{nSemin}` (editar; Nº Semin e patrimônio nunca mudam; o que mudou vai para o histórico), `POST /api/inventario/{nSemin}/movimentacoes`, `POST` e `DELETE /api/inventario/{nSemin}/baixa`. Adicionar, editar e baixa exigem a chave de edição; quem fez vem do cabeçalho `X-Usuario` até existir o login. 55 testes passando. Falta: adicionar software à máquina e a movimentação junto do fechamento do chamado.
10. ✅ **Contatos**: `GET /api/contatos/internos` (filtros secretaria, andar, ordem e busca) e `GET /api/contatos/externos` (categoria, situação do contrato, em ordem de vencimento), com as opções dos filtros tiradas dos próprios contatos. Cadastro com a chave de edição; ramal repetido é aceito e avisa com quem é compartilhado. 62 testes passando.
11. ✅ **Calendário**: `GET /api/calendario?de=&ate=&tipos=&q=` (ocorrências dia a dia, com períodos e repetição semanal, mensal ou anual com fim), `POST /api/calendario` (Aviso: qualquer cargo; o resto: modo edição), `DELETE /api/calendario/{id}` (autor ou cargo acima no mesmo setor), `GET /api/calendario/lembretes`. Feriados, contratos (Contatos) e garantias (Inventário) entram sozinhos. Quem marca vem dos cabeçalhos `X-Usuario` e `X-Cargo` até existir o login. 73 testes passando.
12. ✅ **Registrar chamado** (27/11/2026): `GET /api/chamados/opcoes` (próximo número e as listas do formulário, em `dados-teste/opcoes-chamado.json`, que são exemplos) e `POST /api/chamados` (só Triagem e Chefe de TI; a Triagem não escolhe técnico; Nº Semin obrigatório salvo "Sem máquina", a máquina existe e não está baixada; setor, contato, problema e descrição obrigatórios; listas conferidas; nasce Aberto com o próximo número e guarda quem registrou em `registradoPor`). Quem registra vem de `X-Usuario` e `X-Cargo` até existir o login. 79 testes passando.
13. ✅ **Assumir e trocar técnico** (27/11/2026): `POST /api/chamados/{n}/assumir` (só chamado Aberto; quem assume vira o técnico e o chamado passa a Em andamento) e `PUT /api/chamados/{n}/tecnico` (`{"tecnico": "Diego"}`, vazio = sem técnico; não vale para fechados). Só Técnico e Chefe de TI. As duas ações entram no andamento com quem fez e quando ("Assumiu o chamado.", "Técnico: Diego → Magno."). 84 testes passando.
14. ✅ **Movimentação no fechamento e lista de movimentações** (27/11/2026): o formulário de Resultado (`POST /api/chamados/{n}/resultado`) aceita `"movimentacao": {"nSemin", "destino", "motivo"}` (data, hora e técnico são os do formulário; a movimentação fica ligada ao chamado). Tudo é conferido antes de gravar: com um erro, nem o chamado nem a máquina mudam. `GET /api/inventario/movimentacoes?de=&ate=&q=` lista todas (sem datas: 30 dias; busca sem acento). 5 movimentações de exemplo em `dados-teste/movimentacoes.json` (sem chamado ligado quando o da maquete não existe nos dados). 88 testes passando.
15. ✅ **Adicionar software** (27/11/2026): `POST /api/inventario/{nSemin}/softwares` com a chave de edição: `{"categoria": "comercial" | "pmsl", "nome", "licenca", "tipo", "linguagem"}`. Nome obrigatório e sem repetir na máquina (sem ligar para maiúsculas); tipo de licença OEM, Volume, Assinatura ou Gratuito; licença e linguagem vazias viram "—". Entra no histórico da máquina com quem fez. 91 testes passando.
16. ✅ **Processos parecidos** (30/11/2026): `GET /api/processos/parecidos?texto=` (a tela manda problema e descrição do chamado). Regra de negócio: pelo menos 2 palavras em comum com o título e as pastas do processo. Compara sem acento, ignora palavras curtas e muito comuns ("para", "solicito"…) e casa palavras pelas 5 primeiras letras ("impressora" e "impressão"). Devolve até 3, com as palavras em comum escritas como no chamado. O "mapa por categoria" da maquete (lista fixa de demonstração) ficou de fora. 94 testes passando.
17. ✅ **Criar e editar processos** (30/11/2026, decisão: **na memória** até concluir os testes; os arquivos do Helplixo atual nunca são alterados). Com a chave de edição: `POST /api/processos/pastas`, `POST /api/processos`, `PUT /api/processos/{id}` (blocos do Helplixo atual; título obrigatório e sem repetir na pasta; link e imagem pedem endereço), `POST /api/processos/{id}/anexos` (limites da tabela das regras; programas só dentro de .zip; ficha com tamanho, hash SHA-256 e quem enviou). Sem chave: `GET /api/processos/{id}/anexos`, `GET .../anexos/{anexo}` e `GET /api/processos/imagem?caminho=` (imagens da pasta de dados, sem deixar sair dela). 100 testes passando.
18. ✅ **Login** (30/11/2026, decisão: usuário e senha do próprio app). `POST /api/sessao/entrar` → chave de 8 horas (no corpo e num cookie HttpOnly/SameSite=Strict, para imagens e downloads); `GET /api/sessao`, `POST /api/sessao/sair`, `POST /api/sessao/senha` (trocar a própria senha, mínimo 8 letras), `GET /api/usuarios/tecnicos`. Senhas só como hash BCrypt; 5 erros seguidos no mesmo usuário fazem esperar 1 minuto; a mesma mensagem para usuário inexistente e senha errada. Sem sessão, só `/api/saude` e a entrada respondem (401 no resto). Com sessão, `X-Usuario` e `X-Cargo` vêm da sessão: o navegador não consegue se passar por outro cargo. Usuários de teste em `dados-teste/usuarios.json` (lucia, magno, diego, rafael); a senha inicial vem de **`HELPLIXO_SENHA_INICIAL`** (sem ela, ninguém entra). Por enquanto na memória. 105 testes passando.

Pendências do servidor (atualizado em 30/11/2026; as outras já foram feitas, itens 12 a 16): criar e editar processos com anexos; login (trocar os cabeçalhos `X-Usuario`/`X-Cargo` e aplicar as permissões por perfil); banco de dados no lugar dos arquivos de teste.

## Passo a passo das telas (depois do Node)

1. ✅ Criar `telas/` com React + TypeScript (Vite 8, React 19, TypeScript 7). Proxy de `/api` para `http://localhost:8080` (conferido com o servidor no ar). Testes com Vitest + Testing Library + jsdom: 2 testes passando (`npm test` na pasta `telas`). Cópias da maquete v32 e das regras em `docs/` (sem a senha de teste da maquete).
2. ✅ **Tema e estrutura** (26/11/2026):
   - Tokens `--c-...` copiados das linhas 14 e 15 da maquete (`telas/src/estilos/tokens.css`). Um teste confere que continuam idênticos.
   - Menu lateral com emojis, capa ilustrada por aba (gerada a partir do SVG da maquete em `CenasCapa.tsx`, sem balão de fala; no escuro usa a paleta noturna), topo com caminho, `Você: <perfil>` e sino.
   - Configurações: tema Claro/Escuro/Sistema (salvo em `localStorage`, chave `helplixo-tema`) e interruptor do Modo Edição. A senha vai para `POST /api/edicao/entrar`; a tela guarda só a chave de 8 horas (`sessionStorage`), confere a chave ao abrir e desliga sozinha quando ela vence.
   - 13 testes passando (`npm test`).
   - Provisório: o perfil é fixo em "Triagem" até existir o login; o sino ainda não tem notificações (entram com Chamados e Calendário); a busca única (Ctrl K) e o número de abertos ao lado de "Chamados" ficam para as telas que os alimentam.
3. ✅ **Chamados** (27/11/2026), ligada a `GET /api/chamados`, `GET /api/chamados/{n}`, `POST /api/chamados/{n}/resultado` e `GET /api/inventario/{nSemin}`:
   - Lista: abas de status com contagem, filtros (período no servidor; secretaria, técnico e busca na tela), linha que abre a descrição e a última atualização, "Ver detalhes" e "Atualizar", Nº Semin clicável (leva ao Inventário), `↺` (outros chamados da máquina nos últimos 7 dias) e `Min.` colorida pela regra.
   - Ficha: abas Dados → Resultado → Histórico da máquina; formulário único de Resultado (o servidor confere as regras; a tela mostra os erros 422 e a "Conferência do horário"); andamento e "Atendido".
   - O chamado aberto, a aba e o que foi digitado continuam iguais ao trocar de seção.
   - 37 testes passando. Contrato conferido com o servidor no ar (lista, 422, 404 e ficha da máquina).
   - Ficou para depois (pendências do servidor ou fora da lista desta etapa): registrar chamado, assumir, trocar técnico na linha, PDF e Excel, movimentação junto do fechamento, processos parecidos. Técnicos fixos (Magno, Diego, Rafael) até existir o cadastro de usuários.
4. ✅ **Início** (27/11/2026): data por extenso e saudação; resumo; aviso urgente do calendário no topo; 4 cards clicáveis (Abertos, Em andamento, Esperando há mais tempo — só abertos e sem não computáveis —, Fechados hoje + média de 30 dias); "Precisa de atenção"; "Sem técnico" (Triagem) ou "Com você"; Hoje/Amanhã do calendário; "Continue de onde parou" (chamados abertos por último, guardados neste computador em `helplixo-recentes`).
   - Os abertos e em andamento vêm sem limite de data (`status=` no servidor), para nenhum chamado antigo ficar de fora.
   - O filtro da lista de Chamados agora fica no App: os cards abrem a lista já filtrada.
   - 50 testes passando. Conferido com o servidor no ar.
   - Provisório: "você" é a pessoa da maquete para o perfil (Triagem = Lúcia) até existir o login.
5. ✅ **Inventário** (27/11/2026): busca com mínimo de 2 letras (resumo e "Vistas recentemente" sem busca); ficha com as 4 abas (Identificação e configuração, Informações de compra, Softwares instalados com a faixa do Office, Consertos e histórico com link para o chamado); adicionar e editar máquina e dar/desfazer baixa no modo edição (chave e `X-Usuario` nos cabeçalhos); registrar movimentação (sem modo edição). O Nº Semin dos chamados abre a ficha.
   - 58 testes passando. Contrato conferido com o servidor no ar (busca, ficha, 403 sem chave, edição com chave, movimentação, 422 da baixa com chamado aberto).
   - Ficou para depois (precisam do servidor): aba "Movimentações" com a lista do período (não há endpoint que liste todas) e "Adicionar software" (pendência). Setores e locais fixos da maquete até existir um cadastro.
6. ✅ **Processos** (27/11/2026, só leitura como o servidor): árvore de pastas com total, abrir/fechar, "Abrir todas"/"Fechar todas"; busca pelo servidor (sem acento) mostrando só o caminho até os achados; o processo abre ao lado, em painel com rolagem própria, com pasta, responsável, data, tags, e o índice "Neste processo" que acompanha a rolagem; blocos do Helplixo atual (títulos, parágrafos, listas, código, avisos, imagem, link, passos do formato antigo); caminhos de pasta são copiados (o navegador não abre pastas locais). Entra em "Continue de onde parou".
   - 70 testes passando. Conferido com o servidor no ar.
   - Ficou para depois (pendências do servidor): criar/editar processos e pastas, anexos e imagens (a imagem aparece como espaço reservado com a legenda), processos parecidos.
7. ✅ **Contatos** (27/11/2026): Internos e Externos trocando com um clique (com a contagem); filtros no servidor (secretaria, andar, ordem; serviço e situação do contrato) com as opções que o servidor manda; contrato com cor (vencido, vence em até 60 dias, em dia); "Novo contato" no modo edição, avisando com quem o ramal é dividido; a lista recarrega na hora.
8. ✅ **Calendário** (27/11/2026): visões Dia, Semana, Mês e Agenda; "Hoje", ‹ e ›; busca; agendas por tipo que ligam e desligam; fins de semana opcionais; expediente 8h–14h destacado e a linha da hora atual; clicar num horário da Semana/Dia marca ali; detalhe com repetição, descrição, autor e "Entrou sozinho" para os automáticos; remover só o próprio cargo ou um cargo acima no mesmo setor (`X-Cargo`); "Novo aviso" para todos e "Nova marcação" no modo edição (`X-Usuario`/`X-Cargo`/chave). Lembretes no sino (`/api/calendario/lembretes`, a cada minuto), com contador e "Marcar todas como lidas".
   - 92 testes passando. Contrato de Contatos e Calendário conferido com o servidor no ar (403 sem chave, 201 com chave, aviso da Triagem, manutenção recusada sem modo edição, remoção).
   - Decidido (27/11/2026): o formulário de marcação não terá a caixa "Urgente" (a maquete não tem; o servidor aceita, mas fica sem uso pela tela).
9. ✅ **Busca única** (27/11/2026): Ctrl K (ou "Buscar" na lateral) abre a janela da maquete com Chamados, Máquinas, Processos, Contatos internos e externos (até 5 por grupo; 3 sem texto). Chamados dos últimos 90 dias filtrados na tela; o resto vem do servidor (`/api/inventario`, `/api/processos`, `/api/contatos/...`) a partir de 2 letras, esperando parar de digitar. Escolher um item abre o chamado, a máquina, o processo ou os Contatos já filtrados. 98 testes passando; conferido com o servidor no ar.
10. ✅ **PDF e Excel dos chamados** (27/11/2026): caixas para marcar chamados (e "todos da lista"), "Gerar PDF dos selecionados" e "Gerar PDF" na ficha. A prévia mostra a ficha de cada chamado (com o equipamento vindo do Inventário); "Baixar PDF" abre a impressão do navegador, onde se escolhe "Salvar como PDF" (sem biblioteca nova). Na impressão só as folhas saem, uma por página. "Lista em Excel" baixa um `.csv` com `;` e acentos certos, que o Excel abre direto. 103 testes passando.
11. ✅ **Ferramentas** (27/11/2026): aviso de que o navegador só copia o comando e a lista com nome, descrição, comando e "Copiar" (avisa se o navegador recusar a cópia). As 3 ferramentas são **exemplos** da maquete; as reais entram editando `telas/src/ferramentas/lista.ts` (o arquivo explica como). 106 testes passando.
12. ✅ **Registrar chamado** (27/11/2026): botão na barra dos status (Triagem e Chefe de TI) e, para o Técnico, o aviso de quem registra. O formulário da maquete mostra o próximo número, a data e a hora; o Nº Semin procura no Inventário (sugestões a partir de 2 letras e "✓ tipo modelo · local" quando acha) e completa setor, contato e e-mail; "Sem máquina" libera o setor à mão; o técnico só aparece para o Chefe. Os erros vêm do servidor. Ao registrar, a lista volta para Abertos e avisa. 111 testes passando.
13. ✅ **Assumir e trocar técnico** (27/11/2026): Técnico e Chefe de TI veem o técnico como lista na própria linha (menos nos fechados) e "Assumir chamado" na ficha dos abertos; a Triagem só lê. O perfil vem do login (item 18). 117 testes passando.
14. ✅ **Movimentação no fechamento e aba Movimentações** (27/11/2026): Técnico e Chefe de TI veem "Houve movimentação de equipamento" no Resultado (a máquina do chamado já vem sugerida; destino e motivo obrigatórios). O Inventário ganhou as abas "Máquinas | Movimentações": período, busca no servidor e a tabela da maquete, com o Nº Semin abrindo o histórico da máquina e o número abrindo o chamado. 121 testes passando.
15. ✅ **Adicionar software** (27/11/2026): no modo edição, a aba "Softwares instalados" ganhou o formulário da maquete (categoria comercial ou PMSL; licença e tipo, ou linguagem). Depois de adicionar, limpa o nome e mantém a categoria. 123 testes passando.
16. ✅ **Processos parecidos** (30/11/2026): quadro na ficha do chamado (fora da aba Histórico), com caminho e palavras em comum; clicar abre o processo. 125 testes passando.
17. ✅ **Editor de processos** (30/11/2026): no modo edição, "Nova pasta" e "Novo processo" na barra e "Editar" no processo aberto. O editor tem título, pasta, responsável, tags, descrição e os blocos (tipo, texto ou endereço, subir, descer, remover); anexos depois de salvar, e "Usar no conteúdo" para imagens. A leitura mostra as imagens de verdade e a lista de anexos. "Virar processo" na ficha do chamado (Técnico e Chefe de TI) abre o editor com um rascunho (problema, pedido, andamento e solução). 132 testes passando.
18. ✅ **Tela de entrada** (30/11/2026): usuário e senha antes do sistema; a chave fica só até fechar o navegador (`sessionStorage`), nunca a senha; todo pedido manda a chave; se o servidor responder 401, volta para a entrada. Perfil e nome vêm do login, e os técnicos vêm do servidor. "Sair" nas Configurações. O `?perfil=` do endereço deixou de existir. 135 testes passando.

## O que falta (precisa de decisão ou do servidor)

- Servidor: banco de dados (Supabase); tela para trocar a própria senha (o servidor já aceita).
- Banco (30/11/2026): esquema pronto em `servidor/src/main/resources/db/migracao/V1__esquema_inicial.sql` (todas as tabelas, RLS ligado sem políticas: só o servidor acessa). **Falta criar o projeto "helplixo" no Supabase** (a criação foi barrada pela proteção do Claude Code por ser ação externa com possível custo: precisa da sua autorização), aplicar a migração e trocar os repositórios da memória pelo banco. Esta máquina não tem Docker, por isso não dá para rodar o Supabase local. Depois dos testes: publicar (Vercel ou outro serviço).

## Regras que continuam valendo

- Nunca alterar, mover ou apagar as pastas de dados (data, processos, ramais, config, backups).
- Na pasta de rede, só o `.jar` pode ser trocado, e só depois da sua confirmação.
- Senhas nunca vão para o Git.
