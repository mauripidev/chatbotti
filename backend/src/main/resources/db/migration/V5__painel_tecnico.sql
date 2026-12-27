ALTER TABLE categorias ADD COLUMN versao bigint NOT NULL DEFAULT 1;

CREATE TABLE historico_grupos (
    categoria_id bigint NOT NULL REFERENCES categorias,
    versao bigint NOT NULL,
    instante timestamptz NOT NULL DEFAULT now(),
    grupo_anterior bigint NOT NULL REFERENCES grupos_categoria,
    grupo_novo bigint NOT NULL REFERENCES grupos_categoria,
    PRIMARY KEY (categoria_id,versao)
);

CREATE INDEX idx_atendimentos_data ON atendimentos(criado_em DESC,id);
CREATE INDEX idx_atendimentos_estado_data ON atendimentos(estado,criado_em DESC,id);
CREATE INDEX idx_auditoria_origem ON registros_auditoria(id_origem,id DESC);
CREATE INDEX idx_auditoria_lote ON registros_auditoria(importacao_id,id_origem);
