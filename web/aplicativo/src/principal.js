// Helplixo para Windows: uma janela própria que abre o servidor central do Helplixo (modelo "SAP":
// servidor e banco num computador da rede; os postos só abrem esta janela). Nada de dados fica no posto,
// além do endereço do servidor e do tamanho da janela.
'use strict'

const { app, BrowserWindow, Menu, dialog, ipcMain, shell } = require('electron')
const fs = require('node:fs')
const path = require('node:path')
const { lerConfiguracao, gravarServidor, mesmaOrigem, linkExterno } = require('./configuracao')

const PAGINA_FORA_DO_AR = path.join(__dirname, 'fora-do-ar.html')

/** A pasta do programa: a do .exe portátil, ou a da instalação. */
function pastaDoPrograma() {
  return process.env.PORTABLE_EXECUTABLE_DIR || path.dirname(process.execPath)
}

const pastas = () => ({ programa: pastaDoPrograma(), usuario: app.getPath('userData') })

let janela = null
let config = null

// Um Helplixo aberto por vez: abrir de novo só traz a janela para a frente.
if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (!janela) return
    if (janela.isMinimized()) janela.restore()
    janela.focus()
  })
  app.whenReady().then(iniciar)
}

app.on('window-all-closed', () => app.quit())

// Nenhuma janela nova nem navegação para fora do servidor, em nenhuma página.
app.on('web-contents-created', (_e, conteudo) => {
  conteudo.setWindowOpenHandler(({ url }) => {
    if (config && mesmaOrigem(url, config.servidor)) return { action: 'allow' } // ex.: PDF de anexo numa janela
    if (linkExterno(url)) shell.openExternal(url)
    return { action: 'deny' }
  })
  conteudo.on('will-navigate', (evento, url) => {
    if (config && mesmaOrigem(url, config.servidor)) return
    evento.preventDefault()
    if (linkExterno(url)) shell.openExternal(url)
  })
})

function arquivoDaJanela() {
  return path.join(app.getPath('userData'), 'janela.json')
}

function tamanhoGuardado() {
  try {
    return JSON.parse(fs.readFileSync(arquivoDaJanela(), 'utf8'))
  } catch {
    return {}
  }
}

function guardarTamanho() {
  if (!janela) return
  try {
    fs.writeFileSync(arquivoDaJanela(), JSON.stringify({ ...janela.getNormalBounds(), maximizada: janela.isMaximized() }))
  } catch {
    // sem permissão na pasta do usuário: a janela só volta ao tamanho padrão
  }
}

function abrirServidor() {
  janela.loadURL(config.servidor).catch(() => {}) // a falha é tratada em did-fail-load
}

function mostrarForaDoAr(erro) {
  janela.loadFile(PAGINA_FORA_DO_AR, { query: { servidor: config.servidor, erro: String(erro || '') } }).catch(() => {})
}

function iniciar() {
  config = lerConfiguracao(pastas())
  const guardado = tamanhoGuardado()
  janela = new BrowserWindow({
    width: guardado.width || 1440,
    height: guardado.height || 900,
    x: guardado.x,
    y: guardado.y,
    minWidth: 1024,
    minHeight: 640,
    title: 'Helplixo',
    icon: path.join(__dirname, '..', 'recursos', 'helplixo.ico'),
    backgroundColor: '#f3f5f8',
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'ponte.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: true,
    },
  })
  if (guardado.maximizada !== false) janela.maximize()
  janela.once('ready-to-show', () => janela.show())
  janela.on('close', guardarTamanho)
  janela.on('closed', () => (janela = null))
  janela.webContents.on('did-fail-load', (_e, codigo, descricao, url, principal) => {
    if (principal && codigo !== -3 && !url.startsWith('file:')) mostrarForaDoAr(descricao) // -3: carregamento cancelado
  })
  // Downloads (anexos, PDFs): perguntam onde salvar, como no navegador.
  janela.webContents.session.on('will-download', (_e, item) => item.setSaveDialogOptions({ title: 'Salvar arquivo do Helplixo' }))

  Menu.setApplicationMenu(menu())
  abrirServidor()
}

function menu() {
  return Menu.buildFromTemplate([
    {
      label: 'Helplixo',
      submenu: [
        { label: 'Recarregar', accelerator: 'F5', click: () => abrirServidorOuRecarregar() },
        { label: 'Endereço do servidor…', click: () => mostrarForaDoAr('') },
        { type: 'separator' },
        { label: 'Sair', role: 'quit' },
      ],
    },
    {
      label: 'Exibir',
      submenu: [
        { label: 'Aumentar texto', role: 'zoomIn', accelerator: 'CmdOrCtrl+=' },
        { label: 'Diminuir texto', role: 'zoomOut' },
        { label: 'Tamanho normal', role: 'resetZoom' },
        { type: 'separator' },
        { label: 'Tela cheia', role: 'togglefullscreen' },
      ],
    },
    {
      label: 'Ajuda',
      submenu: [
        {
          label: 'Sobre o Helplixo',
          click: () =>
            dialog.showMessageBox(janela, {
              type: 'info',
              title: 'Sobre o Helplixo',
              message: `Helplixo ${app.getVersion()}`,
              detail: `Servidor: ${config.servidor}\nConfiguração: ${{ programa: 'helplixo.json do programa', usuario: 'escolhida neste computador', padrao: 'padrão' }[config.origem]}`,
            }),
        },
      ],
    },
  ])
}

function abrirServidorOuRecarregar() {
  if (!janela) return
  if (janela.webContents.getURL().startsWith('file:')) abrirServidor()
  else janela.webContents.reload()
}

// Pedidos da página "fora do ar" (a única página local; o servidor não chama nada disto).
function daPaginaLocal(evento) {
  return evento.senderFrame && evento.senderFrame.url.startsWith('file:')
}

ipcMain.handle('helplixo:tentar-de-novo', (evento) => {
  if (!daPaginaLocal(evento)) return false
  abrirServidor()
  return true
})

ipcMain.handle('helplixo:usar-servidor', (evento, endereco) => {
  if (!daPaginaLocal(evento)) return { ok: false, erro: 'Pedido recusado.' }
  if (config.origem === 'programa') {
    return { ok: false, erro: 'O endereço foi definido pela TI no arquivo helplixo.json do programa.' }
  }
  const servidor = gravarServidor(app.getPath('userData'), endereco)
  if (!servidor) return { ok: false, erro: 'Endereço inválido. Exemplo: http://servidor-helplixo:8080' }
  config = { servidor, origem: 'usuario' }
  abrirServidor()
  return { ok: true, servidor }
})
