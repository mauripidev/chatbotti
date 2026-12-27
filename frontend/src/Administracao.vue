<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import Usuarios from './Usuarios.vue'
import Historico from './Historico.vue'
import Relatorios from './Relatorios.vue'
import { dataHora, nomes } from './painel'
import Button from 'primevue/button'
import Select from 'primevue/select'
import Message from 'primevue/message'

type Problema={id_origem:number;descricao:string;ativo:boolean;versao:number;categoria:string;revisado:boolean;alto:boolean;pendentes:number}
type Etapa={ordem:number;instrucao:string;risco:string;revisado:boolean}
type Lote={id:number;responsavel:string|null;instante:string;resultado:string;inseridos:number;atualizados:number;inalterados:number;rejeitados:number}
type Categoria={id:number;nome:string;grupo_id:number;versao:number;total:number;liberados:number}
type Grupos={categorias:Categoria[];grupos:{id:number;nome:string}[]}
type Evento={instante:string;responsavel:string|null;acao:string;versao:number;ordem:number;risco:string;aprovado:boolean;importacao_id:number}
type Alteracao={id_origem:number;versao:number;acao:string}
const conectado=ref(false)
const aba=ref('Revisão')
type Sessao={login:string|null;perfil:'ADMIN'|'TECNICO'|'AUDITOR'|null;csrf:string;configurado:boolean}
const sessao=ref<Sessao>()
const usuario=ref('')
const admin=computed(()=>sessao.value?.perfil==='ADMIN')
const auditor=computed(()=>sessao.value?.perfil==='AUDITOR')
const opcoes=computed(()=>admin.value?['Revisão','Categorias','Importações','Atendimentos','Relatórios','Usuários']:
  auditor.value?['Importações','Atendimentos','Relatórios']:['Revisão','Importações','Atendimentos','Relatórios'])
const grupos=ref<Grupos>({categorias:[],grupos:[]})
const auditoria=ref<Evento[]>([])
const alteracoes=ref<Alteracao[]>([])
const loteAtual=ref<number>()
const pagina=ref(0)
const categoria=ref('')
const filtro=ref('Todos')
const aviso=ref('')
const cancelamento=new AbortController()
onUnmounted(()=>{cancelamento.abort();sair()})
const entrada=ref<HTMLInputElement>()
let prazo:ReturnType<typeof setTimeout>
onMounted(()=>executar(inicializar))
const problemas=shallowRef<Problema[]>([])
const lotes=ref<Lote[]>([])
const atual=ref<Problema>()
const etapas=ref<Etapa[]>([])
const ocupado=ref(false)
const erro=ref('')
const filtrados=computed(()=>problemas.value.filter(p=>{
  if(categoria.value && categoria.value!==p.categoria) return false
  switch(filtro.value) {
    case 'Pendentes':return p.pendentes>0
    case 'Risco alto':return p.alto
    case 'Liberados':return p.ativo && p.revisado
    case 'Inativos':return !p.ativo
    default:return true
  }
}))
const pendentes=computed(()=>problemas.value.reduce((n,p)=>n+p.pendentes,0))
function fechar(){
  atual.value=undefined
  etapas.value=[]
  auditoria.value=[]
}

