// Onde fica o servidor do Helplixo. Sem dependência do Electron, para poder testar com o node puro.
//
// Ordem de procura (o primeiro que tiver "servidor" vale):
//   1. helplixo.json ao lado do programa (a TI deixa pronto na pasta da rede / no instalador);
//   2. config.json na pasta do usuário (%APPDATA%\Helplixo), gravado pela tela "Endereço do servidor";
//   3. o padrão: http://localhost:8080 (o servidor rodando no próprio computador).
'use strict'

const fs = require('node:fs')
const path = require('node:path')

const PADRAO = 'http://localhost:8080'

/** Aceita só http(s), sem usuário/senha no endereço; devolve só a origem (sem caminho), ou null. */
function normalizar(endereco) {
  if (typeof endereco !== 'string' || !endereco.trim()) return null
  let texto = endereco.trim()
  if (!/^[a-z]+:\/\//i.test(texto)) texto = 'http://' + texto
  let url
  try {
    url = new URL(texto)
  } catch {
    return null
  }
  if (url.protocol !== 'http:' && url.protocol !== 'https:') return null
  if (url.username || url.password) return null
  return url.origin
}

function lerJson(arquivo) {
  try {
    return JSON.parse(fs.readFileSync(arquivo, 'utf8').replace(/^﻿/, ''))
  } catch {
    return null
  }
}

/** pastas: { programa, usuario }. Devolve { servidor, origem } (origem: 'programa', 'usuario' ou 'padrao'). */
function lerConfiguracao(pastas) {
  const doPrograma = pastas.programa && lerJson(path.join(pastas.programa, 'helplixo.json'))
  const s1 = doPrograma && normalizar(doPrograma.servidor)
  if (s1) return { servidor: s1, origem: 'programa' }
  const doUsuario = pastas.usuario && lerJson(path.join(pastas.usuario, 'config.json'))
  const s2 = doUsuario && normalizar(doUsuario.servidor)
  if (s2) return { servidor: s2, origem: 'usuario' }
  return { servidor: PADRAO, origem: 'padrao' }
}

/** Grava o endereço escolhido pela pessoa (só na pasta dela). Devolve o endereço normalizado, ou null se não servir. */
function gravarServidor(pastaUsuario, endereco) {
  const servidor = normalizar(endereco)
  if (!servidor) return null
  fs.mkdirSync(pastaUsuario, { recursive: true })
  fs.writeFileSync(path.join(pastaUsuario, 'config.json'), JSON.stringify({ servidor }, null, 2), 'utf8')
  return servidor
}

/** O endereço pode ser aberto dentro da janela? Só o próprio servidor (mesma origem). */
function mesmaOrigem(url, servidor) {
  try {
    return new URL(url).origin === servidor
  } catch {
    return false
  }
}

/** Link de fora (http/https) que vai para o navegador padrão. Outros esquemas (file:, javascript:...) são recusados. */
function linkExterno(url) {
  try {
    const u = new URL(url)
    return u.protocol === 'http:' || u.protocol === 'https:'
  } catch {
    return false
  }
}

module.exports = { PADRAO, normalizar, lerConfiguracao, gravarServidor, mesmaOrigem, linkExterno }
