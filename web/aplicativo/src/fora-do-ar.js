'use strict'

const parametros = new URLSearchParams(location.search)
document.getElementById('servidor').textContent = parametros.get('servidor') || '(não definido)'
const erro = parametros.get('erro')
if (erro) document.getElementById('erro').textContent = 'Detalhe técnico: ' + erro
document.getElementById('endereco').value = parametros.get('servidor') || ''

const aviso = document.getElementById('aviso')

document.getElementById('tentar').addEventListener('click', () => {
  aviso.textContent = ''
  window.helplixoAplicativo.tentarDeNovo()
})

document.getElementById('formulario').addEventListener('submit', async (evento) => {
  evento.preventDefault()
  aviso.textContent = ''
  const resposta = await window.helplixoAplicativo.usarServidor(document.getElementById('endereco').value)
  if (!resposta.ok) aviso.textContent = resposta.erro
})
