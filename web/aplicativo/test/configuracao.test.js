'use strict'

const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { PADRAO, normalizar, lerConfiguracao, gravarServidor, mesmaOrigem, linkExterno } = require('../src/configuracao')

const pastaTemporaria = () => fs.mkdtempSync(path.join(os.tmpdir(), 'helplixo-app-'))

test('normaliza o endereço e recusa o que não serve', () => {
  assert.equal(normalizar('servidor-helplixo:8080'), 'http://servidor-helplixo:8080')
  assert.equal(normalizar(' https://helplixo.prefeitura.local/processos '), 'https://helplixo.prefeitura.local')
  assert.equal(normalizar('file:///C:/Windows'), null)
  assert.equal(normalizar('javascript:alert(1)'), null)
  assert.equal(normalizar('http://usuario:senha@servidor'), null)
  assert.equal(normalizar(''), null)
  assert.equal(normalizar(undefined), null)
})

test('o helplixo.json do programa vale mais que a escolha do usuário', () => {
  const programa = pastaTemporaria()
  const usuario = pastaTemporaria()
  assert.deepEqual(lerConfiguracao({ programa, usuario }), { servidor: PADRAO, origem: 'padrao' })

  gravarServidor(usuario, 'http://posto-teste:8080')
  assert.deepEqual(lerConfiguracao({ programa, usuario }), { servidor: 'http://posto-teste:8080', origem: 'usuario' })

  // com BOM, como o Bloco de Notas às vezes grava
  fs.writeFileSync(path.join(programa, 'helplixo.json'), '\uFEFF{ "servidor": "http://servidor-central:8080" }')
  assert.deepEqual(lerConfiguracao({ programa, usuario }), { servidor: 'http://servidor-central:8080', origem: 'programa' })
})

test('arquivo quebrado não impede de abrir', () => {
  const programa = pastaTemporaria()
  fs.writeFileSync(path.join(programa, 'helplixo.json'), '{ isto não é json')
  assert.equal(lerConfiguracao({ programa, usuario: pastaTemporaria() }).servidor, PADRAO)
})

test('só o servidor abre dentro da janela; links de fora só se forem http(s)', () => {
  const s = 'http://servidor-central:8080'
  assert.equal(mesmaOrigem('http://servidor-central:8080/api/processos/1', s), true)
  assert.equal(mesmaOrigem('http://servidor-central:9090/', s), false)
  assert.equal(mesmaOrigem('https://exemplo.com/', s), false)
  assert.equal(linkExterno('https://exemplo.com/'), true)
  assert.equal(linkExterno('file:///C:/Windows/System32/cmd.exe'), false)
  assert.equal(linkExterno('ms-settings:'), false)
})
