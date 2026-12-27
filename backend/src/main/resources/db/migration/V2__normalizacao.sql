CREATE TABLE grupos_categoria (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 nome varchar(150) NOT NULL UNIQUE
);
CREATE TABLE categorias (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 nome varchar(150) NOT NULL UNIQUE,
 grupo_id bigint NOT NULL REFERENCES grupos_categoria
);
CREATE FUNCTION grupo_de(nome text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
 SELECT CASE WHEN nome LIKE 'Hardware - %' THEN 'Hardware'
             WHEN nome LIKE 'Periféricos - %' THEN 'Periféricos'
             ELSE nome END
$$;
INSERT INTO grupos_categoria(nome) SELECT DISTINCT grupo_de(categoria) FROM problemas;
INSERT INTO categorias(nome,grupo_id)
 SELECT DISTINCT categoria,g.id FROM problemas JOIN grupos_categoria g ON g.nome=grupo_de(categoria);

ALTER TABLE problemas ADD COLUMN categoria_id bigint REFERENCES categorias,
 ADD COLUMN ativo boolean NOT NULL DEFAULT true,
 ADD COLUMN versao bigint NOT NULL DEFAULT 1,
 ADD COLUMN revisao_anterior boolean;
UPDATE problemas p SET categoria_id=c.id,revisao_anterior=p.revisado,revisado=false
 FROM categorias c WHERE p.categoria=c.nome;
ALTER TABLE problemas ALTER COLUMN categoria_id SET NOT NULL;
CREATE TABLE etapas_solucao (
 problema_id bigint NOT NULL REFERENCES problemas,
 ordem integer NOT NULL CHECK(ordem>0),
 instrucao text NOT NULL CHECK(btrim(instrucao)<>''),
 risco varchar(15) NOT NULL DEFAULT 'PENDENTE' CHECK(risco IN ('PENDENTE','BAIXO','MODERADO','ALTO')),
 revisado boolean NOT NULL DEFAULT false,
 CHECK(NOT revisado OR risco <> 'PENDENTE'),
 PRIMARY KEY(problema_id,ordem)
);
CREATE FUNCTION separar_etapas(original text) RETURNS TABLE(ordem integer,instrucao text)
LANGUAGE plpgsql AS $$
DECLARE linha text; numero integer:=0;
BEGIN
 FOR linha IN SELECT regexp_split_to_table(replace(original,E'\r\n',E'\n'), E'\\n(?=[0-9]+[.)])')
 LOOP
   numero:=numero+1;
   IF linha !~ ('^'||numero||'[.)][[:space:]]+[^[:space:]]') THEN
     RAISE EXCEPTION 'Numeração de etapas inválida' USING ERRCODE='22000';
   END IF;
   ordem:=numero;
   instrucao:=regexp_replace(linha,'^[0-9]+[.)][[:space:]]+','');
   RETURN NEXT;
 END LOOP;
END $$;
INSERT INTO etapas_solucao(problema_id,ordem,instrucao)
 SELECT p.id,e.* FROM problemas p CROSS JOIN LATERAL separar_etapas(p.solucao_original) e;

CREATE TABLE importacoes_planilha (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 instante timestamptz NOT NULL DEFAULT now(),
 inseridos integer NOT NULL, atualizados integer NOT NULL,
 inalterados integer NOT NULL, rejeitados integer NOT NULL,
 resultado text NOT NULL
);
CREATE TABLE registros_auditoria (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 instante timestamptz NOT NULL DEFAULT now(),
 id_origem bigint NOT NULL, versao bigint NOT NULL,
 acao text NOT NULL, ordem integer, risco text, aprovado boolean,
 importacao_id bigint REFERENCES importacoes_planilha
);
