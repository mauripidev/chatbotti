CREATE TABLE atendimentos (
    id uuid PRIMARY KEY,
    titular uuid NOT NULL,
    id_origem bigint REFERENCES problemas(id_origem),
    versao_problema bigint,
    estado text NOT NULL CHECK (estado IN ('INICIAL','AUTORIZACAO','ETAPA','RESOLVIDO','TECNICO')),
    ordem integer NOT NULL DEFAULT 0 CHECK (ordem >= 0),
    revisao bigint NOT NULL DEFAULT 0,
    motivo text,
    criado_em timestamptz NOT NULL DEFAULT now(),
    encerrado_em timestamptz,
    CHECK ((id_origem IS NULL) = (versao_problema IS NULL)),
    CHECK (id_origem IS NOT NULL OR estado='TECNICO'),
    CHECK ((estado IN ('RESOLVIDO','TECNICO')) = (encerrado_em IS NOT NULL))
);

-- Histórico de transições sem guardar relatos, credenciais ou procedimentos.
CREATE TABLE etapas_atendimento (
    atendimento_id uuid NOT NULL REFERENCES atendimentos,
    revisao bigint NOT NULL,
    instante timestamptz NOT NULL DEFAULT now(),
    acao text NOT NULL,
    ordem integer NOT NULL,
    estado text NOT NULL,
    PRIMARY KEY (atendimento_id,revisao)
);
