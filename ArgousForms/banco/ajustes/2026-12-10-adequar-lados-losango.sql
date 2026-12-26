-- Ajuste da base atual: cantos de entrada e saídas do losango (M-01, 10/12/2026; T17).
-- Roda em qualquer cliente (psql, DBeaver). Idempotente. Não altera dados (nulos = posição padrão).
BEGIN;

ALTER TABLE Processos.ENCAMINHAMENTOS ADD COLUMN IF NOT EXISTS TP_LADO_ENTRADA Char(1) NULL;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD COLUMN IF NOT EXISTS TP_LADO_SIM Char(1) NULL;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD COLUMN IF NOT EXISTS TP_LADO_NAO Char(1) NULL;
ALTER TABLE Processos.ENCAMINHAMENTOS DROP CONSTRAINT IF EXISTS ck_encaminhamento_lados;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD CONSTRAINT ck_encaminhamento_lados CHECK ((TP_LADO_ENTRADA IS NULL AND TP_LADO_SIM IS NULL AND TP_LADO_NAO IS NULL)
  OR (TP_ENCAMINHAMENTO = 'T' AND TP_LADO_ENTRADA IS NOT NULL AND TP_LADO_SIM IS NOT NULL AND TP_LADO_NAO IS NOT NULL AND TP_LADO_ENTRADA IN ('C','D','B','E') AND TP_LADO_SIM IN ('C','D','B','E') AND TP_LADO_NAO IN ('C','D','B','E')
      AND TP_LADO_ENTRADA <> TP_LADO_SIM AND TP_LADO_ENTRADA <> TP_LADO_NAO AND TP_LADO_SIM <> TP_LADO_NAO));
COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.TP_LADO_ENTRADA IS 'M-01 (T17): canto do losango (C cima, D direita, B baixo, E esquerda) da entrada; TP_LADO_SIM e TP_LADO_NAO das saídas. Os três juntos, distintos, só em T. Nulos: padrão (entrada C, Sim E, Não D).';

COMMIT;
