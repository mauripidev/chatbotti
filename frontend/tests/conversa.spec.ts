import { mount, flushPromises, enableAutoUnmount } from '@vue/test-utils'
import { afterEach, expect, test, vi } from 'vitest'
import PrimeVue from 'primevue/config'
import Conversa from '../src/Conversa.vue'

enableAutoUnmount(afterEach)
afterEach(()=>vi.unstubAllGlobals())

const proposta={acao:'CONFIRMAR',referencia:'ref',problema:'Impressora offline',mensagem:'Confirma?'}
const identificado={acao:'IDENTIFICADO',atendimentoId:'a'}
const inicial={id:'a',estado:'INICIAL',revisao:0,mensagem:'Deseja iniciar?'}
const tecnico={id:'a',estado:'TECNICO',revisao:1,resumo:{
  idOrigem:150,versaoProblema:1,motivo:'PROCEDIMENTO_BLOQUEADO',apresentadas:[]
}}

function conversa(...retornos:unknown[]) {
  const fetch=vi.fn(async()=>{
    const item=retornos.shift()
    if (item instanceof Error) throw item
    return {ok:typeof item!=='number',status:item,json:async()=>item}
  })
  vi.stubGlobal('fetch',fetch)
  const tela=mount(Conversa,{global:{plugins:[PrimeVue]}})
  async function clicar(texto:string) {
    const botao=tela.findAll('button').find(b=>b.text()===texto)
    expect(botao, texto).toBeDefined()
    await botao!.trigger('click')
    await flushPromises()
  }
  async function enviar(){
    await tela.get('textarea').setValue('Minha impressora aparece offline')
    await tela.get('form').trigger('submit')
    await flushPromises()
  }
  return {tela,fetch,clicar,enviar}
}

test('exemplo editável e confirmação na mesma sessão com resumo',async()=>{
  const {tela,fetch,clicar}=conversa(proposta,{acao:'TECNICO',atendimentoId:'a'},tecnico)
  await clicar('Minha impressora aparece offline')
  expect(fetch).not.toHaveBeenCalled()
  await tela.get('textarea').trigger('keydown',{key:'Enter',shiftKey:true})
  expect(fetch).not.toHaveBeenCalled()
  await tela.get('textarea').trigger('keydown',{key:'Enter'})
  await flushPromises()
  await clicar('Sim, é esse')
  expect(fetch).toHaveBeenNthCalledWith(2,'/api/diagnostico/confirmacao',expect.objectContaining({
    credentials:'same-origin',body:JSON.stringify({referencia:'ref',confirmado:true})
  }))
  expect(tela.text()).toContain('Resumo para o técnico')
  expect(tela.text()).toContain('#150')
  expect(tela.find('.instrucao').exists()).toBe(false)
  await clicar('Iniciar outra conversa')
  expect(tela.find('.resumo').exists()).toBe(false)
})

test('rejeição pede novo relato sem duplicar o envio',async()=>{
  const {tela,fetch,clicar}=conversa(proposta,{acao:'DETALHAR',mensagem:'Mais detalhes?'})
  await tela.get('textarea').setValue('offline')
  const form=tela.get('form')
  await Promise.all([form.trigger('submit'),form.trigger('submit')])
  await flushPromises()
  expect(fetch).toHaveBeenCalledTimes(1)
  await clicar('Não, é outro')
  expect(tela.text()).toContain('Mais detalhes?')
  expect(tela.get('textarea').element.value).toBe('')
})

test('uma instrução de cada vez e autorização explícita',async()=>{
  const {tela,fetch,clicar,enviar}=conversa(identificado,inicial,
    {estado:'ETAPA',revisao:1,ordem:1,instrucao:'[A]'},
    {estado:'AUTORIZACAO',revisao:2,ordem:2,instrucao:'[B]'},
    {estado:'ETAPA',revisao:3,ordem:2,instrucao:'[B]'},
    {estado:'RESOLVIDO',revisao:4,mensagem:'Encerrado'})
  await enviar()
  await clicar('Iniciar atendimento')
  expect(tela.text()).toContain('[A]')
  await clicar('Continuar')
  expect(tela.text()).not.toContain('[A]')
  expect(tela.text()).not.toContain('[B]')
  await clicar('Tenho autorização')
  expect(tela.text()).toContain('[B]')
  await clicar('Resolvido')
  expect(fetch).toHaveBeenLastCalledWith('/api/atendimentos/a/acoes',expect.objectContaining({
    body:JSON.stringify({revisao:3,acao:'RESOLVIDO'})
  }))
  expect(tela.text()).toContain('Encerrado')
  expect(tela.find('.instrucao').exists()).toBe(false)
})

test('falha de rede consulta a versão atual sem repetir ação',async()=>{
  const {tela,fetch,clicar,enviar}=conversa(identificado,inicial,new Error(),409,tecnico)
  await enviar()
  await clicar('Iniciar atendimento')
  await clicar('Consultar andamento')
  expect(fetch).toHaveBeenLastCalledWith('/api/atendimentos/a',expect.objectContaining({method:'GET'}))
  expect(tela.text()).toContain('A base mudou')
  await clicar('Preciso de técnico')
  expect(tela.text()).toContain('Resumo para o técnico')
})

test('confirmação vencida e sessão expirada liberam novo relato',async()=>{
  const {tela,clicar,enviar}=conversa(proposta,409,identificado,404)
  await enviar()
  await clicar('Sim, é esse')
  expect(tela.text()).toContain('confirmação expirou')
  await enviar()
  expect(tela.text()).toContain('sessão expirou')
  expect(tela.find('textarea').exists()).toBe(true)
})
