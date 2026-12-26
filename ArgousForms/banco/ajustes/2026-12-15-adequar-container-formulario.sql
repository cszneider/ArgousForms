-- Ajuste 15/12/2026 — M-04: container no formulário (dois campos lado a lado na mesma linha).
-- FORMULARIO_ELEMENTOS ganha o tipo C e a divisão (1 = 1/3+2/3, 2 = 1/2+1/2, 3 = 2/3+1/3).
-- FORMULARIO_VARIAVEIS: o campo no container aponta para ele (ID_ELEMENTO_PAI) e diz o lado (E/D); não tem ordem própria.
-- Pode rodar mais de uma vez. Não altera dados existentes: todo campo atual continua solto, com ordem.

ALTER TABLE Processos.FORMULARIO_ELEMENTOS ADD COLUMN IF NOT EXISTS TP_DIVISAO Char(1) NULL;
ALTER TABLE Processos.FORMULARIO_ELEMENTOS DROP CONSTRAINT IF EXISTS ck_elemento_tipo;
ALTER TABLE Processos.FORMULARIO_ELEMENTOS ADD CONSTRAINT ck_elemento_tipo CHECK (TP_ELEMENTO IN ('S', 'T', 'D', 'C'));
ALTER TABLE Processos.FORMULARIO_ELEMENTOS DROP CONSTRAINT IF EXISTS ck_elemento_conteudo;
ALTER TABLE Processos.FORMULARIO_ELEMENTOS ADD CONSTRAINT ck_elemento_conteudo CHECK ((TP_ELEMENTO = 'S' AND BTRIM(COALESCE(DS_TITULO, '')) <> '' AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NULL)
  OR (TP_ELEMENTO = 'T' AND BTRIM(COALESCE(TX_CONTEUDO, '')) <> '' AND DS_TITULO IS NULL AND TP_DIVISAO IS NULL)
  OR (TP_ELEMENTO = 'D' AND DS_TITULO IS NULL AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NULL)
  OR (TP_ELEMENTO = 'C' AND DS_TITULO IS NULL AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NOT NULL AND TP_DIVISAO IN ('1', '2', '3')));

ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD COLUMN IF NOT EXISTS ID_ELEMENTO_PAI UUID NULL;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD COLUMN IF NOT EXISTS TP_LADO Char(1) NULL;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ALTER COLUMN NR_ORDEM DROP NOT NULL;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS DROP CONSTRAINT IF EXISTS ck_formulario_posicao;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT ck_formulario_posicao CHECK ((ID_ELEMENTO_PAI IS NULL AND TP_LADO IS NULL AND NR_ORDEM IS NOT NULL)
  OR (ID_ELEMENTO_PAI IS NOT NULL AND TP_LADO IS NOT NULL AND TP_LADO IN ('E', 'D') AND NR_ORDEM IS NULL));
ALTER TABLE Processos.FORMULARIO_VARIAVEIS DROP CONSTRAINT IF EXISTS formulario_variaveis_id_elemento_pai_fkey;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT formulario_variaveis_id_elemento_pai_fkey FOREIGN KEY (ID_ELEMENTO_PAI)
  REFERENCES Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO) ON UPDATE RESTRICT ON DELETE RESTRICT;
CREATE UNIQUE INDEX IF NOT EXISTS CampoPorLadoContainer ON Processos.FORMULARIO_VARIAVEIS (ID_ELEMENTO_PAI, TP_LADO);

COMMENT ON COLUMN Processos.FORMULARIO_ELEMENTOS.TP_ELEMENTO IS 'S painel (título de seção); T texto; D divisor; C container (uma linha com dois campos lado a lado).';
COMMENT ON COLUMN Processos.FORMULARIO_ELEMENTOS.TP_DIVISAO IS 'Só no container: 1 = 1/3 + 2/3; 2 = 1/2 + 1/2; 3 = 2/3 + 1/3.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.ID_ELEMENTO_PAI IS 'Container (FORMULARIO_ELEMENTOS tipo C) em que o campo está; nulo = campo solto, com NR_ORDEM.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.TP_LADO IS 'Lado do campo no container: E esquerda, D direita. Um campo por lado.';

-- Regras (copiadas de regras/validar-processos.sql)
CREATE OR REPLACE FUNCTION Processos.validar_formulario_variavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.FORMULARIOS f JOIN Processos.PROTOCOLO_VERSAO_VARIAVEIS v
                   ON v.ID_PROTOCOLO_VERSAO = f.ID_PROTOCOLO_VERSAO WHERE f.ID_FORMULARIO = NEW.ID_FORMULARIO
                   AND v.ID_VARIAVEL = NEW.ID_VARIAVEL) THEN
        RAISE EXCEPTION 'Variável do formulário não está selecionada na versão do Protocolo.';
    END IF;
    IF NEW.ID_ELEMENTO_PAI IS NOT NULL AND NOT EXISTS (SELECT 1 FROM Processos.FORMULARIO_ELEMENTOS e
                   WHERE e.ID_ELEMENTO = NEW.ID_ELEMENTO_PAI AND e.ID_FORMULARIO = NEW.ID_FORMULARIO AND e.TP_ELEMENTO = 'C') THEN
        RAISE EXCEPTION 'O campo só pode ficar num container do mesmo formulário.';
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION Processos.validar_ordem_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE repetida smallint;
BEGIN
    SELECT ordem INTO repetida FROM (
        SELECT NR_ORDEM AS ordem FROM Processos.FORMULARIO_VARIAVEIS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO AND NR_ORDEM IS NOT NULL
        UNION ALL
        SELECT NR_ORDEM FROM Processos.FORMULARIO_ELEMENTOS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO
    ) ordens GROUP BY ordem HAVING count(*) > 1 LIMIT 1;
    IF repetida IS NOT NULL THEN
        RAISE EXCEPTION 'Dois itens do formulário estão na mesma posição (%). Campos e itens visuais dividem a mesma ordem.', repetida;
    END IF;
    RETURN NULL;
END;
$$;

-- M-04 (15/12): um container com campos não pode mudar de tipo nem de formulário.
CREATE OR REPLACE FUNCTION Processos.validar_container_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.TP_ELEMENTO = 'C' AND (NEW.TP_ELEMENTO <> 'C' OR NEW.ID_FORMULARIO <> OLD.ID_FORMULARIO)
       AND EXISTS (SELECT 1 FROM Processos.FORMULARIO_VARIAVEIS WHERE ID_ELEMENTO_PAI = OLD.ID_ELEMENTO) THEN
        RAISE EXCEPTION 'O container tem campos: tire os campos antes de mudar o container.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_container_formulario ON Processos.FORMULARIO_ELEMENTOS;
CREATE TRIGGER trg_validar_container_formulario BEFORE UPDATE ON Processos.FORMULARIO_ELEMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_container_formulario();
