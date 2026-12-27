import { mount, flushPromises, enableAutoUnmount } from '@vue/test-utils'
import { afterEach, expect, test, vi } from 'vitest'
import PrimeVue from 'primevue/config'
import Administracao from '../src/Administracao.vue'

enableAutoUnmount(afterEach)
afterEach(()=>vi.unstubAllGlobals())

async function painel(status=200,perfil='ADMIN'){
  // O Select do PrimeVue consulta essa API de navegador, ausente no jsdom.
  vi.stubGlobal('matchMedia',vi.fn(()=>({
    matches:false,addEventListener:vi.fn(),removeEventListener:vi.fn(),
    addListener:vi.fn(),removeListener:vi.fn()
  })))
  let login=false
  const fetch=vi.fn(async(url:string)=>{
    let dados:unknown=[]
    if(url.endsWith('/sessao')) dados={csrf:'teste',login:login?'gestor':null,perfil:login?perfil:null,configurado:status===200}
    if(url.endsWith('/entrar')) login=true
    if(url.endsWith('/sair')) login=false
    if(url.includes('/relatorios')) dados={
      inicio:'2026-12-01',fim:'2026-12-30',
      indicadores:{total:url.includes('?')?0:5,resolvidos:3,encaminhados:1,semProblema:0,segundosMedios:125,avaliacoes:2,notaMedia:4.5},
      notas:[{nota:4,total:1},{nota:5,total:1}],motivos:[{motivo:'SOLICITADO',total:1}],
      problemas:[{idOrigem:150,descricao:'Impressora offline',total:5,encaminhados:1}]
    }
    if(url.endsWith('/usuarios')) dados={contas:[{login:'gestor',perfil:'ADMIN',ativo:true,versao:1}],eventos:[],dias:180,paraRevisar:0}
    if(url.endsWith('/categorias')) dados={categorias:[{id:1,nome:'Notebook',grupo_id:1,total:33,liberados:0}],grupos:[{id:1,nome:'Notebook'}]}
    if(url.endsWith('/problemas')) dados=[{id_origem:150,descricao:'Impressora offline',ativo:true,pendentes:3}]
    if(url.includes('importacoes?')) dados=[{id:1,instante:'2026-12-01T12:00:00Z',resultado:'Importado',inseridos:1,atualizados:0,inalterados:0,rejeitados:0}]
    if(url.endsWith('importacoes/1')) dados=[{id_origem:150,versao:1,acao:'INSERIR'}]
    if(url.includes('atendimentos?')) dados={total:1,itens:[{id:'abc',id_origem:150,estado:'TECNICO',motivo:'PROCEDIMENTO_BLOQUEADO',criado_em:'2026-12-01T12:00:00Z'}]}
    if(url.endsWith('/abc')) dados=[{revisao:0,acao:'DIAGNOSTICO',estado:'TECNICO',instante:'2026-12-01T12:00:00Z'}]
    return {ok:true,status:200,text:async()=>JSON.stringify(dados)}
  })
  vi.stubGlobal('fetch',fetch)
  const tela=mount(Administracao,{global:{plugins:[PrimeVue]}})
  const clicar=async(nome:string)=>{
    const botao=tela.findAll('button').find(b=>b.text()===nome)
    expect(botao,nome).toBeDefined()
    await botao!.trigger('click')
    await flushPromises()
  }
  await flushPromises()
  if(status===200){
    await tela.get('input[autocomplete=username]').setValue('gestor')
    await tela.get('input[type=password]').setValue('teste')
    await tela.get('form').trigger('submit')
    await flushPromises()
  }
  return {tela,fetch,clicar}
}

test('relatório separa abertos e encerrados, aplica intervalo e limpa resultados vazios',async()=>{
  const {tela,fetch,clicar}=await painel(200,'AUDITOR')
  await clicar('Relatórios')
  expect(tela.text()).toContain('4 encerrados · 1 abertos')
  expect(tela.text()).toContain('75%')
  expect(tela.text()).toContain('25%')
  expect(tela.text()).toContain('50%')
  expect(tela.text()).toContain('4,5 / 5')
  expect(tela.text()).toContain('2 min 5 s')
  expect(tela.text()).toContain('Impressora offline')
  expect(tela.findAll('progress')).toHaveLength(6)
  await tela.get('input[type=date]').setValue('2026-12-02')
  await tela.get('.relatorios form').trigger('submit')
  await flushPromises()
  expect(fetch).toHaveBeenLastCalledWith('/api/admin/relatorios?inicio=2026-12-02&fim=2026-12-30',expect.anything())
  expect(tela.text()).toContain('Nenhum atendimento')
  expect(tela.text()).not.toContain('Impressora offline')
})

test('administração desativada não apresenta dados',async()=>{
  const {tela,fetch}=await painel(403)
  expect(tela.text()).toContain('Nenhuma conta configurada')
  expect(tela.find('.metrics').exists()).toBe(false)
  expect(fetch).toHaveBeenCalledTimes(1)
})

test('consulta categorias e mudanças de importação e limpa dados na saída',async()=>{
  const {tela,fetch,clicar}=await painel()
  expect(fetch).toHaveBeenCalledWith('/api/admin/entrar',expect.objectContaining({cache:'no-store',headers:expect.objectContaining({'X-CSRF-TOKEN':'teste'})}))
  await clicar('Usuários')
  expect(tela.text()).toContain('Sua conta')
  await clicar('Categorias')
  expect(tela.text()).toContain('Notebook')
  await clicar('Importações')
  await clicar('Ver alterações')
  expect(tela.text()).toContain('#150')
  await clicar('Sair')
  expect(tela.text()).not.toContain('#150')
  expect(tela.get('input[type=password]').element.value).toBe('')
})

test('filtra encaminhamentos e abre a sequência de ações',async()=>{
  const {tela,fetch,clicar}=await painel()
  await clicar('Atendimentos')
  await clicar('Ver encaminhamentos')
  expect(fetch).toHaveBeenLastCalledWith('/api/admin/atendimentos?pagina=0&estado=TECNICO',expect.anything())
  expect(tela.text()).toContain('Procedimento bloqueado')
  await clicar('Detalhes')
  expect(tela.text()).toContain('Diagnóstico')
  await clicar('Voltar ao histórico')
  expect(tela.text()).toContain('Histórico de atendimentos')
})

test('auditor recebe apenas históricos e técnico não administra contas',async()=>{
  const auditor=await painel(200,'AUDITOR')
  expect(auditor.tela.text()).not.toContain('Reimportar')
  expect(auditor.tela.text()).not.toContain('Revisão de procedimentos')
  expect(auditor.fetch).not.toHaveBeenCalledWith('/api/admin/problemas',expect.anything())
  const tecnico=await painel(200,'TECNICO')
  expect(tecnico.tela.text()).toContain('Revisão de procedimentos')
  expect(tecnico.tela.text()).not.toContain('Usuários')
})
