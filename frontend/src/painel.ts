export const dataHora=(data:string)=>new Date(data).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo'})
export const nomes:Record<string,string>={
  INICIAL:'Aguardando início',AUTORIZACAO:'Aguardando autorização',ETAPA:'Em andamento',
  RESOLVIDO:'Resolvido',TECNICO:'Encaminhado ao técnico',DIAGNOSTICO:'Diagnóstico',
  INICIAR:'Início',AUTORIZAR:'Autorização concedida',RECUSAR:'Autorização recusada',
  CONTINUAR:'Continuar',REVISAR:'Revisão',ATIVAR:'Ativação',DESATIVAR:'Desativação',
  INSERIR:'Inclusão',ATUALIZAR:'Atualização'
}
export const motivos:Record<string,string>={
  SEM_DIAGNOSTICO_SEGURO:'Sem diagnóstico seguro',PROCEDIMENTO_BLOQUEADO:'Procedimento bloqueado',
  SOLICITADO:'Pedido do usuário',AUTORIZACAO_RECUSADA:'Autorização recusada',
  ETAPAS_ESGOTADAS:'Etapas esgotadas',BASE_ALTERADA_OU_BLOQUEADA:'Base alterada ou bloqueada'
}
