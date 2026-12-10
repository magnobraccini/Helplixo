// As ferramentas da aba Ferramentas. Os itens abaixo são EXEMPLOS da maquete
// (web/docs/maquete-v32.dc.html, linhas 3392 a 3396), não dados reais.
//
// Para acrescentar uma ferramenta, copie um bloco { ... } e troque os textos:
//   nome:      o que aparece em negrito;
//   descricao: uma frase dizendo para que serve;
//   comando:   o que vai para a área de transferência ao clicar em "Copiar".

export type Ferramenta = { nome: string; descricao: string; comando: string }

export const FERRAMENTAS: Ferramenta[] = [
  { nome: 'Acesso remoto', descricao: 'Conectar à máquina do usuário.', comando: 'mstsc /v:NOME-DO-PC' },
  { nome: 'Limpar fila de impressão', descricao: 'Reinicia o spooler do Windows.', comando: 'net stop spooler && net start spooler' },
  { nome: 'Renovar IP', descricao: 'Solicita novo endereço ao DHCP.', comando: 'ipconfig /release && ipconfig /renew' },
]
