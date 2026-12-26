-- Migra as tags antigas da empresa para as tags de sistema e remove as antigas. 24/11/2026.
-- Decisão do Carlos (24/11/2026): as tags antigas não importam; podem ser migradas e excluídas.
--   GESTOR (vínculo)            → gestor (tag de sistema)
--   SETOR DA EMPRESA (grupo)    → departamento (tag de sistema)
-- Roda em qualquer cliente (psql, DBeaver), como script, com o proprietário do esquema Cadastro.
-- Pré-requisito: cargas/carga-tags-sistema.sql já aplicada. Idempotente: pode ser reexecutado.
-- Se uma tag antiga ainda for usada em regra de protocolo ou permissão de pasta/arquivo, ela não é
-- excluída: fica inativa e o script avisa (NOTICE) onde está em uso.
BEGIN;

DO $$
BEGIN
  IF (SELECT count(*) FROM Cadastro.TAGS WHERE SN_SISTEMA AND CD_TAG IN ('gestor', 'departamento')) <> 2 THEN
    RAISE EXCEPTION 'Aplique cargas/carga-tags-sistema.sql antes deste ajuste.';
  END IF;
END $$;

-- 1. Vínculos com GESTOR passam a ter gestor (só os ativos, de participação ativa).
INSERT INTO Cadastro.VINCULO_TAGS (ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG, SN_ATIVO, DT_INCLUSAO, DT_ALTERACAO)
SELECT vt.ID_USUARIO_SISTEMA, vt.ID_GRUPO, 'gestor', true, now(), now()
  FROM Cadastro.VINCULO_TAGS vt
  JOIN Cadastro.USUARIO_GRUPOS ug ON ug.ID_USUARIO_SISTEMA = vt.ID_USUARIO_SISTEMA AND ug.ID_GRUPO = vt.ID_GRUPO AND ug.SN_ATIVO
  JOIN Cadastro.USUARIOS_SISTEMA u ON u.ID_USUARIO_SISTEMA = vt.ID_USUARIO_SISTEMA AND u.DT_EXCLUSAO IS NULL
  JOIN Cadastro.GRUPOS g ON g.ID_GRUPO = vt.ID_GRUPO AND g.SN_ATIVO
 WHERE vt.CD_TAG = 'GESTOR' AND vt.SN_ATIVO
ON CONFLICT (ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG) DO UPDATE SET SN_ATIVO = true, DT_ALTERACAO = now();

-- 2. Grupos com SETOR DA EMPRESA passam a ser departamento.
INSERT INTO Cadastro.GRUPO_TAGS (ID_GRUPO, CD_TAG, SN_ATIVA, DT_INCLUSAO, DT_ALTERACAO)
SELECT gt.ID_GRUPO, 'departamento', true, now(), now()
  FROM Cadastro.GRUPO_TAGS gt
 WHERE gt.CD_TAG = 'SETOR DA EMPRESA' AND gt.SN_ATIVA
ON CONFLICT (ID_GRUPO, CD_TAG) DO UPDATE SET SN_ATIVA = true, DT_ALTERACAO = now();

-- 3. Remove as aplicações antigas.
DELETE FROM Cadastro.VINCULO_TAGS WHERE CD_TAG = 'GESTOR';
DELETE FROM Cadastro.GRUPO_TAGS WHERE CD_TAG = 'SETOR DA EMPRESA';
DELETE FROM Cadastro.USUARIO_TAGS WHERE CD_TAG IN ('GESTOR', 'SETOR DA EMPRESA');

-- 4. Exclui as tags antigas; se ainda houver referência (regra de protocolo, permissão), só desativa.
DO $$
DECLARE codigo text;
BEGIN
  FOREACH codigo IN ARRAY ARRAY['GESTOR', 'SETOR DA EMPRESA'] LOOP
    IF NOT EXISTS (SELECT 1 FROM Cadastro.TAGS WHERE CD_TAG = codigo) THEN CONTINUE; END IF;
    BEGIN
      DELETE FROM Cadastro.TAGS WHERE CD_TAG = codigo;
      RAISE NOTICE 'Tag "%" excluída.', codigo;
    EXCEPTION WHEN foreign_key_violation OR restrict_violation THEN
      UPDATE Cadastro.TAGS SET SN_ATIVA = false, DT_ALTERACAO = now() WHERE CD_TAG = codigo;
      RAISE NOTICE 'Tag "%" ainda é usada (%): ficou inativa, não excluída.', codigo, SQLERRM;
    END;
  END LOOP;
END $$;

COMMIT;
