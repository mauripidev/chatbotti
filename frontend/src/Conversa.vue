<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import Button from 'primevue/button'
import { usarAtendimento, type Acao } from './atendimento'
import './conversa.css'

const { mensagens, proposta, atual, ocupado, erro, recuperar, apenasTecnico, relato,
  limpar, enviar, confirmar, agir, recarregar, avaliar } = usarAtendimento()
const nota=ref(0)
const historico = ref<HTMLElement>()
const campo = ref<HTMLTextAreaElement>()
const fim = computed(()=>atual.value && ['RESOLVIDO','TECNICO'].includes(atual.value.estado))
const livre = computed(()=>!proposta.value && !atual.value && !recuperar.value)
defineExpose({
  atualizar() {
    if (atual.value && !fim.value) void recarregar()
  }
})
const exemplos = [
  ['pi-wifi','Meu Wi-Fi conecta, mas não tenho acesso à internet'],
  ['pi-print','Minha impressora aparece offline'],
  ['pi-desktop','Meu notebook desliga ao tirar o carregador']
]
const motivos:Record<string,string> = {
  SEM_DIAGNOSTICO_SEGURO:'Não foi possível identificar o problema com segurança.',
  PROCEDIMENTO_BLOQUEADO:'O procedimento precisa de revisão ou acompanhamento técnico.',
  SOLICITADO:'Você solicitou ajuda de um técnico.',
  AUTORIZACAO_RECUSADA:'A etapa de risco moderado não foi autorizada.',
  ETAPAS_ESGOTADAS:'As etapas disponíveis não resolveram o problema.',
  BASE_ALTERADA_OU_BLOQUEADA:'O procedimento mudou ou não está mais disponível.'
}
const opcoes = computed<[Acao,string][]>(()=>{
  if (apenasTecnico.value) return []
  switch (atual.value?.estado) {
    case 'INICIAL': return [['INICIAR','Iniciar atendimento']]
    case 'AUTORIZACAO': return [['AUTORIZAR','Tenho autorização'],['RECUSAR','Não tenho autorização']]
    case 'ETAPA': return [['RESOLVIDO','Resolvido'],['CONTINUAR','Continuar']]
    default: return []
  }
})
function preencher(texto:string) {
  relato.value=texto
  campo.value?.focus()
}
async function reiniciar() {
  if (!fim.value && (mensagens.value.length || relato.value) &&
    !window.confirm('Limpar esta conversa? Você não poderá retomá-la nesta tela.')) return
  limpar()
  nota.value=0
  await nextTick()
  campo.value?.focus()
}
function teclado(e:KeyboardEvent) {
  if (e.key==='Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    enviar()
  }
}
watch(ocupado,async enviando=>{
  await nextTick()
  const caixa=historico.value
  if (caixa) caixa.scrollTop=caixa.scrollHeight
  if (!enviando) {
    if (livre.value) campo.value?.focus({preventScroll:true})
    else caixa?.focus({preventScroll:true})
  }
})
</script>

