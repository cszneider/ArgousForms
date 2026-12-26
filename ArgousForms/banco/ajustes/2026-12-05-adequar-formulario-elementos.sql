-- Ajuste da base atual: itens visuais do formulário e domínio do acesso ao campo (M-04, decidido em 05/12/2026).
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script, com o proprietário dos esquemas.
-- Idempotente: pode ser reexecutado.
-- Dados: TP_ACESSO fora de E/L vira E. Em formulários de rascunho com ordem repetida ou menor que 1, renumera os campos
-- mantendo a ordem atual (versões publicadas não mudam; se alguma tiver ordem menor que 1, o check recusa: exclua o protocolo de teste).
BEGIN;

-- Sem produção (Carlos, 05/12/2026): valores fora do domínio são convertidos, não bloqueiam o ajuste.
UPDATE Processos.FORMULARIO_VARIAVEIS SET TP_ACESSO = 'E' WHERE TP_ACESSO NOT IN ('E', 'L');

-- Renumera rascunhos com ordem repetida ou menor que 1 (1, 2, 3… na ordem atual).
UPDATE Processos.FORMULARIO_VARIAVEIS fv SET NR_ORDEM = r.nova
FROM (SELECT fv2.ID_FORMULARIO, fv2.ID_VARIAVEL,
             row_number() OVER (PARTITION BY fv2.ID_FORMULARIO ORDER BY fv2.NR_ORDEM, fv2.ID_VARIAVEL)::smallint AS nova
      FROM Processos.FORMULARIO_VARIAVEIS fv2
      WHERE fv2.ID_FORMULARIO IN (
          SELECT x.ID_FORMULARIO FROM Processos.FORMULARIO_VARIAVEIS x JOIN Processos.FORMULARIOS f USING (ID_FORMULARIO)
            JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
          WHERE v.NR_VERSAO = -1
          GROUP BY x.ID_FORMULARIO HAVING count(*) <> count(DISTINCT x.NR_ORDEM) OR min(x.NR_ORDEM) < 1)) r
WHERE fv.ID_FORMULARIO = r.ID_FORMULARIO AND fv.ID_VARIAVEL = r.ID_VARIAVEL AND fv.NR_ORDEM IS DISTINCT FROM r.nova;

ALTER TABLE Processos.FORMULARIO_VARIAVEIS DROP CONSTRAINT IF EXISTS ck_formulario_acesso;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT ck_formulario_acesso CHECK (TP_ACESSO IN ('E', 'L'));
ALTER TABLE Processos.FORMULARIO_VARIAVEIS DROP CONSTRAINT IF EXISTS ck_formulario_ordem;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT ck_formulario_ordem CHECK (NR_ORDEM > 0);
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.TP_ACESSO IS 'M-04: E o campo é preenchido nesta etapa (se já tinha valor de etapa anterior, pode ser corrigido); L só exibe.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.NR_ORDEM IS 'Posição no formulário, numa sequência única com FORMULARIO_ELEMENTOS (validada por trigger ao fim da transação).';

CREATE TABLE IF NOT EXISTS Processos.FORMULARIO_ELEMENTOS
(
	ID_ELEMENTO UUID NOT NULL,
	ID_FORMULARIO UUID NOT NULL REFERENCES Processos.FORMULARIOS (ID_FORMULARIO) ON UPDATE RESTRICT ON DELETE RESTRICT,
	TP_ELEMENTO Char(1) NOT NULL CONSTRAINT ck_elemento_tipo CHECK (TP_ELEMENTO IN ('S', 'T', 'D')),
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_elemento_ordem CHECK (NR_ORDEM > 0),
	DS_TITULO Varchar(120) NULL ,
	TX_CONTEUDO Text NULL ,
 primary key (ID_ELEMENTO),
	CONSTRAINT ck_elemento_conteudo CHECK ((TP_ELEMENTO = 'S' AND BTRIM(COALESCE(DS_TITULO, '')) <> '' AND TX_CONTEUDO IS NULL)
	  OR (TP_ELEMENTO = 'T' AND BTRIM(COALESCE(TX_CONTEUDO, '')) <> '' AND DS_TITULO IS NULL)
	  OR (TP_ELEMENTO = 'D' AND DS_TITULO IS NULL AND TX_CONTEUDO IS NULL))
);
CREATE INDEX IF NOT EXISTS ElementoPorOrdem ON Processos.FORMULARIO_ELEMENTOS (ID_FORMULARIO, NR_ORDEM);
COMMENT ON TABLE Processos.FORMULARIO_ELEMENTOS IS 'M-04: itens visuais do formulário da etapa (título de seção, texto de orientação, divisor), intercalados com os campos pela ordem compartilhada com FORMULARIO_VARIAVEIS.';
COMMENT ON COLUMN Processos.FORMULARIO_ELEMENTOS.TP_ELEMENTO IS 'S título de seção; T texto de orientação; D divisor.';

DROP TRIGGER IF EXISTS trg_formulario_elementos_publicados ON Processos.FORMULARIO_ELEMENTOS;
CREATE TRIGGER trg_formulario_elementos_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.FORMULARIO_ELEMENTOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('formulario');

CREATE OR REPLACE FUNCTION Processos.validar_ordem_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE repetida smallint;
BEGIN
    SELECT ordem INTO repetida FROM (
        SELECT NR_ORDEM AS ordem FROM Processos.FORMULARIO_VARIAVEIS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO
        UNION ALL
        SELECT NR_ORDEM FROM Processos.FORMULARIO_ELEMENTOS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO
    ) ordens GROUP BY ordem HAVING count(*) > 1 LIMIT 1;
    IF repetida IS NOT NULL THEN
        RAISE EXCEPTION 'Dois itens do formulário estão na mesma posição (%). Campos e itens visuais dividem a mesma ordem.', repetida;
    END IF;
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS trg_ordem_formulario_variaveis ON Processos.FORMULARIO_VARIAVEIS;
CREATE CONSTRAINT TRIGGER trg_ordem_formulario_variaveis AFTER INSERT OR UPDATE OF ID_FORMULARIO, NR_ORDEM ON Processos.FORMULARIO_VARIAVEIS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_ordem_formulario();
DROP TRIGGER IF EXISTS trg_ordem_formulario_elementos ON Processos.FORMULARIO_ELEMENTOS;
CREATE CONSTRAINT TRIGGER trg_ordem_formulario_elementos AFTER INSERT OR UPDATE OF ID_FORMULARIO, NR_ORDEM ON Processos.FORMULARIO_ELEMENTOS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_ordem_formulario();

COMMIT;
