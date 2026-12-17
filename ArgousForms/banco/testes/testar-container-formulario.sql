-- Testes do container no formulário (M-04, 15/12/2026): dois campos lado a lado.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script.
-- Executar como usuário com DML em Cadastro e Processos, com ao menos um usuário cadastrado.
-- Os dados são temporários: a transação sempre termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
BEGIN;

CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; SET CONSTRAINTS ALL IMMEDIATE; SET CONSTRAINTS ALL DEFERRED; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;

-- Cenário: protocolo em rascunho com um formulário e dois campos (ordens 1 e 3); depois uma versão publicada.
CREATE TEMP TABLE t ON COMMIT DROP AS SELECT
  (SELECT ID_USUARIO_SISTEMA FROM Cadastro.USUARIOS_SISTEMA WHERE DT_EXCLUSAO IS NULL ORDER BY DT_INCLUSAO LIMIT 1) u,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() f, gen_random_uuid() v1, gen_random_uuid() v2;
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO) SELECT prot, u, 'Teste CNT', now(), true, 'ZZCNT' FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL,
       DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
  SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste CNT', false FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT f, ver, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO)
  SELECT v1, prot, 'cnt_a', 'S', now() FROM t UNION ALL SELECT v2, prot, 'cnt_b', 'S', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL_VERSAO, ID_VARIAVEL, NR_VERSAO, DS_NOME, JS_DEFINICAO, DT_INCLUSAO)
  SELECT gen_random_uuid(), v1, 1, 'A', '{}'::jsonb, now() FROM t UNION ALL SELECT gen_random_uuid(), v2, 1, 'B', '{}'::jsonb, now() FROM t;
INSERT INTO Processos.PROTOCOLO_VERSAO_VARIAVEIS (ID_PROTOCOLO_VERSAO, ID_VARIAVEL, NR_VERSAO) SELECT ver, v1, 1 FROM t UNION ALL SELECT ver, v2, 1 FROM t;
INSERT INTO Processos.FORMULARIO_VARIAVEIS (ID_FORMULARIO, ID_VARIAVEL, TP_ACESSO, NR_ORDEM, SN_OBRIGATORIA, TP_APRESENTACAO)
  SELECT f, v1, 'E', 1, false, '1' FROM t UNION ALL SELECT f, v2, 'L', 3, false, '1' FROM t;
-- Container na ordem 2, e um segundo formulário com outro container.
ALTER TABLE t ADD COLUMN c uuid DEFAULT gen_random_uuid(), ADD COLUMN f2 uuid DEFAULT gen_random_uuid(), ADD COLUMN c2 uuid DEFAULT gen_random_uuid(), ADD COLUMN d uuid DEFAULT gen_random_uuid();
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT f2, ver, 'F2', now() FROM t;
INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM, TP_DIVISAO) SELECT c, f, 'C', 2, '1' FROM t
  UNION ALL SELECT c2, f2, 'C', 1, '2' FROM t;
INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM) SELECT d, f, 'D', 4 FROM t;
SET CONSTRAINTS ALL IMMEDIATE; SET CONSTRAINTS ALL DEFERRED;

SELECT resultado FROM (VALUES
 (1, pg_temp.tenta('container 1/3+2/3', 'ACEITOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM, TP_DIVISAO) VALUES (gen_random_uuid(), %L, ''C'', 5, ''3'')', (SELECT f FROM t)))),
 (2, pg_temp.tenta('container sem divisão recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM) VALUES (gen_random_uuid(), %L, ''C'', 5)', (SELECT f FROM t)))),
 (3, pg_temp.tenta('divisão 4 recusada', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM, TP_DIVISAO) VALUES (gen_random_uuid(), %L, ''C'', 5, ''4'')', (SELECT f FROM t)))),
 (4, pg_temp.tenta('divisão em painel recusada', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO, ID_FORMULARIO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TP_DIVISAO) VALUES (gen_random_uuid(), %L, ''S'', 5, ''P'', ''2'')', (SELECT f FROM t)))),
 (5, pg_temp.tenta('campo vai para a esquerda do container', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT c FROM t), (SELECT v1 FROM t)))),
 (6, pg_temp.tenta('os dois campos no container, ordem nula nos dois', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = CASE ID_VARIAVEL WHEN %L THEN ''E'' ELSE ''D'' END, NR_ORDEM = NULL WHERE ID_FORMULARIO = %L', (SELECT c FROM t), (SELECT v1 FROM t), (SELECT f FROM t)))),
 (7, pg_temp.tenta('dois campos no mesmo lado recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_FORMULARIO = %L', (SELECT c FROM t), (SELECT f FROM t)))),
 (8, pg_temp.tenta('campo no container com ordem recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'' WHERE ID_VARIAVEL = %L', (SELECT c FROM t), (SELECT v1 FROM t)))),
 (9, pg_temp.tenta('campo no container sem lado recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT c FROM t), (SELECT v1 FROM t)))),
 (10, pg_temp.tenta('lado inválido recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''X'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT c FROM t), (SELECT v1 FROM t)))),
 (11, pg_temp.tenta('campo solto sem ordem recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t)))),
 (12, pg_temp.tenta('container de outro formulário recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT c2 FROM t), (SELECT v1 FROM t)))),
 (13, pg_temp.tenta('campo dentro de um divisor recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L', (SELECT d FROM t), (SELECT v1 FROM t)))),
 (14, pg_temp.tenta('excluir container com campo recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L; DELETE FROM Processos.FORMULARIO_ELEMENTOS WHERE ID_ELEMENTO = %L', (SELECT c FROM t), (SELECT v1 FROM t), (SELECT c FROM t)))),
 (15, pg_temp.tenta('excluir container vazio', 'ACEITOU', format('DELETE FROM Processos.FORMULARIO_ELEMENTOS WHERE ID_ELEMENTO = %L', (SELECT c FROM t)))),
 (16, pg_temp.tenta('container com campo não vira divisor', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L; UPDATE Processos.FORMULARIO_ELEMENTOS SET TP_ELEMENTO = ''D'', TP_DIVISAO = NULL WHERE ID_ELEMENTO = %L', (SELECT c FROM t), (SELECT v1 FROM t), (SELECT c FROM t)))),
 (17, pg_temp.tenta('container na mesma ordem de um campo recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_ELEMENTOS SET NR_ORDEM = 1 WHERE ID_ELEMENTO = %L', (SELECT c FROM t)))),
 (18, pg_temp.tenta('campo sai do container e volta a ter ordem', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = %L, TP_LADO = ''E'', NR_ORDEM = NULL WHERE ID_VARIAVEL = %L; UPDATE Processos.FORMULARIO_VARIAVEIS SET ID_ELEMENTO_PAI = NULL, TP_LADO = NULL, NR_ORDEM = 5 WHERE ID_VARIAVEL = %L', (SELECT c FROM t), (SELECT v1 FROM t), (SELECT v1 FROM t))))
) r(n, resultado) ORDER BY n;

ROLLBACK;
