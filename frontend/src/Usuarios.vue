<script setup lang="ts">
import { onMounted, ref } from 'vue'
import Button from 'primevue/button'
import { dataHora } from './painel'

type Conta={login:string;perfil:string;ativo:boolean;versao:number}
type Dados={contas:Conta[];eventos:{instante:string;responsavel:string;acao:string;alvo:string}[];dias:number;paraRevisar:number}
const props=defineProps<{
  api:<T>(rota:string,method?:string,dados?:object)=>Promise<T>
  executar:(tarefa:()=>Promise<void>)=>Promise<void>
  ocupado:boolean
  login?:string|null
}>()
const dados=ref<Dados>()
const senha=ref<HTMLInputElement>()
const nova=():Conta=>({login:'',perfil:'AUDITOR',ativo:true,versao:0})
const conta=ref(nova())
const aviso=ref('')
async function carregar(){
  dados.value=await props.api<Dados>('usuarios')
}
function editar(c:Conta){
  conta.value={...c}
  if(senha.value) senha.value.value=''
  aviso.value=''
}
function salvar(){
  if(props.ocupado)return
  const c=conta.value
  const valor=senha.value!.value
  senha.value!.value=''
  aviso.value=''
  props.executar(async()=>{
    if(c.versao) await props.api('usuarios/'+c.login,'PUT',{
      ativo:c.ativo,perfil:c.perfil,versao:c.versao,senha:valor||null
    })
    else await props.api('usuarios','POST',{login:c.login,perfil:c.perfil,senha:valor})
    editar(nova())
    aviso.value='Conta salva.'
    await carregar()
  })
}
onMounted(()=>props.executar(carregar))
</script>
<template>
  <div v-if="dados">
    <h2>Contas e permissões</h2>
    <p>Auditores consultam históricos. Técnicos também revisam etapas. Administradores gerenciam a base e as contas.</p>
    <form class="linha" @submit.prevent="salvar">
      <label>Usuário<input v-model="conta.login" :readonly="!!conta.versao" required pattern="[a-z][a-z0-9._\-]{2,59}" maxlength="60" title="De 3 a 60 caracteres, começando por letra minúscula. Use letras minúsculas, números, ponto, hífen e sublinhado." autocomplete="off"></label>
      <label>Perfil<select v-model="conta.perfil">
        <option value="AUDITOR">Auditor</option><option value="TECNICO">Técnico</option><option value="ADMIN">Administrador</option>
      </select></label>
      <label>{{conta.versao?'Nova senha (opcional)':'Senha inicial'}}
        <input ref="senha" type="password" autocomplete="new-password" :required="!conta.versao" minlength="15" maxlength="128" placeholder="15 a 128 caracteres">
      </label>
      <label v-if="conta.versao">Ativa<input v-model="conta.ativo" type="checkbox"></label>
      <Button type="submit" :label="conta.versao?'Salvar alterações':'Criar conta'" :disabled="ocupado"/>
      <Button v-if="conta.versao" label="Cancelar" outlined :disabled="ocupado" @click="editar(nova())"/>
    </form>
    <p role="status">{{aviso}}</p>
    <div class="rolagem">
      <table>
        <thead><tr><th>Usuário</th><th>Perfil</th><th>Estado</th><th>Ações</th></tr></thead>
        <tbody><tr v-for="c in dados.contas" :key="c.login">
          <td>{{c.login}}</td><td>{{c.perfil}}</td><td>{{c.ativo?'Ativa':'Inativa'}}</td>
          <td><span v-if="c.login===login">Sua conta</span>
            <Button v-else label="Editar" outlined size="small" :disabled="ocupado" @click="editar(c)"/></td>
        </tr></tbody>
      </table>
    </div>
    <h2>Retenção</h2>
    <p>{{dados.paraRevisar}} atendimento(s) encerrados há mais de {{dados.dias}} dias para revisão. Nenhum dado é excluído automaticamente.</p>
    <details><summary>Últimos 50 eventos de acesso e gestão</summary>
      <ol><li v-for="(e,i) in dados.eventos" :key="i">{{dataHora(e.instante)}} · {{e.responsavel}} · {{e.acao}} · {{e.alvo}}</li></ol>
    </details>
  </div>
</template>
<style scoped>
select{padding:10px;border:1px solid #94a3b8;border-radius:7px;background:white;font:inherit}
form.linha{align-items:end}
</style>
