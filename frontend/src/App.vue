<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import Tag from 'primevue/tag'
import DataTable from 'primevue/datatable'
import Column from 'primevue/column'
import Message from 'primevue/message'
import Administracao from './Administracao.vue'
type Item = { id:number; categoria:string; problema:string; revisado:boolean; grupo:string }
type Catalogo = { total:number; categorias:Record<string,number>; itens:Item[] }
type Status = { disponivel:boolean; dispositivo:string|null }
const dados=ref<Catalogo|null>(null)
const status=ref<Status|null>(null)
const busca=ref('')
const categoria=ref('')
const grupo=ref('')
const situacao=ref('')
const grupos=computed(()=>['',...new Set(dados.value?.itens.map(p=>p.grupo))])
const carregando=ref(false)
const erro=ref('')
const opcoes=computed(()=>[{label:'Todas as categorias',value:''},...Object.entries(dados.value?.categorias??{}).map(([k,v])=>({label:k+' ('+v+')',value:k}))])
const normalizar=(v:string)=>v.normalize('NFD').replace(/\p{M}/gu,'').toLocaleLowerCase('pt-BR')
const filtrados=computed(()=> (dados.value?.itens??[]).filter(p=>
  (!categoria.value||p.categoria===categoria.value) && (!grupo.value||p.grupo===grupo.value) &&
  (!situacao.value||p.revisado===(situacao.value==='Revisado')) &&
  normalizar(p.problema+' '+p.categoria+' '+p.id).includes(normalizar(busca.value.trim()))))
async function carregar(){
  carregando.value=true; erro.value=''; status.value=null
  const controller=new AbortController()
  const timer=setTimeout(()=>controller.abort(),35000)
  try{
    const [base,laya]=await Promise.allSettled([fetch('/api/conhecimento',{signal:controller.signal}),fetch('/api/laya/status',{signal:controller.signal})])
    if(base.status==='fulfilled'&&base.value.ok) dados.value=await base.value.json() as Catalogo
    else {dados.value=null; erro.value='Não foi possível acessar a base. Verifique se a API e o PostgreSQL estão em execução.'}
    if(laya.status==='fulfilled'&&laya.value.ok) status.value=await laya.value.json() as Status
  }catch{dados.value=null; erro.value='Falha ao consultar a API.'}finally{clearTimeout(timer); carregando.value=false}
}
onMounted(carregar)
</script>
<template>
  <div class="layout">
    <aside class="sidebar"><div class="brand"><span class="logo"><i class="pi pi-bolt"/></span><div>UniqTec<small>CHATBOT TI</small></div></div>
      <nav aria-label="Navegação"><a class="active" href="#catalogo"><i class="pi pi-book"/> Base de conhecimento</a><a href="#integracao"><i class="pi pi-server"/> Integração Laya</a></nav>
      <div class="sidebar-note">Ambiente de desenvolvimento</div>
    </aside>
    <main>
      <header><div><div class="breadcrumb">Administração / Base de conhecimento</div><h1>Base de conhecimento</h1><p>Consulte os problemas importados de Issues.xlsx.</p></div><Button label="Atualizar" icon="pi pi-refresh" outlined :loading="carregando" @click="carregar"/></header>
      <Message v-if="erro" severity="error" :closable="false">{{erro}}</Message>
      <section class="metrics" aria-label="Resumo">
        <div class="metric"><i class="pi pi-database"/><span>Problemas cadastrados</span><strong>{{dados?.total??'—'}}</strong></div>
        <div class="metric"><i class="pi pi-tags"/><span>Categorias</span><strong>{{dados?Object.keys(dados.categorias).length:'—'}}</strong></div>
        <div id="integracao" class="metric"><i class="pi pi-server"/><span>Servidor Laya</span><strong class="status-text">{{status===null?'Não verificado':status.disponivel?'Disponível':'Indisponível'}}</strong><small v-if="status?.dispositivo">{{status.dispositivo}}</small></div>
      </section>
      <section class="panel" id="catalogo"><div class="panel-title"><div><h2>Problemas cadastrados</h2><p>Somente procedimentos revisados poderão ser publicados no futuro chatbot.</p></div><Tag severity="info" value="Catálogo"/></div>
      <div class="filters"><label class="search"><i class="pi pi-search"/><InputText v-model="busca" placeholder="Buscar por problema ou ID" aria-label="Buscar por problema ou ID"/></label><Select v-model="categoria" :options="opcoes" optionLabel="label" optionValue="value" aria-label="Filtrar por categoria" class="category"/></div>
      <div class="filters">
        <Select v-model="grupo" :options="grupos" :optionLabel="(g:string)=>g||'Todos os grupos'" aria-label="Grupo"/>
        <Select v-model="situacao" :options="['','Pendente','Revisado']" :optionLabel="(s:string)=>s||'Todas as revisões'" aria-label="Revisão"/>
      </div>
      <DataTable :value="filtrados" :loading="carregando" paginator :rows="10" :rowsPerPageOptions="[10,25,50]" stripedRows responsiveLayout="scroll" dataKey="id">
        <template #empty>{{erro?'Base não disponível.':'Nenhum problema encontrado.'}}</template>
        <Column field="id" header="ID" sortable style="width:80px"/>
        <Column field="categoria" header="Categoria" sortable style="min-width:190px"/>
        <Column field="problema" header="Problema" sortable style="min-width:280px"/>
        <Column header="Revisão" style="min-width:145px"><template #body="{data}"><Tag :severity="data.revisado?'success':'warn'" :value="data.revisado?'Revisado':'Pendente'"/></template></Column>
      </DataTable>
      </section>
      <Administracao @alterado="carregar"/>
      <footer>UniqTec Chatbot TI · Base de conhecimento</footer>
    </main>
  </div>
</template>
