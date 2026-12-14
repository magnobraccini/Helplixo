# Helplixo Web: o que pode dar errado e para onde crescer

07/12/2026. Duas partes: **(A)** o que um usuário pode tentar, de propósito ou sem querer, para gerar erro, e como o sistema responde; **(B)** a projeção de novas funções, usando o SAP como referência, mas só no tamanho que uma equipe de TI de prefeitura precisa.

---

## A. O que o usuário pode tentar (e o que acontece)

Legenda: ✅ já estava protegido · 🆕 protegido nesta etapa (item 25 do `PROXIMOS-PASSOS.md`) · ⏳ fica para depois.

### Chamados

| Tentativa | O que acontece |
|---|---|
| Clicar duas vezes em "Salvar" ou "Registrar" | ✅ A tela desliga o botão enquanto envia. 🆕 No servidor, a "trava do chamado" faz o segundo pedido esperar e reler o chamado já atualizado. |
| Dois técnicos assumem o mesmo chamado ao mesmo tempo | 🆕 Um assume; o outro recebe "Só dá para assumir um chamado Aberto. Este está em andamento." Antes, o segundo trocava o técnico e apagava a anotação do primeiro. |
| Dois técnicos anotam ou fecham o mesmo chamado juntos | 🆕 As duas anotações ficam. Quem fecha depois vira anotação de um chamado já fechado, sem apagar o fechamento do outro. |
| Colar um log enorme na descrição ou na anotação | 🆕 Limite de 4.000 letras (descrição, observação, anotação) e 200 (contato, e-mail, técnico), com mensagem dizendo quantas letras tem. Acima de 1 MB, o servidor recusa antes de ler ("O texto enviado é grande demais."). |
| Campos só com espaços | ✅ Os espaços são tirados antes de conferir: conta como vazio. |
| Data no futuro, antes da abertura, ou ano 9999 | ✅ "não pode estar no futuro" (tolerância de 5 min) e "precisa ser depois da abertura". |
| Data escrita errada (`26/11` no lugar de `2026-11-26T10:30`) | ✅ 400 com explicação do formato. 🆕 Também nos filtros da lista (`?de=ontem`). |
| Assumir chamado fechado, trocar técnico de chamado fechado | ✅ Mensagens de regra (422). |
| Triagem escolhendo técnico, Técnico registrando chamado | ✅ Barrado por cargo, e o cargo vem da sessão (não dá para mexer no cabeçalho). |
| Máquina baixada ou inexistente no chamado | ✅ Mensagem pedindo outra máquina ou "Sem máquina". |
| Exportar a lista em Excel com um contato `=HIPERLINK(...)` | 🆕 Texto que começa com `= + - @` vai para o `.csv` com um apóstrofo na frente: o Excel mostra como texto e não executa fórmula. |
| Pedir "desde o início" com anos de chamados | ⏳ Funciona, mas traz tudo de uma vez. Quando passar de alguns milhares de chamados, paginar a lista (decisão sua: hoje a tela oferece "desde o início"). |

### Login, sessão e permissões

| Tentativa | O que acontece |
|---|---|
| Endereço disfarçado (`/%61pi/chamados`, `/api;x=1/chamados`) | ✅ O filtro compara o endereço decodificado. |
| Forjar `X-Usuario`/`X-Cargo` | ✅ Trocados pelos da sessão. |
| Adivinhar senha | ✅ 5 erros = 1 minuto de espera, no banco (vale para todas as cópias do servidor). |
| Login desativado com a sessão aberta | ✅ A sessão para de valer no próximo clique. |
| Senha temporária tentando usar o sistema | ✅ Só a troca de senha é aceita. |
| Chave do modo edição vencida no meio de uma edição | ✅ 403 com mensagem; nada é gravado pela metade. |
| Abrir o Helplixo dentro de outro site (clickjacking) | 🆕 `X-Frame-Options: DENY` e `frame-ancestors 'none'`. |
| Injetar script (XSS) | ✅ React escapa o texto. 🆕 Política de conteúdo (CSP): o navegador só roda scripts do próprio Helplixo. |
| Dados de chamados no cache de um computador compartilhado | 🆕 Respostas da API com `Cache-Control: no-store`. |

