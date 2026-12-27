<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import Button from 'primevue/button'
import { motivos } from './painel'

type Relatorio = {
  inicio:string; fim:string
  indicadores:{total:number;resolvidos:number;encaminhados:number;semProblema:number;
    segundosMedios:number|null;avaliacoes:number;notaMedia:number|null}
  problemas:{idOrigem:number;descricao:string;total:number;encaminhados:number}[]
  motivos:{motivo:string;total:number}[]
  notas:{nota:number;total:number}[]
}
const props=defineProps<{
  api:<T>(rota:string)=>Promise<T>
  executar:(tarefa:()=>Promise<void>)=>Promise<void>
  ocupado:boolean
}>()
const dados=ref<Relatorio>()
const inicio=ref('')
const fim=ref('')
const indicadores=computed(()=>dados.value?.indicadores)
const encerrados=computed(()=>indicadores.value?indicadores.value.resolvidos+indicadores.value.encaminhados:0)
const percentual=(valor:number,total:number)=>total?(valor/total).toLocaleString('pt-BR',{style:'percent',maximumFractionDigits:1}):'—'
const quantidade=(nota:number)=>dados.value?.notas.find(n=>n.nota===nota)?.total??0
const data=(valor:string)=>valor.split('-').reverse().join('/')
function tempo(valor:number|null) {
  if(valor===null)return '—'
  const segundos=Math.round(valor)
  const horas=Math.floor(segundos/3600)
  return (horas?horas+' h ':'')+Math.floor(segundos%3600/60)+' min '+segundos%60+' s'
}
function carregar(padrao=false) {
  props.executar(async()=>{
    const filtro=padrao?'':'?'+new URLSearchParams({inicio:inicio.value,fim:fim.value})
    const resultado=await props.api<Relatorio>('relatorios'+filtro)
    dados.value=resultado
    inicio.value=resultado.inicio
    fim.value=resultado.fim
  })
}
onMounted(()=>carregar(true))
</script>

<template>
  <div class="relatorios">
    <h2>Indicadores de atendimento</h2>
    <form class="linha filtros-admin" @submit.prevent="carregar()">
      <label>De<input type="date" v-model="inicio" required :max="fim||undefined" :disabled="ocupado"></label>
      <label>Até<input type="date" v-model="fim" required :min="inicio||undefined" :disabled="ocupado"></label>
      <Button label="Aplicar período" type="submit" icon="pi pi-filter" :disabled="ocupado"/>
      <Button label="Últimos 30 dias" type="button" outlined :disabled="ocupado" @click="carregar(true)"/>
    </form>
    <template v-if="dados && indicadores">
      <p role="status">Iniciados de {{data(dados.inicio)}} a {{data(dados.fim)}} · Horário de Brasília</p>
      <div v-if="!indicadores.total" class="vazio">Nenhum atendimento iniciado no período.</div>
      <template v-else>
        <div class="numeros">
          <article><h3>Atendimentos</h3><strong>{{indicadores.total}}</strong>
            <p>{{encerrados}} encerrados · {{indicadores.total-encerrados}} abertos</p></article>
          <article><h3>Resolução</h3><strong>{{percentual(indicadores.resolvidos,encerrados)}}</strong>
            <p>{{indicadores.resolvidos}} resolvidos no chat</p></article>
          <article><h3>Encaminhamento</h3><strong>{{percentual(indicadores.encaminhados,encerrados)}}</strong>
            <p>{{indicadores.encaminhados}} para o técnico</p></article>
          <article><h3>Duração média</h3><strong>{{tempo(indicadores.segundosMedios)}}</strong>
            <p>Da abertura ao encerramento</p></article>
          <article><h3>Satisfação média</h3><strong>{{indicadores.notaMedia===null?'—':indicadores.notaMedia.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:2})+' / 5'}}</strong>
            <p>{{indicadores.avaliacoes}} avaliações recebidas</p></article>
          <article><h3>Participação</h3><strong>{{percentual(indicadores.avaliacoes,encerrados)}}</strong>
            <p>Avaliações por atendimento encerrado</p></article>
        </div>
        <p>Taxas e duração consideram apenas os encerrados. O tempo não inclui o diagnóstico inicial nem o atendimento humano posterior.</p>
        <div class="graficos">
          <section>
            <h3>Notas recebidas</h3>
            <p v-if="!indicadores.avaliacoes">Ainda não há avaliações.</p>
            <div v-else v-for="n in [5,4,3,2,1]" :key="n" class="barra">
              <span>{{n}} ★</span>
              <progress :value="quantidade(n)" :max="indicadores.avaliacoes" :aria-label="'Nota '+n"/>
              <b>{{quantidade(n)}}</b>
            </div>
          </section>
          <section>
            <h3>Motivos de encaminhamento</h3>
            <p v-if="!dados.motivos.length">Nenhum encaminhamento.</p>
            <div v-for="m in dados.motivos" :key="m.motivo" class="motivo">
              <span>{{motivos[m.motivo]||m.motivo}}</span>
              <b>{{m.total}} · {{percentual(m.total,indicadores.encaminhados)}}</b>
              <progress :value="m.total" :max="indicadores.encaminhados" :aria-label="motivos[m.motivo]||m.motivo"/>
            </div>
          </section>
        </div>
        <h3>Problemas mais frequentes</h3>
        <p>Até 10 problemas por ID de origem, com a descrição atual. Sem problema identificado: {{indicadores.semProblema}}.</p>
        <div class="rolagem" v-if="dados.problemas.length">
          <table>
            <thead><tr><th>ID</th><th>Problema</th><th>Ocorrências</th><th>Encaminhados</th></tr></thead>
            <tbody><tr v-for="p in dados.problemas" :key="p.idOrigem">
              <td>{{p.idOrigem}}</td><td class="descricao">{{p.descricao}}</td><td>{{p.total}}</td><td>{{p.encaminhados}}</td>
            </tr></tbody>
          </table>
        </div>
      </template>
    </template>
    <p v-else-if="ocupado" role="status">Carregando indicadores…</p>
  </div>
</template>

<style scoped>
.relatorios h3 {margin:0 0 12px;font-size:16px}
.relatorios p {color:#4c607b}
.numeros,.graficos {display:grid;gap:14px;margin:22px 0;grid-template-columns:repeat(3,minmax(0,1fr))}
.numeros article {border:1px solid #dce5f2;border-radius:14px;padding:18px;background:#f7faff}
.numeros h3 {font-size:14px;color:#3d5371;font-weight:550;margin:0}
.numeros strong {display:block;font-size:clamp(21px,2vw,30px);color:#154fa8;margin:6px 0;letter-spacing:-.6px}
.numeros p {font-size:13px}
.graficos {grid-template-columns:1fr 1fr;gap:28px;padding:22px 0;border-block:1px solid #dce5f2}
.barra,.motivo {display:grid;gap:8px;align-items:center;grid-template-columns:34px 1fr auto;margin:10px 0}
.motivo {grid-template-columns:1fr auto}
.motivo progress {grid-column:1/-1;accent-color:#087e72}
progress {width:100%;min-width:0;accent-color:#235ccc;height:14px}
.relatorios td.descricao {white-space:normal;min-width:215px}
.vazio {padding:32px 0;text-align:center}
@media(max-width:1000px){.numeros{grid-template-columns:1fr 1fr}.graficos{grid-template-columns:1fr}}
@media(max-width:520px){.numeros{grid-template-columns:1fr}.numeros article{padding:12px}}
</style>
