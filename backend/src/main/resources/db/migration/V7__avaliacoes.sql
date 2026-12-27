CREATE TABLE avaliacoes (
    atendimento_id uuid PRIMARY KEY REFERENCES atendimentos(id),
    nota smallint NOT NULL CHECK (nota BETWEEN 1 AND 5),
    avaliado_em timestamptz NOT NULL DEFAULT now()
);
