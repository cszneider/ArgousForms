-- Testes do cache das consultas ao ERP (Cadastro.INTEGRACAO_CACHE). 14/12/2026. Termina em ROLLBACK.
BEGIN;
CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;
CREATE FUNCTION pg_temp.ins(chave text, consulta text, val text, prot text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Cadastro.INTEGRACAO_CACHE (ID_CACHE, ID_PROTOCOLO, CD_CONSULTA, DS_CHAVE, JS_RESPOSTA, DT_CONSULTA, DT_VALIDADE) VALUES (md5(random()::text) || md5(random()::text), %s, %L, %L, ''{"nome":"Fulano","lotacao":{"cidade":"Lajeado"}}''::jsonb, now(), %s)', prot, consulta, chave, val);
$f$;
SELECT r FROM (VALUES
 (1, pg_temp.tenta('resposta com validade, fora de protocolo', 'ACEITOU', pg_temp.ins('12345', 'funcionario', 'now() + interval ''1 day''', 'NULL'))),
 (2, pg_temp.tenta('validade no passado', 'RECUSOU', pg_temp.ins('12345', 'funcionario', 'now() - interval ''1 hour''', 'NULL'))),
 (3, pg_temp.tenta('sem validade', 'RECUSOU', pg_temp.ins('12345', 'funcionario', 'NULL', 'NULL'))),
 (4, pg_temp.tenta('chave em branco', 'RECUSOU', pg_temp.ins(' ', 'funcionario', 'now() + interval ''1 day''', 'NULL'))),
 (5, pg_temp.tenta('protocolo inexistente', 'RECUSOU', pg_temp.ins('12345', 'funcionario', 'now() + interval ''1 day''', 'gen_random_uuid()'))),
 (6, pg_temp.tenta('sub-campo do JSON por caminho', 'ACEITOU', 'DO $x$ BEGIN IF (SELECT ''{"lotacao":{"cidade":"Lajeado"}}''::jsonb #>> ''{lotacao,cidade}'') <> ''Lajeado'' THEN RAISE EXCEPTION ''caminho''; END IF; END $x$'))
) AS x(n, r) ORDER BY n;
ROLLBACK;
