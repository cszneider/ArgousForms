-- Testes do M-04 (decidido em 05/12/2026): itens visuais do formulário, ordem compartilhada com os campos e acesso E/L.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script.
-- Executar como usuário com DML em Cadastro e Processos, com ao menos um usuário cadastrado.
-- Os dados são temporários: a transação sempre termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
-- A ordem repetida é conferida ao fim de cada transação; aqui cada caso usa SET CONSTRAINTS ALL IMMEDIATE para ver a recusa na hora.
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
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO) SELECT prot, u, 'Teste M04', now(), true, 'ZZM04' FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL,
       DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
  SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste M04', false FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT f, ver, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO)
  SELECT v1, prot, 'm04_a', 'S', now() FROM t UNION ALL SELECT v2, prot, 'm04_b', 'S', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL_VERSAO, ID_VARIAVEL, NR_VERSAO, DS_NOME, JS_DEFINICAO, DT_INCLUSAO)
  SELECT gen_random_uuid(), v1, 1, 'A', '{}'::jsonb, now() FROM t UNION ALL SELECT gen_random_uuid(), v2, 1, 'B', '{}'::jsonb, now() FROM t;
INSERT INTO Processos.PROTOCOLO_VERSAO_VARIAVEIS (ID_PROTOCOLO_VERSAO, ID_VARIAVEL, NR_VERSAO) SELECT ver, v1, 1 FROM t UNION ALL SELECT ver, v2, 1 FROM t;
INSERT INTO Processos.FORMULARIO_VARIAVEIS (ID_FORMULARIO, ID_VARIAVEL, TP_ACESSO, NR_ORDEM, SN_OBRIGATORIA, TP_APRESENTACAO)
  SELECT f, v1, 'E', 1, false, '1' FROM t UNION ALL SELECT f, v2, 'L', 3, false, '1' FROM t;
SET CONSTRAINTS ALL IMMEDIATE; SET CONSTRAINTS ALL DEFERRED;

SELECT resultado FROM (VALUES
 -- 1. Tipos e conteúdo
 (1, pg_temp.tenta('seção com título', 'ACEITOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''S'', 2, ''Contexto do pedido'', NULL)', (SELECT f FROM t)))),
 (2, pg_temp.tenta('seção sem título recusada', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''S'', 2, ''  '', NULL)', (SELECT f FROM t)))),
 (3, pg_temp.tenta('seção com texto recusada', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''S'', 2, ''Título'', ''texto'')', (SELECT f FROM t)))),
 (4, pg_temp.tenta('texto de orientação', 'ACEITOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''T'', 2, NULL, ''Avalie a base legal.'')', (SELECT f FROM t)))),
 (5, pg_temp.tenta('texto vazio recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''T'', 2, NULL, '''')', (SELECT f FROM t)))),
 (6, pg_temp.tenta('texto com título recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''T'', 2, ''X'', ''texto'')', (SELECT f FROM t)))),
 (7, pg_temp.tenta('divisor', 'ACEITOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''D'', 2, NULL, NULL)', (SELECT f FROM t)))),
 (8, pg_temp.tenta('divisor com título recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''D'', 2, ''X'', NULL)', (SELECT f FROM t)))),
 (9, pg_temp.tenta('tipo I (imagem) recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''I'', 2, NULL, NULL)', (SELECT f FROM t)))),
 (10, pg_temp.tenta('título com 121 caracteres recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''S'', 2, repeat(''x'', 121), NULL)', (SELECT f FROM t)))),
 -- 2. Ordem compartilhada
 (11, pg_temp.tenta('item na posição de um campo recusado', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''D'', 1, NULL, NULL)', (SELECT f FROM t)))),
 (12, pg_temp.tenta('dois itens na mesma posição recusados', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''D'', 2, NULL, NULL), (gen_random_uuid(), %L, ''D'', 2, NULL, NULL)', (SELECT f FROM t), (SELECT f FROM t)))),
 (13, pg_temp.tenta('campo movido para a posição de outro recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET NR_ORDEM = 3 WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t)))),
 (14, pg_temp.tenta('troca de posições linha a linha aceita', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET NR_ORDEM = 3 WHERE ID_VARIAVEL = %L; UPDATE Processos.FORMULARIO_VARIAVEIS SET NR_ORDEM = 1 WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t), (SELECT v2 FROM t)))),
 (15, pg_temp.tenta('ordem 0 recusada', 'RECUSOU', format('INSERT INTO Processos.FORMULARIO_ELEMENTOS VALUES (gen_random_uuid(), %L, ''D'', 0, NULL, NULL)', (SELECT f FROM t)))),
 (16, pg_temp.tenta('campo com ordem 0 recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET NR_ORDEM = 0 WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t)))),
 -- 3. Acesso
 (17, pg_temp.tenta('acesso L', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET TP_ACESSO = ''L'' WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t)))),
 (18, pg_temp.tenta('acesso C recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET TP_ACESSO = ''C'' WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t)))),
 (19, pg_temp.tenta('acesso P recusado', 'RECUSOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET TP_ACESSO = ''P'' WHERE ID_VARIAVEL = %L', (SELECT v1 FROM t))))
) AS r(n, resultado) ORDER BY n;

-- 4. Versão publicada: os itens visuais usam a mesma trava das demais definições (testada em testar-processos.sql).
SELECT CASE WHEN count(*) = 1 THEN 'ok    ' ELSE 'FALHA ' END || 'trava de versão publicada nos itens visuais -> ' || count(*) || ' trigger(s)'
FROM pg_trigger tg JOIN pg_proc p ON p.oid = tg.tgfoid
WHERE tg.tgrelid = 'Processos.FORMULARIO_ELEMENTOS'::regclass AND p.proname = 'bloquear_definicao_publicada' AND NOT tg.tgisinternal;

ROLLBACK;
