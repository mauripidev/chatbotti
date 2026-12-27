<script setup lang="ts">
import { onMounted, ref } from 'vue'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import { dataHora, nomes, motivos } from './painel'

type Registro = {id:string; id_origem:number|null; versao_problema:number|null; estado:string; motivo:string|null; criado_em:string; encerrado_em:string|null}
type Evento = {revisao:number; instante:string; acao:string; ordem:number; estado:string}
const props=defineProps<{
  api:<T>(rota:string)=>Promise<T>
  executar:(tarefa:()=>Promise<void>)=>Promise<void>
  ocupado:boolean
}>()
const estado=ref('')
const origem=ref('')
const id=ref('')
const inicio=ref('')
const fim=ref('')
const pagina=ref(0)
const lista=ref<Registro[]>([])
const total=ref(0)
const selecionado=ref<Registro>()
const eventos=ref<Evento[]>([])
const estados=['','INICIAL','AUTORIZACAO','ETAPA','RESOLVIDO','TECNICO']
let filtros=new URLSearchParams()
function buscar(p=0,novo=true) {
  if(novo) {
    filtros=new URLSearchParams()
    for (const [k,v] of Object.entries({estado:estado.value,origem:origem.value,id:id.value.trim(),inicio:inicio.value,fim:fim.value}))
      if(v) filtros.set(k,v)
  }
  props.executar(async()=>{
    selecionado.value=undefined
    const dados=await props.api<{itens:Registro[];total:number}>('atendimentos?pagina='+p+'&'+filtros)
    lista.value=dados.itens
    total.value=dados.total
    pagina.value=p
  })
}
function encaminhados(){
  origem.value=id.value=inicio.value=fim.value=''
  estado.value='TECNICO'
  buscar()
}
function abrir(registro:Registro){
  props.executar(async()=>{
    eventos.value=await props.api<Evento[]>('atendimentos/'+registro.id)
    selecionado.value=registro
  })
}
onMounted(()=>buscar())
</script>

<template>
  <template v-if="!selecionado">
    <div class="linha">
      <h2>Histórico de atendimentos</h2>
      <Button label="Ver encaminhamentos" icon="pi pi-headphones" outlined :disabled="ocupado" @click="encaminhados"/>
    </div>
    <form class="linha filtros-admin" @submit.prevent="buscar()">
      <label>Estado<Select v-model="estado" :options="estados" :optionLabel="(s:string)=>nomes[s]||'Todos'" aria-label="Estado"/></label>
      <label>Problema<InputText v-model="origem" placeholder="ID" inputmode="numeric" pattern="[1-9][0-9]*" size="6"/></label>
      <label>De<input type="date" v-model="inicio" :max="fim||undefined"></label>
      <label>Até<input type="date" v-model="fim" :min="inicio||undefined"></label>
      <label>Atendimento<InputText v-model="id" placeholder="Identificador completo" maxlength="36"/></label>
      <Button type="submit" label="Filtrar" icon="pi pi-filter" :disabled="ocupado"/>
    </form>
    <p role="status">{{total}} registro(s) · Horário de Brasília</p>
    <div class="rolagem">
      <table>
        <thead><tr><th>Início</th><th>Problema</th><th>Estado</th><th>Motivo</th><th>Histórico</th></tr></thead>
        <tbody><tr v-for="r in lista" :key="r.id">
          <td>{{dataHora(r.criado_em)}}</td><td>{{r.id_origem??'—'}}</td>
          <td>{{nomes[r.estado]}}</td><td>{{r.motivo?motivos[r.motivo]:'—'}}</td>
          <td><Button label="Detalhes" size="small" outlined :disabled="ocupado" @click="abrir(r)"/></td>
        </tr></tbody>
      </table>
    </div>
    <div class="linha" v-if="total>20">
      <Button label="Anterior" :disabled="ocupado||pagina===0" outlined @click="buscar(pagina-1,false)"/>
      Página {{pagina+1}} de {{Math.ceil(total/20)}}
      <Button label="Próxima" :disabled="ocupado||(pagina+1)*20>=total" outlined @click="buscar(pagina+1,false)"/>
    </div>
  </template>
  <template v-else>
    <Button label="Voltar ao histórico" text icon="pi pi-arrow-left" @click="selecionado=undefined"/>
    <h2>{{nomes[selecionado.estado]}}</h2>
    <p>{{selecionado.id}}</p>
    <p v-if="selecionado.id_origem">Problema #{{selecionado.id_origem}} · versão {{selecionado.versao_problema}}</p>
    <p v-if="selecionado.motivo">{{motivos[selecionado.motivo]}}</p>
    <p v-if="selecionado.encerrado_em">Encerrado em {{dataHora(selecionado.encerrado_em)}}</p>
    <ol>
      <li v-for="e in eventos" :key="e.revisao">
        {{dataHora(e.instante)}} · {{nomes[e.acao]||e.acao}} → {{nomes[e.estado]}}
        <span v-if="e.ordem"> · etapa {{e.ordem}}</span>
      </li>
    </ol>
  </template>
</template>