### Anexos

| Tentativa | O que acontece |
|---|---|
| `.exe`, `.bat`, `.ps1` direto | ✅ "Programas só podem ser anexados dentro de um .zip." |
| Programa renomeado (`driver.exe` → `manual.pdf`) | 🆕 O servidor lê o começo do arquivo (`MZ`/`ELF`) e recusa. |
| Página HTML com nome de imagem (`tela.png`) | 🆕 A imagem precisa começar com a "assinatura" do formato (PNG, JPEG, GIF, WEBP). E 🆕 `nosniff`: o navegador nunca trata um anexo como página. |
| `.svg` (imagem que pode ter código) | ✅ Não está na lista de aceitos. |
| Nome de arquivo enorme ou com `../` | ✅ O caminho é cortado no último `/`. 🆕 Nome com até 150 letras. |
| Arquivo maior que o limite, ou processo cheio | ✅ Limites por tipo e por processo (menores na demonstração). |
| Conexão cai no meio do envio | 🆕 "O arquivo não chegou inteiro. Tente enviar de novo." |

### Erros do próprio servidor

| Situação | Antes | Agora 🆕 |
|---|---|---|
| Endereço inexistente, método errado, formato errado | Página/JSON padrão do Spring, em inglês | `{"erros": [...]}` em português (404, 405, 415) |
| "Não encontrado" dos controllers | Formato do Spring | Mesmo formato, com a mensagem escrita por nós |
| Duas gravações em conflito no banco | 500 com detalhe técnico | 409: "Outra pessoa alterou estes dados ao mesmo tempo. Atualize a tela e tente de novo." |
| Banco ocupado ou "acordando" (plano gratuito) | 500 | 503: "Tente de novo em alguns segundos." |
| Qualquer outro erro | 500 com nome da classe | Mensagem simples; o detalhe vai só para o log |

---

## B. Para onde crescer: o SAP como referência, no tamanho certo

O SAP é feito de **módulos** que conversam entre si sobre **dados mestres** únicos (o mesmo material, o mesmo equipamento, o mesmo centro de custo em todo lugar). É essa a ideia que vale copiar. Os módulos financeiros, de vendas, folha de pagamento e produção não fazem sentido aqui.

**Analogia:** o SAP é um shopping inteiro. O Helplixo não precisa virar shopping; precisa ser uma boa oficina, com balcão (chamados), estoque (inventário e peças), manual (processos) e agenda (calendário), tudo usando o mesmo cadastro.

### O que pegar do SAP e o que deixar de fora

| No SAP | No Helplixo | Decisão |
|---|---|---|
| **PM/EAM** (manutenção de equipamentos: ficha do equipamento, ordens, planos preventivos) | Inventário + Chamados + Calendário | ✅ **Pegar.** Planos preventivos que geram chamados sozinhos. |
| **DMS** (gestão de documentos ligados a qualquer objeto) | Anexos | ✅ **Pegar.** Anexo genérico: chamado, máquina, contrato, processo. |
| **Signavio / BPM** (mapeamento de processos) | Processos | ✅ **Pegar, simplificado.** Fluxograma feito de uma lista de passos, sem editor de arrastar. |
| **MM** (materiais e estoque) | Almoxarifado de TI | ✅ **Pegar só o básico.** Entrada, saída no chamado, estoque mínimo. Sem pedido de compra nem nota fiscal. |
| **Gestão de licenças e contratos** | Software das máquinas + Contatos externos | ✅ **Pegar.** Vencimentos no calendário (já existe para contratos e garantias). |
| **ITSM / Solution Manager** (incidentes, SLA, base de conhecimento) | Chamados + Processos parecidos | ✅ **Pegar.** Prazo por urgência; o processo vira resposta do chamado. |
| **Workflow** (aprovações) | Aprovação simples | 🟡 **Só uma.** "Precisa da aprovação do Chefe de TI" (troca de máquina, compra, acesso). Sem fluxos com várias etapas configuráveis. |
| **GRC / auditoria** | Trilha de auditoria | ✅ **Pegar.** Quem fez o quê e quando, em tudo. |
| **BW / Analytics** (relatórios) | Painel de indicadores | ✅ **Pegar.** Poucos números que mudam decisões. |
| **ChaRM** (gestão de mudanças) | Registro de mudanças | 🟡 **Depois, leve.** Janela, risco, como desfazer. |
| **Org. Management** (estrutura organizacional) | Secretarias e setores | ✅ **Pegar.** Hoje são uma lista fixa em JSON; viram cadastro no Admin. |
| **ESS** (autoatendimento do funcionário) | Portal do servidor | 🟡 **Depois.** Abrir e acompanhar o próprio chamado. Exige login de todos os servidores (melhor com o AD). |
| FI/CO, SD, PP, HCM (finanças, vendas, produção, folha) | — | ❌ **Fora.** Não é papel da TI. |
| CMDB completo (relações entre todos os itens) | — | ❌ **Fora.** Custa caro manter atualizado; a ficha da máquina basta. |
| Chatbot, IA, aplicativo de celular próprio | — | ❌ **Fora por agora.** O site instalado pelo Edge já serve no celular. |

