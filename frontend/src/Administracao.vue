<script setup lang="ts">
import { ref, shallowRef } from 'vue'
import Button from 'primevue/button'
import Select from 'primevue/select'
import Message from 'primevue/message'

type Problema={id_origem:number;descricao:string;ativo:boolean;versao:number}
type Etapa={ordem:number;instrucao:string;risco:string;revisado:boolean}
type Lote={id:number;resultado:string;inseridos:number;atualizados:number;inalterados:number;rejeitados:number}
const emitir=defineEmits(['alterado'])
const entrada=ref<HTMLInputElement>()
let chave=''
const problemas=shallowRef<Problema[]>([])
const lotes=ref<Lote[]>([])
const atual=ref<Problema>()
const etapas=ref<Etapa[]>([])
const ocupado=ref(false)
const erro=ref('')

function sair(){
  chave=''
  problemas.value=[]
  lotes.value=[]
  atual.value=undefined
  etapas.value=[]
  erro.value=''
}
async function api<T>(rota:string,method='GET',dados?:object):Promise<T>{
  const resposta=await fetch('/api/admin/'+rota,{method,headers:{
    Authorization:'Bearer '+chave,'Content-Type':'application/json'
  },body:JSON.stringify(dados),cache:'no-store',redirect:'error'})
  if(!resposta.ok){
    if([401,403].includes(resposta.status)) sair()
    throw new Error(resposta.status===409?'Versão alterada. Reabra o problema.':
      resposta.status===403?'Administração desativada.':resposta.status===401?'Acesso negado.':'Falha na operação.')
  }
  const texto=await resposta.text()
  if(!texto && method==='GET') throw new Error('Resposta vazia do servidor.')
  return JSON.parse(texto || 'null') as T
}
async function executar(tarefa:()=>Promise<void>){
  if(ocupado.value)return
  ocupado.value=true
  erro.value=''
  try{await tarefa()}catch(e){erro.value=e instanceof Error?e.message:'Falha ao conectar.'}
  finally{ocupado.value=false}
}
async function carregar(){
  lotes.value=await api<Lote[]>('importacoes')
  problemas.value=await api<Problema[]>('problemas')
}
function entrar(){
  chave=entrada.value!.value
  entrada.value!.value=''
  executar(carregar)
}
async function abrir(p:Problema){
  etapas.value=[]
  atual.value=undefined
  const detalhe=await api<{versao:number;ativo:boolean;etapas:Etapa[]}>('problemas/'+p.id_origem)
  atual.value={...p,versao:detalhe.versao,ativo:detalhe.ativo}
  etapas.value=detalhe.etapas
}
function salvar(e?:Etapa,aprovado=false){
  const p=atual.value!
  executar(async()=>{
    const rota='problemas/'+p.id_origem+'/'
    await api(rota+(e?'etapas/'+e.ordem:'estado'),'PUT',e?
      {versao:p.versao,risco:e.risco,aprovado}:{versao:p.versao,ativo:!p.ativo})
    emitir('alterado')
    await abrir(p)
    await carregar()
  })
}
function importar(){
  if(!confirm('Reimportar a planilha configurada? Alterações invalidam a revisão do problema.'))return
  executar(async()=>{
    await api('importacoes','POST')
    atual.value=undefined
    etapas.value=[]
    emitir('alterado')
    await carregar()
  })
}
</script>
<template>
<details class="panel tecnico" @toggle="($event.target as HTMLDetailsElement).open || (!ocupado && sair())">
  <summary>Revisão técnica e importações</summary>
  <Message v-if="erro" severity="error">{{erro}}</Message>
  <form v-if="!lotes.length && !problemas.length" @submit.prevent="entrar">
    <label>Acesso técnico local <input ref="entrada" type="password" required autocomplete="off"></label>
    <Button label="Entrar" type="submit" :disabled="ocupado"/>
  </form>
  <template v-else>
    <div class="acoes">
      <Button label="Reimportar Issues.xlsx" :disabled="ocupado" @click="importar"/>
      <Button label="Sair" outlined :disabled="ocupado" @click="sair"/>
    </div>
    <details><summary>Últimas importações ({{lotes.length}})</summary>
      <p v-for="l in lotes" :key="l.id">#{{l.id}} · {{l.resultado}} · {{l.inseridos}} novos · {{l.atualizados}} alterados · {{l.inalterados}} iguais · {{l.rejeitados}} rejeitados</p>
    </details>
    <Select :modelValue="problemas.find(p=>p.id_origem===atual?.id_origem)" :options="problemas" filter
      :filterFields="['descricao','id_origem']" :disabled="ocupado" placeholder="Selecionar problema" aria-label="Problema para revisão"
      :optionLabel="(p:Problema)=>p.id_origem+' · '+(p.ativo?'':'[Inativo] ')+p.descricao"
      @update:modelValue="p=>executar(()=>abrir(p))"/>
    <template v-if="atual">
      <div class="acoes">Versão {{atual.versao}}
        <Button size="small" outlined :disabled="ocupado" :label="atual.ativo?'Desativar':'Reativar'" @click="salvar()"/>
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
</details>
</template>
<style scoped>
.tecnico{margin-top:1.5rem;padding:1.4rem}
summary{cursor:pointer;font-weight:600;padding:.6rem 0}
form,.acoes{display:flex;align-items:center;flex-wrap:wrap;gap:.8rem;margin:1rem 0}
input{padding:.6rem;border:1px solid #94a3b8;border-radius:.4rem;max-width:100%}
.p-select{max-width:100%}
article{border-top:1px solid #dde5ed;padding-top:1rem}
article p{white-space:pre-wrap;overflow-wrap:anywhere}
</style>