function sair(){
  clearTimeout(prazo)
  sessao.value=undefined
  usuario.value=''
  conectado.value=false
  fechar()
  categoria.value=aviso.value=''
  filtro.value='Todos'
  aba.value='Revisão'
  grupos.value={categorias:[],grupos:[]}
  loteAtual.value=undefined
  alteracoes.value=[]
  problemas.value=[]
  lotes.value=[]
  erro.value=''
}
async function api<T>(rota:string,method='GET',dados?:object):Promise<T>{
  const formulario=dados instanceof URLSearchParams
  const resposta=await fetch('/api/admin/'+rota,{method,headers:{
    ...(method!=='GET'?{'X-CSRF-TOKEN':sessao.value?.csrf??''}:{}),
    'Content-Type':formulario?'application/x-www-form-urlencoded':'application/json'
  },body:formulario?dados:JSON.stringify(dados),cache:'no-store',redirect:'error',credentials:'same-origin',
    signal:AbortSignal.any([cancelamento.signal,AbortSignal.timeout(60000)])})
  if(!resposta.ok){
    if([401,403].includes(resposta.status) && rota!=='entrar') sair()
    if(resposta.status===409) fechar()
    throw new Error(resposta.status===409?'Versão alterada. Atualize o painel antes de editar.':
      resposta.status===400?'Verifique os filtros e os dados informados.':
      resposta.status===403?'Permissão negada ou sessão expirada.':resposta.status===401?'Acesso negado.':'Falha na operação.')
  }
  const texto=await resposta.text()
  if(!texto && method==='GET') throw new Error('Resposta vazia do servidor.')
  clearTimeout(prazo)
  if(rota!=='sair') prazo=setTimeout(()=>{sair();erro.value='Painel bloqueado por inatividade.'},20*60*1000)
  return JSON.parse(texto || 'null') as T
}
async function executar(tarefa:()=>Promise<void>){
  if(ocupado.value)return
  ocupado.value=true
  erro.value=''
  aviso.value=''
  try{await tarefa()}catch(e){erro.value=e instanceof Error?e.message:'Falha ao conectar.'}
  finally{ocupado.value=false}
}
async function carregar(){
  const lista=auditor.value?[]:await api<Problema[]>('problemas')
  const classificacao=auditor.value?{categorias:[],grupos:[]}:await api<Grupos>('categorias')
  await carregarLotes(0)
  problemas.value=lista
  grupos.value=classificacao
  conectado.value=true
}
async function carregarLotes(p:number){
  lotes.value=await api<Lote[]>('importacoes?pagina='+p)
  pagina.value=p
  loteAtual.value=undefined
  alteracoes.value=[]
}
function selecionar(nome:string){
  if(ocupado.value)return
  aba.value=nome
  aviso.value=erro.value=''
  fechar()
}
function agrupar(c:Categoria,grupo:number){
  if(grupo===c.grupo_id || !confirm('Alterar o grupo de '+c.nome+'? A categoria original será preservada.'))return
  executar(async()=>{
    await api('categorias/'+c.id+'/grupo','PUT',{versao:c.versao,grupo})
    await carregar()
    aviso.value='Grupo atualizado.'
  })
}
function verLote(id:number){
  executar(async()=>{
    alteracoes.value=await api<Alteracao[]>('importacoes/'+id)
    loteAtual.value=id
  })
}
async function inicializar(){
  sessao.value=await api<Sessao>('sessao')
  if(sessao.value.login){
    aba.value=opcoes.value[0]
    await carregar()
  }
}
function entrar(){
  if(ocupado.value)return
  const dados=new URLSearchParams({username:usuario.value.trim(),password:entrada.value!.value})
  entrada.value!.value=''
  executar(async()=>{
    sessao.value=await api<Sessao>('sessao')
    await api('entrar','POST',dados)
    await inicializar()
  })
}
function encerrar(){
  executar(async()=>{
    await api('sair','POST')
    sair()
    await inicializar()
  })
}
async function abrir(p:Problema){
  fechar()
  const detalhe=await api<{versao:number;ativo:boolean;descricao:string;categoria:string;etapas:Etapa[];historico:Evento[]}>('problemas/'+p.id_origem)
  atual.value={...p,versao:detalhe.versao,ativo:detalhe.ativo,descricao:detalhe.descricao,categoria:detalhe.categoria}
  auditoria.value=detalhe.historico
  etapas.value=detalhe.etapas
}
function salvar(e?:Etapa,aprovado=false){
  const p=atual.value!
  executar(async()=>{
    const rota='problemas/'+p.id_origem+'/'
    await api(rota+(e?'etapas/'+e.ordem:'estado'),'PUT',e?
      {versao:p.versao,risco:e.risco,aprovado}:{versao:p.versao,ativo:!p.ativo})
    await abrir(p)
    await carregar()
    aviso.value=e?'Revisão da etapa '+e.ordem+' registrada.':'Estado atualizado.'
  })
}
function importar(){
  if(!confirm('Reimportar a planilha configurada? Alterações invalidam a revisão do problema.'))return
  executar(async()=>{
    const resultado=await api<Lote>('importacoes','POST')
    fechar()
    await carregar()
    if(resultado.rejeitados) erro.value=resultado.resultado
    else aviso.value='Lote #'+resultado.id+' registrado.'
  })
}
</script>
<template>
<main class="tecnico" :aria-busy="ocupado">
  <header><div><div class="breadcrumb">UniqTec / Acesso restrito</div><h1>Administração</h1></div>
    <div v-if="conectado" class="linha">
      <Button v-if="!['Atendimentos','Relatórios'].includes(aba)" outlined icon="pi pi-refresh" label="Atualizar" :disabled="ocupado" @click="executar(async()=>{fechar();await carregar()})"/>
      <span>{{sessao?.login}} · {{sessao?.perfil}}</span>
      <Button label="Sair" outlined icon="pi pi-sign-out" :disabled="ocupado" @click="encerrar"/>
    </div>
  </header>
  <Message v-if="erro" severity="error">{{erro}}</Message>
  <Message v-if="aviso" severity="success">{{aviso}}</Message>
  <form v-if="!conectado" class="panel acesso" @submit.prevent="entrar">
    <i class="pi pi-lock"/>
    <h2>Acesso técnico local</h2>
    <p>Entre para revisar procedimentos, acompanhar importações e consultar atendimentos.</p>
    <p v-if="sessao?.configurado===false">Nenhuma conta configurada. Consulte a configuração inicial no README.</p>
    <template v-else>
      <label>Usuário<input v-model="usuario" autocomplete="username" required maxlength="60" :disabled="ocupado"></label>
      <label>Senha<input ref="entrada" type="password" required autocomplete="current-password" :disabled="ocupado"></label>
      <Button label="Entrar" type="submit" :loading="ocupado"/>
    </template>
  </form>
  <template v-else>
    <div v-if="!auditor && aba!=='Relatórios'" class="metrics">
      <div class="metric"><i class="pi pi-book"/><span>Problemas</span><strong>{{problemas.length}}</strong></div>
      <div class="metric"><i class="pi pi-clock"/><span>Etapas pendentes</span><strong>{{pendentes}}</strong></div>
      <div class="metric"><i class="pi pi-check-circle"/><span>Problemas liberados</span><strong>{{problemas.filter(p=>p.ativo&&p.revisado).length}}</strong></div>
    </div>
    <nav aria-label="Seções administrativas" class="secoes">
      <button v-for="nome in opcoes" :key="nome" :aria-pressed="aba===nome" :disabled="ocupado" @click="selecionar(nome)">{{nome}}</button>
    </nav>
    <section class="panel">
    <Usuarios v-if="admin && aba==='Usuários'" :api="api" :executar="executar" :ocupado="ocupado" :login="sessao?.login"/>
    <Historico v-else-if="aba==='Atendimentos'" :api="api" :executar="executar" :ocupado="ocupado"/>
    <Relatorios v-else-if="aba==='Relatórios'" :api="api" :executar="executar" :ocupado="ocupado"/>
    <template v-else-if="aba==='Categorias'">
      <h2>Grupos de categorias</h2>
      <p>Os nomes originais vêm da planilha. Selecione um grupo para reorganizar o catálogo.</p>
      <div class="rolagem"><table>
        <thead><tr><th>Categoria original</th><th>Grupo</th><th>Problemas</th><th>Liberados</th></tr></thead>
        <tbody><tr v-for="c in grupos.categorias" :key="c.id">
          <td>{{c.nome}}</td><td><Select :modelValue="c.grupo_id" :options="grupos.grupos" optionLabel="nome" optionValue="id"
            :aria-label="'Grupo de '+c.nome" :disabled="ocupado" @update:modelValue="g=>agrupar(c,g)"/></td>
          <td>{{c.total}}</td><td>{{c.liberados}}</td>
        </tr></tbody>
      </table></div>
    </template>
    <template v-else-if="aba==='Importações'">
      <div class="linha"><h2>Importações</h2><Button v-if="admin" label="Reimportar Issues.xlsx" icon="pi pi-upload" :disabled="ocupado" @click="importar"/></div>
      <p v-if="!lotes.length">Nenhuma importação registrada nesta página.</p>
      <article v-for="l in lotes" :key="l.id">
        <strong>#{{l.id}} · {{dataHora(l.instante)}} · {{l.resultado}} · {{l.responsavel||'Sem autoria registrada'}}</strong>
        <p>{{l.inseridos}} novos · {{l.atualizados}} alterados · {{l.inalterados}} iguais · {{l.rejeitados}} rejeitados</p>
        <Button v-if="l.inseridos+l.atualizados" label="Ver alterações" text :disabled="ocupado" @click="verLote(l.id)"/>
        <ul v-if="loteAtual===l.id"><li v-for="m in alteracoes" :key="m.id_origem">#{{m.id_origem}} · {{nomes[m.acao]}} · versão {{m.versao}}</li></ul>
      </article>
      <div class="linha"><Button label="Anterior" outlined :disabled="ocupado||!pagina" @click="executar(()=>carregarLotes(pagina-1))"/>
        Página {{pagina+1}}<Button label="Próxima" outlined :disabled="ocupado||lotes.length<20" @click="executar(()=>carregarLotes(pagina+1))"/></div>
    </template>
    <template v-else>
    <h2>Revisão de procedimentos</h2>
    <div class="linha">
      <Select v-model="categoria" :options="['',...grupos.categorias.map(c=>c.nome)]" :optionLabel="(s:string)=>s||'Todas as categorias'" aria-label="Categoria" :disabled="ocupado" @change="fechar"/>
      <Select v-model="filtro" :options="['Todos','Pendentes','Risco alto','Liberados','Inativos']" aria-label="Situação" :disabled="ocupado" @change="fechar"/>
      <span>{{filtrados.length}} resultado(s)</span>
    </div>
    <Select class="seletor" :modelValue="filtrados.find(p=>p.id_origem===atual?.id_origem)" :options="filtrados" filter
      :filterFields="['descricao','id_origem']" :disabled="ocupado" placeholder="Selecionar problema" aria-label="Problema para revisão"
      :optionLabel="(p:Problema)=>p.id_origem+' · '+(p.ativo?'':'[Inativo] ')+p.descricao"
      @update:modelValue="p=>executar(()=>abrir(p))"/>
    <template v-if="atual">
      <h3>#{{atual.id_origem}} · {{atual.descricao}}</h3>
      <details><summary>Últimas 50 alterações</summary>
        <p v-if="!auditoria.length">Não há alterações registradas.</p>
        <p v-for="a in auditoria" :key="a.versao">{{dataHora(a.instante)}} · v{{a.versao}} · {{nomes[a.acao]}} · {{a.responsavel||'Sem autoria registrada'}}
          <span v-if="a.ordem"> · etapa {{a.ordem}} · {{a.risco}} · {{a.aprovado?'Revisada':'Pendente'}}</span>
          <span v-if="a.importacao_id"> · lote #{{a.importacao_id}}</span>
        </p>
      </details>
      <div class="acoes">Versão {{atual.versao}}
        <Button v-if="admin" size="small" outlined :disabled="ocupado" :label="atual.ativo?'Desativar':'Reativar'" @click="salvar()"/>
      </div>
      <p>Risco alto exige técnico. Risco moderado exige autorização. Salve uma etapa por vez.</p>
      <article v-for="e in etapas" :key="e.ordem">
        <strong>Etapa {{e.ordem}} · {{e.revisado?'Revisada':'Pendente'}}</strong>
        <p>{{e.instrucao}}</p>
        <div class="acoes">
          <Select v-model="e.risco" :options="['BAIXO','MODERADO','ALTO']" :aria-label="'Risco da etapa '+e.ordem" :disabled="ocupado"/>
          <Button :disabled="ocupado||e.risco==='PENDENTE'" :label="e.risco==='ALTO'?'Marcar para técnico':'Aprovar etapa'" @click="salvar(e,true)"/>
          <Button :disabled="ocupado||e.risco==='PENDENTE'" label="Manter pendente" outlined @click="salvar(e)"/>
        </div>
      </article>
    </template>
    </template>
    </section>
  </template>