### Em 3 fases

Esforço: **P** (até 1 semana), **M** (2–3 semanas), **G** (1 mês ou mais), contando testes.

#### Fase 1: a base (o que as outras usam)

1. **Anexos em tudo** (M). 🆕 Feito para chamados e máquinas em 09/12/2026 (item 26 do `PROXIMOS-PASSOS.md`). Faltam: contatos externos (contratos) e a varredura de vírus.
   - Tabela única `arquivo` com `dono_tipo` (chamado, máquina, contato, processo) e `dono_id`, reaproveitando as regras de hoje: limites por tipo, assinatura do arquivo, hash SHA-256, quem enviou.
   - Hash repetido no mesmo dono: avisa "este arquivo já está anexado".
   - Onde guardar: pasta própria no servidor da prefeitura (nunca a pasta de dados do Helplixo atual), com cópia no backup. Na demonstração, continua no banco.
   - Opcional na rede interna: varredura de vírus (ClamAV) antes de aceitar.
   - Erros a prevenir: anexar em chamado fechado (permitir só ao Chefe de TI), apagar anexo (só quem enviou ou o Chefe de TI, e fica na trilha).
2. **Trilha de auditoria** (P). 🆕 Feito em 09/12/2026 (item 28 do `PROXIMOS-PASSOS.md`); lê-se no Helplixo Admin. Tabela `evento` (quem, quando, o quê, objeto, antes→depois). O andamento do chamado e o histórico da máquina continuam como estão; a trilha cobre o resto (Admin, contatos, calendário, processos, anexos). Só leitura, inclusive para o administrador.
3. **Cadastros mestres no Admin** (M). 🆕 Feito em 09/12/2026 (item 29 do `PROXIMOS-PASSOS.md`): setores, problemas, áreas e ocorrências; os locais da máquina são os setores mais o Depósito da TI e a Assistência técnica, que ficam fixos. Secretarias e setores, problemas, áreas, locais. Regra SAP: **desativar, nunca apagar** um item já usado em chamado.
4. **Prazo (SLA) por urgência** (M). 🆕 Feito em 09/12/2026 (item 30 do `PROXIMOS-PASSOS.md`): Urgente 2 h, Alta 4 h, Normal 2 dias úteis, Baixa 5 dias úteis; pausa "Aguardando solicitante" como marca (não status), pelo técnico do chamado ou pelo Chefe de TI. Ex.: Alta 4h, Normal 2 dias úteis, contando só o expediente (8h–14h, como o aviso de hoje). A lista ganha "vence em 1h" e "atrasado"; o sino avisa antes de vencer. Erros a prevenir: chamado "parado" esperando o usuário. Use um status ou marca "Aguardando solicitante", que pausa o prazo.
5. **Painel de indicadores** (M). ❌ Descartado pelo usuário em 09/12/2026: basta a informação ficar no banco para consultas posteriores (o resultado do prazo de cada chamado fechado fica em `prazo_resultado`). Abertos por secretaria, tempo médio até assumir e até fechar, % no prazo, reincidência por máquina (o `↺` de hoje, somado), máquinas que mais dão chamado. "Não computável" fica fora, como já é regra.

