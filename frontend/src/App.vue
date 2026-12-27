<script setup lang="ts">
import { defineAsyncComponent, onUnmounted, ref, watch } from 'vue'
import Conversa from './Conversa.vue'

const Catalogo = defineAsyncComponent(() => import('./Catalogo.vue'))
const Administracao = defineAsyncComponent(() => import('./Administracao.vue'))
const admin = ref(false)
const painel = ref(false)
const chat = ref<InstanceType<typeof Conversa>>()
watch(painel, aberto => {
  if (!aberto) chat.value?.atualizar()
})
function navegar() {
  admin.value = location.hash==='#administracao'
  painel.value = admin.value || ['#catalogo', '#integracao'].includes(location.hash)
}
navegar()
window.addEventListener('hashchange', navegar)
onUnmounted(() => window.removeEventListener('hashchange', navegar))
</script>

<template>
  <div class="layout" :class="{ 'com-chat': !painel }">
    <aside class="sidebar">
      <div class="brand"><span class="logo"><i class="pi pi-bolt"/></span><div>UniqTec<small>CHATBOT TI</small></div></div>
      <nav aria-label="Navegação">
        <a href="#atendimento" :class="{active:!painel}" :aria-current="!painel?'page':undefined"><i class="pi pi-comments"/> Atendimento</a>
        <a href="#catalogo" :class="{active:painel&&!admin}" :aria-current="painel&&!admin?'page':undefined"><i class="pi pi-book"/> Base de conhecimento</a>
        <a href="#administracao" :class="{active:admin}" :aria-current="admin?'page':undefined"><i class="pi pi-briefcase"/> Administração</a>
        <a href="#integracao"><i class="pi pi-server"/> Integração Laya</a>
      </nav>
      <div class="sidebar-note"><i class="pi pi-lock"/> Ambiente local</div>
    </aside>
    <Conversa ref="chat" v-show="!painel"/>
    <Administracao v-if="admin"/>
    <Catalogo v-else-if="painel"/>
  </div>
</template>

<style>
.layout {grid-template-columns:248px minmax(0,1fr)}
.sidebar {padding:30px 16px;background:linear-gradient(165deg,#122641,#102038 65%,#142e50)}
.brand {padding-left:9px}
.sidebar nav a {padding:14px 12px;gap:12px;font-weight:500}
.sidebar nav a.active {background:#235ccc;box-shadow:0 4px 12px #08193538}
.sidebar-note {font-size:12px;display:flex;gap:9px;align-items:center;padding-top:20px}
.catalogo {min-width:0}
@media(max-width:840px){
  .layout {display:flex;flex-direction:column;min-height:100dvh}
  .sidebar {padding:10px 14px;flex-direction:row;align-items:center;justify-content:space-between;gap:10px}
  .brand {padding:0;font-size:18px;line-height:1.2;gap:7px}
  .brand small {font-size:8px}
  .logo {width:33px;height:33px;border-radius:10px}
  .sidebar nav {gap:3px}
  .sidebar nav a {font-size:12px;padding:10px 9px;gap:6px}
  .sidebar-note,.sidebar nav a:last-child {display:none}
}
@media(max-width:630px){
  .sidebar {flex-direction:column;align-items:stretch;gap:8px;padding:10px 12px 7px}
  .brand {align-self:center}
  .sidebar nav {justify-content:center}
  .sidebar nav a {justify-content:center;min-height:40px}
  .sidebar nav a i {display:none}
}
</style>
