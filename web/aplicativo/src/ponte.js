// A ponte entre a página "fora do ar" e o programa. O processo principal só atende se o pedido vier da página local.
'use strict'

const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('helplixoAplicativo', {
  tentarDeNovo: () => ipcRenderer.invoke('helplixo:tentar-de-novo'),
  usarServidor: (endereco) => ipcRenderer.invoke('helplixo:usar-servidor', String(endereco)),
})
