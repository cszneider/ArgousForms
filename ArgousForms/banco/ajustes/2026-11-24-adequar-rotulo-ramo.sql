-- Ajuste da base atual: rótulo do ramo no fluxo (M-01 a2). 24/11/2026.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script, com o proprietário dos esquemas.
-- Idempotente: pode ser reexecutado. Não altera dados (a coluna nasce vazia em todos os encaminhamentos).
-- Escrito antes da modelagem: o CASE deve ganhar a mesma coluna (DDL.md, pendência de modelagem).
BEGIN;

ALTER TABLE Processos.ENCAMINHAMENTOS
  ADD COLUMN IF NOT EXISTS DS_ROTULO Varchar(40) NULL
  CONSTRAINT ck_encaminhamento_rotulo CHECK (DS_ROTULO IS NULL OR BTRIM(DS_ROTULO) <> '');

COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.DS_ROTULO IS 'M-01 (a2): rótulo curto do ramo no fluxo ("Sim", "Não", "Acima de R$ 10 mil"). Opcional; sem rótulo, a tela mostra a condição encurtada. A decisão em si não tem nome.';

COMMIT;
