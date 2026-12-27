CREATE TABLE usuarios (
    login varchar(60) PRIMARY KEY,
    senha_hash text NOT NULL,
    perfil text NOT NULL CHECK (perfil IN ('ADMIN','TECNICO','AUDITOR')),
    ativo boolean NOT NULL DEFAULT true,
    versao bigint NOT NULL DEFAULT 1,
    criado_em timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE eventos_acesso (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    instante timestamptz NOT NULL DEFAULT now(),
    responsavel varchar(60) NOT NULL REFERENCES usuarios,
    acao text NOT NULL,
    alvo varchar(60) NOT NULL REFERENCES usuarios
);
ALTER TABLE registros_auditoria ADD COLUMN responsavel varchar(60) REFERENCES usuarios;
ALTER TABLE historico_grupos ADD COLUMN responsavel varchar(60) REFERENCES usuarios;
ALTER TABLE importacoes_planilha ADD COLUMN responsavel varchar(60) REFERENCES usuarios;
CREATE INDEX idx_atendimentos_encerrados ON atendimentos(encerrado_em) WHERE encerrado_em IS NOT NULL;