<template>
  <main class="conversa" aria-label="Atendimento de TI">
    <div class="topo-chat">
      <h1>Atendimento de TI</h1>
      <Button label="Nova conversa" icon="pi pi-plus" outlined :disabled="ocupado" @click="reiniciar"/>
    </div>
    <div class="historico" ref="historico" role="log" aria-label="Conversa" aria-live="polite" tabindex="0">
      <div v-if="!mensagens.length" class="boas-vindas">
        <svg aria-hidden="true" viewBox="0 0 148 106" width="148" height="106" fill="none">
          <ellipse cx="73" cy="95" rx="55" ry="6" fill="#dbe6fb"/>
          <path d="M17 27v14m-7-7h14m104 28v12m-6-6h12" stroke="#76a5fe" stroke-width="3" stroke-linecap="round"/>
          <rect x="29" y="21" width="88" height="66" rx="12" fill="#193b76"/>
          <rect x="34" y="26" width="78" height="55" rx="8" fill="#dfebff"/>
          <path d="M18 84h110q0 10-11 10H29Q18 94 18 84Z" fill="#356de0"/>
          <path d="M60 84h26l-3 4H63z" fill="#a5c6ff"/>
          <path d="M55 49v5m27-5v5m-24 9q10 10 21 0" stroke="#214984" stroke-width="4.5" stroke-linecap="round"/>
          <path d="M102 5h25q11 0 11 11v12q0 10-11 10h-12l-13 10V38q-11 0-11-10V16q0-11 11-11" fill="#2263dc"/>
          <path d="m106 22 6 6 11-13" stroke="white" stroke-width="3.8" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <h2>Como posso ajudar?</h2>
        <p>Descreva o que aconteceu ou escolha um exemplo para começar.</p>
        <div class="exemplos">
          <button v-for="[icone,texto] in exemplos" :key="icone" type="button" @click="preencher(texto)">
            <i :class="['pi',icone]" aria-hidden="true"/>{{ texto }}<i class="pi pi-arrow-up-right" aria-hidden="true"/>
          </button>
        </div>
      </div>
      <div v-else class="mensagens">
        <div v-for="(m,i) in mensagens" :key="i" class="fala" :class="{minha:m.usuario}">
          <strong>{{m.usuario?'Você':'UniqTec'}}</strong>
          <div>{{m.texto}}</div>
        </div>
        <div v-if="ocupado" role="status" class="aguarde"><i class="pi pi-spin pi-spinner"/> Consultando…</div>
        <div v-else-if="atual && !recuperar && !apenasTecnico" class="fala">
          <strong>UniqTec</strong>
          <div>
            <template v-if="atual.estado==='ETAPA'">
              <b>Etapa {{atual.ordem}}</b>
              <p class="instrucao">{{atual.instrucao}}</p>
            </template>
            <b v-if="atual.estado==='AUTORIZACAO'" class="risco">Etapa {{atual.ordem}} · Risco moderado</b>
            <b v-if="atual.estado==='RESOLVIDO'" class="resolvido"><i class="pi pi-check-circle"/> Resolvido</b>
            {{atual.mensagem}}
            <section v-if="atual.resumo" class="resumo">
              <h2>Resumo para o técnico</h2>
              <p>{{motivos[atual.resumo.motivo] || 'Atendimento técnico necessário.'}}</p>
              <dl>
                <dt>Atendimento</dt><dd>{{atual.id}}</dd>
                <template v-if="atual.resumo.idOrigem">
                  <dt>Problema</dt><dd>#{{atual.resumo.idOrigem}} · versão {{atual.resumo.versaoProblema}}</dd>
                </template>
                <dt>Etapas apresentadas</dt><dd>{{atual.resumo.apresentadas.join(', ') || 'Nenhuma'}}</dd>
              </dl>
              <small>Nenhum chamado foi aberto automaticamente.</small>
            </section>
            <section v-if="fim" class="avaliacao">
              <p v-if="atual.nota" role="status">Obrigado pela avaliação! Nota registrada: {{atual.nota}} de 5.</p>
              <form v-else @submit.prevent="avaliar(nota)">
                <fieldset>
                  <legend>Como foi o atendimento do chatbot?</legend>
                  <small>Opcional · 1 significa muito ruim e 5, excelente.</small>
                  <div class="notas">
                    <label v-for="n in 5" :key="n">
                      <input type="radio" name="nota" :value="n" v-model="nota" :aria-label="n+' de 5'">
                      <span>{{n}} <i class="pi pi-star-fill" aria-hidden="true"/></span>
                    </label>
                  </div>
                </fieldset>
                <Button type="submit" label="Enviar avaliação" :disabled="!nota||ocupado"/>
              </form>
            </section>
          </div>
        </div>
      </div>
    </div>
    <div class="rodape-chat">
      <p v-if="erro" role="alert" class="aviso">{{erro}}</p>
      <form v-if="livre" @submit.prevent="enviar">
        <div class="compositor">
          <textarea ref="campo" v-model="relato" rows="2" maxlength="500" aria-label="Descreva o problema"
            aria-describedby="privacidade" placeholder="Descreva o problema aqui…" :disabled="ocupado" @keydown="teclado"/>
          <div class="envio">
            <span>{{relato.length}} / 500</span>
            <Button type="submit" icon="pi pi-send" aria-label="Enviar mensagem" :disabled="!relato.trim() || ocupado"/>
          </div>
        </div>
        <p id="privacidade"><i class="pi pi-shield"/> Não envie senhas, códigos de recuperação ou dados pessoais.</p>
      </form>
      <div v-else class="escolhas" role="group" aria-label="Próxima ação">
        <Button v-if="recuperar" label="Consultar andamento" icon="pi pi-refresh" :disabled="ocupado" @click="recarregar"/>
        <template v-else-if="proposta">
          <Button label="Sim, é esse" icon="pi pi-check" :disabled="ocupado" @click="confirmar(true)"/>
          <Button label="Não, é outro" outlined :disabled="ocupado" @click="confirmar(false)"/>
        </template>
        <Button v-else-if="fim" label="Iniciar outra conversa" icon="pi pi-plus" @click="reiniciar"/>
        <template v-else-if="atual">
          <Button v-for="([acao,label],i) in opcoes" :key="acao" :label="label" :outlined="i>0"
            :disabled="ocupado" @click="agir(acao,label)"/>
          <Button label="Preciso de técnico" icon="pi pi-headphones" outlined :disabled="ocupado"
            @click="agir('TECNICO','Preciso de técnico')"/>
        </template>
      </div>
    </div>
  </main>
</template>
