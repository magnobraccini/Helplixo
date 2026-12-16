# Helplixo para Windows

O aplicativo desktop do Helplixo. Ele abre o **servidor central** do Helplixo numa janela própria, sem barra de endereço, como um programa normal do Windows (modelo "SAP": servidor e banco num computador da rede; os postos só abrem esta janela). Nenhum dado fica no posto, só o endereço do servidor e o tamanho da janela.

## Onde está o servidor

O aplicativo procura o endereço nesta ordem:

1. `helplixo.json` na pasta do programa (a TI deixa pronto; vale para todos os usuários do posto):
   ```json
   { "servidor": "http://servidor-helplixo:8080" }
   ```
   Há um exemplo em `resources\helplixo.exemplo.json`, dentro da pasta instalada.
2. A escolha feita na tela "Não consegui falar com o servidor" (fica em `%APPDATA%\Helplixo\config.json`, só daquele usuário). Se a TI definiu o `helplixo.json`, essa escolha fica bloqueada.
3. O padrão `http://localhost:8080`.

## Segurança

- A janela só abre páginas do próprio servidor. Links de fora (http/https) vão para o navegador padrão; `file:` e outros esquemas são recusados.
- A página não tem acesso ao Windows (contextIsolation, sandbox, sem Node). A única ponte serve à tela "fora do ar" e só atende a página local.
- Um Helplixo aberto por vez.
- O instalador ainda não tem assinatura digital, então o Windows SmartScreen pode avisar na primeira vez.

## Comandos (dentro de `web/aplicativo`)

```
npm install
npm test            # testes da configuração
npm run iniciar     # abre em modo de desenvolvimento
npm run empacotar   # gera dist\Helplixo-Instalador-<versão>.exe e dist\Helplixo-Portatil-<versão>.exe
```

O servidor precisa servir as telas: monte o `web/telas` (`npm run build`) e coloque o `dist` como conteúdo estático do servidor, como faz o `web/Dockerfile`.