</main>
</template>
<style>
.tecnico{min-width:0;margin:0 auto;overflow-wrap:anywhere}
.tecnico .acesso{max-width:430px;margin:8vh auto;display:grid;gap:16px;padding:28px}
.acesso>i{color:#215dcc;font-size:26px}
.tecnico summary{cursor:pointer;font-weight:600;padding:.6rem 0}
.tecnico .linha,.tecnico .acoes,.tecnico .secoes{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin:16px 0}
.tecnico .filtros-admin{align-items:end}
.tecnico label{display:grid;gap:6px;font-weight:500;max-width:100%}
.tecnico input{font:inherit;padding:10px;border:1px solid #94a3b8;border-radius:7px;max-width:100%;min-width:0}
.tecnico .p-select{max-width:100%}
.tecnico .seletor{width:100%}
.tecnico .secoes{gap:6px}
.secoes button{padding:11px 15px;border-radius:10px;border:1px solid #d8e2f0;background:white;color:#20416e;cursor:pointer;font-weight:600}
.secoes button[aria-pressed=true]{background:#215dcc;color:white;border-color:#215dcc}
.tecnico .rolagem{overflow:auto;margin:16px 0}
.tecnico table{width:100%;border-collapse:collapse;white-space:nowrap;text-align:left}
.tecnico th{color:#425879;background:#f4f7fb}
.tecnico td,.tecnico th{padding:11px;border-bottom:1px solid #e0e8f2}
.tecnico article{border-top:1px solid #dde5ed;padding:1rem 0}
.tecnico article p{white-space:pre-wrap}
.tecnico li{padding:6px 0}
.tecnico .p-message{margin-bottom:12px}
.atalho{display:inline-block;margin-top:20px;color:#215dcc}
@media(max-width:520px){.tecnico .secoes{display:grid;grid-template-columns:1fr 1fr}.secoes button{padding:10px 4px}}
</style>
