import { ref } from 'vue'

type Diagnostico = {
  acao: 'DETALHAR' | 'CONFIRMAR' | 'IDENTIFICADO' | 'TECNICO'
  mensagem: string
  problema: string | null
  referencia: string | null
  atendimentoId: string | null
}
type Atendimento = {
  id: string
  revisao: number
  nota: number | null
  estado: 'INICIAL' | 'AUTORIZACAO' | 'ETAPA' | 'TECNICO' | 'RESOLVIDO'
  ordem: number
  instrucao: string | null
  mensagem: string
  resumo: {idOrigem:number|null; versaoProblema:number|null; apresentadas:number[]; motivo:string} | null
}
export type Acao = 'INICIAR' | 'AUTORIZAR' | 'RECUSAR' | 'RESOLVIDO' | 'CONTINUAR' | 'TECNICO'
class Falha extends Error {
  constructor(readonly status:number) { super() }
}

async function api<T>(rota:string, corpo?:object):Promise<T> {
  const resposta = await fetch('/api/'+rota, {
    method:corpo?'POST':'GET', credentials:'same-origin', cache:'no-store', redirect:'error',
    headers:corpo?{'Content-Type':'application/json'}:{},
    body:corpo?JSON.stringify(corpo):undefined,
    signal:AbortSignal.timeout(75000)
  })
  if (!resposta.ok) throw new Falha(resposta.status)
  return resposta.json()
}

export function usarAtendimento() {
  const mensagens = ref<{usuario:boolean; texto:string}[]>([])
  const proposta = ref<Diagnostico>()
  const atual = ref<Atendimento>()
  const ocupado = ref(false)
  const erro = ref('')
  const recuperar = ref(false)
  const apenasTecnico = ref(false)
  const relato = ref('')
  let id = ''

  function limpar() {
    if (ocupado.value) return
    mensagens.value=[]
    proposta.value=undefined
    atual.value=undefined
    recuperar.value=apenasTecnico.value=false
    id=erro.value=relato.value=''
  }

  async function executar(tarefa:()=>Promise<void>) {
    if (ocupado.value) return
    ocupado.value=true
    erro.value=''
    try {
      await tarefa()
    } catch (e) {
      const status=e instanceof Falha?e.status:0
      if (id && status===404) {
        erro.value='A sessão expirou ou o atendimento não está disponível. Inicie outra conversa.'
        atual.value=undefined
        id=''
        recuperar.value=false
      } else if (id) {
        recuperar.value=true
        erro.value='Não foi possível confirmar o estado do atendimento. Consulte o andamento antes de continuar.'
      } else {
        proposta.value=undefined
        erro.value=status===409?'A confirmação expirou. Descreva o problema novamente.':
          status===400?'Revise o relato e use até 500 caracteres.':'Não foi possível consultar o diagnóstico. Tente novamente.'
      }
    } finally {
      ocupado.value=false
    }
  }

  function exibir(dados:Atendimento) {
    atual.value=dados
    recuperar.value=apenasTecnico.value=false
  }

  async function consultar() {
    try {
      exibir(await api<Atendimento>('atendimentos/'+id))
    } catch (e) {
      if (e instanceof Falha && e.status===409 && atual.value) {
        recuperar.value=false
        apenasTecnico.value=true
        erro.value='A base mudou. Interrompa o procedimento e solicite atendimento técnico.'
      } else throw e
    }
  }

  async function diagnosticar(rota:string,corpo:object) {
    const d=await api<Diagnostico>(rota,corpo)
    proposta.value=undefined
    if (d.acao==='CONFIRMAR' && d.referencia && d.problema) {
      proposta.value=d
      mensagens.value.push({usuario:false,texto:d.problema+'\n'+d.mensagem})
    } else if (d.acao==='DETALHAR') {
      mensagens.value.push({usuario:false,texto:d.mensagem})
    } else if (d.atendimentoId) {
      if (d.acao==='IDENTIFICADO' && d.problema) mensagens.value.push({usuario:false,texto:d.problema})
      id=d.atendimentoId
      await consultar()
    } else throw new Falha(502)
  }

  function enviar() {
    const texto=relato.value.trim()
    if (ocupado.value || proposta.value || id || !texto || texto.length>500) return
    mensagens.value.push({usuario:true,texto})
    relato.value=''
    return executar(()=>diagnosticar('diagnostico',{relato:texto}))
  }

  function confirmar(confirmado:boolean) {
    const referencia=proposta.value?.referencia
    if (!referencia || ocupado.value) return
    mensagens.value.push({usuario:true,texto:confirmado?'Sim, é esse o problema.':'Não, é outro problema.'})
    return executar(()=>diagnosticar('diagnostico/confirmacao',{referencia,confirmado}))
  }

  function agir(acao:Acao,label:string) {
    if (!atual.value || ocupado.value || recuperar.value) return
    const { revisao, estado, ordem, mensagem }=atual.value
    return executar(async()=>{
      const dados=await api<Atendimento>('atendimentos/'+id+'/acoes',{revisao,acao})
      // Preservar a pergunta no histórico sem copiar procedimentos anteriores.
      mensagens.value.push({usuario:false,texto:estado==='ETAPA'?'Etapa '+ordem+' · '+mensagem:mensagem})
      mensagens.value.push({usuario:true,texto:label})
      exibir(dados)
    })
  }

  function avaliar(nota:number) {
    if (!atual.value || atual.value.nota || !['TECNICO','RESOLVIDO'].includes(atual.value.estado)
        || ocupado.value || recuperar.value || !Number.isInteger(nota) || nota<1 || nota>5) return
    return executar(async()=>{
      try {
        exibir(await api<Atendimento>('atendimentos/'+id+'/avaliacao',{nota}))
      } catch (e) {
        if (e instanceof Falha && e.status===409) await consultar()
        else throw e
      }
    })
  }

  return { mensagens,proposta,atual,ocupado,erro,recuperar,apenasTecnico,relato,avaliar,
    limpar,enviar,confirmar,agir,recarregar:()=>executar(consultar) }
}
