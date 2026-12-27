CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS unaccent;

-- Mantém a descrição original intacta e atualiza a busca na mesma transação.
ALTER TABLE problemas ADD COLUMN texto_busca text;
CREATE FUNCTION normalizar_busca() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.texto_busca := lower(unaccent(NEW.descricao));
    RETURN NEW;
END $$;
CREATE TRIGGER atualizar_busca BEFORE INSERT OR UPDATE OF descricao ON problemas
FOR EACH ROW EXECUTE FUNCTION normalizar_busca();
UPDATE problemas SET texto_busca=lower(unaccent(descricao));
ALTER TABLE problemas ALTER COLUMN texto_busca SET NOT NULL;
CREATE INDEX idx_busca_portugues ON problemas USING gin(to_tsvector('portuguese',texto_busca)) WHERE ativo;
CREATE INDEX idx_busca_similar ON problemas USING gin(texto_busca gin_trgm_ops) WHERE ativo;