#### Fase 2: manutenção e estoque (o "PM" e o "MM" do Helplixo)

6. **Manutenção preventiva** (M). Plano = o quê + quais máquinas (por setor, por modelo) + de quanto em quanto tempo. Ex.: limpeza semestral, atualização do Windows mensal. Na data, cria os chamados sozinho, já com técnico se o plano tiver. Reaproveita a repetição do Calendário. Erros a prevenir: chamado repetido se o servidor reiniciar (gravar "plano X, data Y já gerado"), máquina baixada (pular).
7. **Almoxarifado de TI** (M). 🆕 Feito em 10/12/2026 (item 31 do `PROXIMOS-PASSOS.md`), com depósitos por setor, custo médio e estorno; falta a cópia do sistema atual. Itens (toner, memória, SSD, cabo), entrada, saída **dentro do chamado** (como a movimentação de hoje, tudo ou nada) e estoque mínimo com aviso. Erros a prevenir: estoque negativo (recusar), dois técnicos tirando o último item (mesma trava do chamado).
8. **Licenças e garantias** (P). Quantas licenças compradas × quantas instaladas (já temos o software por máquina); vencimentos no Calendário.
9. **Base de conhecimento** (P). O que já existe ("Processos parecidos" e "Virar processo") ganha: "este processo resolveu?" no fechamento, e o painel mostra os processos que mais resolvem.

#### Fase 3: processos e pessoas

10. **Mapeamento de processos** (G). Inspirado no Signavio/BPMN, sem editor de arrastar:
    - O processo ganha um **fluxo**: lista de passos, cada um de um tipo (ação, decisão sim/não, fim), com "se sim, vai para…" e "se não, vai para…".
    - O desenho (caixas e setas) é gerado sozinho a partir da lista, em SVG.
    - Erros a prevenir: passo que não leva a lugar nenhum, laço infinito, decisão sem as duas saídas. O servidor confere antes de salvar.
    - **Executar o processo dentro do chamado**: o técnico marca os passos como um checklist e isso vira anotação.
    - Guardado como JSON numa coluna nova (migração nova; V1 a V4 não mudam).
11. **Login integrado ao AD da prefeitura** (M). Entrar com o usuário de rede (LDAP). Cargo e permissões continuam no Helplixo.
12. **Portal do servidor** (G). Abrir chamado e acompanhar os próprios, sem ver os dos outros. Depende do item 11. A Triagem continua conferindo antes de virar chamado.
13. **Aprovação simples** (P). Um pedido espera o "aprovar/recusar" do Chefe de TI, com motivo, e fica na trilha.
14. **Registro de mudanças** (P). O que muda, quando, risco, como desfazer; aparece no Calendário.

### Ordem sugerida e por quê

1. **Fase 1 inteira antes do resto.** Anexos, trilha e cadastros são a base: o SAP funciona porque tudo usa o mesmo cadastro e tudo deixa rastro.
2. **Preventiva e almoxarifado** são onde a TI ganha tempo de verdade: menos chamados repetidos e menos "não tem peça".
3. **Mapeamento de processos** por último entre os grandes, porque depende de os processos já estarem sendo usados nos chamados (item 9).

### O que cada novidade precisa respeitar (as regras de sempre)

- Migração nova para cada mudança de tabela (V5, V6…). As de V1 a V4 não mudam.
- Toda regra conferida no servidor, com erro no formato `{"erros": [...]}`.
- Gravações em mais de um lugar dentro da `Transacao` (tudo ou nada).
- Ações em que duas pessoas podem mexer na mesma coisa usam trava (como a do chamado).
- Nada de dados reais na demonstração; nada fora de `web/` sem pedir.
