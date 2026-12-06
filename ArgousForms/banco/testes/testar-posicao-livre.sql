-- Testes do M-01 (a3) revisto em 04/12/2026: posição livre e tamanho dos blocos do fluxo.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script.
-- Executar como usuário com DML em Cadastro e Processos, com ao menos um usuário cadastrado.
-- Os dados são temporários: a transação sempre termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
BEGIN;

CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;

-- Cenário: protocolo em rascunho com A (inicial) -> decisão (T para B, E para C); B e C finais.
CREATE TEMP TABLE t ON COMMIT DROP AS SELECT
  (SELECT ID_USUARIO_SISTEMA FROM Cadastro.USUARIOS_SISTEMA WHERE DT_EXCLUSAO IS NULL ORDER BY DT_INCLUSAO LIMIT 1) u,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() f,
  gen_random_uuid() a, gen_random_uuid() b, gen_random_uuid() c, gen_random_uuid() et, gen_random_uuid() ee;
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO) SELECT prot, u, 'Teste posição', now(), true, 'ZZPOS' FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL,
       DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
  SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste posição', false FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT f, ver, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y)
  SELECT a, ver, f, 'A', 0, 0 FROM t UNION ALL SELECT b, ver, f, 'B', 0, 200 FROM t UNION ALL SELECT c, ver, f, 'C', 300, 200 FROM t;
INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TX_TESTE, ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO)
  SELECT ee, ver, 'E', NULL, c, NULL FROM t UNION ALL SELECT et, ver, 'T', 'valor > 10', b, ee FROM t;
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT et FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT a FROM t);

SELECT resultado FROM (VALUES
 -- 1. Tamanho do losango (único por fluxo)
 (1, pg_temp.tenta('losango: nulo (padrão)', 'ACEITOU', format('UPDATE Processos.PROTOCOLO_VERSOES SET VL_TAMANHO_DECISAO = NULL WHERE ID_PROTOCOLO_VERSAO = %L', (SELECT ver FROM t)))),
 (2, pg_temp.tenta('losango: 48 (mínimo)', 'ACEITOU', format('UPDATE Processos.PROTOCOLO_VERSOES SET VL_TAMANHO_DECISAO = 48 WHERE ID_PROTOCOLO_VERSAO = %L', (SELECT ver FROM t)))),
 (3, pg_temp.tenta('losango: 47 recusado', 'RECUSOU', format('UPDATE Processos.PROTOCOLO_VERSOES SET VL_TAMANHO_DECISAO = 47 WHERE ID_PROTOCOLO_VERSAO = %L', (SELECT ver FROM t)))),
 -- 2. Tamanho da etapa
 (4, pg_temp.tenta('etapa: 120 x 48', 'ACEITOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET VL_LARGURA = 120, VL_ALTURA = 48 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT a FROM t)))),
 (5, pg_temp.tenta('etapa: largura 119 recusada', 'RECUSOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET VL_LARGURA = 119, VL_ALTURA = 60 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT a FROM t)))),
 (6, pg_temp.tenta('etapa: altura 47 recusada', 'RECUSOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET VL_LARGURA = 200, VL_ALTURA = 47 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT a FROM t)))),
 (7, pg_temp.tenta('etapa: só largura recusada', 'RECUSOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET VL_LARGURA = 200, VL_ALTURA = NULL WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT a FROM t)))),
 (8, pg_temp.tenta('etapa: só altura recusada', 'RECUSOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET VL_LARGURA = NULL, VL_ALTURA = 80 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT a FROM t)))),
 -- 3. Posição do Fim
 (9, pg_temp.tenta('fim: X e Y', 'ACEITOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 40, NR_POSICAO_FIM_Y = 320 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT b FROM t)))),
 (10, pg_temp.tenta('fim: posição negativa aceita', 'ACEITOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = -80, NR_POSICAO_FIM_Y = -20 WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT b FROM t)))),
 (11, pg_temp.tenta('fim: só X recusado', 'RECUSOU', format('UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 40, NR_POSICAO_FIM_Y = NULL WHERE ID_PROTOCOLO_ETAPA = %L', (SELECT b FROM t)))),
 -- 4. Posição do losango (só em T)
 (12, pg_temp.tenta('losango: posição no teste T', 'ACEITOU', format('UPDATE Processos.ENCAMINHAMENTOS SET NR_POSICAO_X = 60, NR_POSICAO_Y = 110 WHERE ID_ENCAMINHAMENTO = %L', (SELECT et FROM t)))),
 (13, pg_temp.tenta('losango: só Y recusado', 'RECUSOU', format('UPDATE Processos.ENCAMINHAMENTOS SET NR_POSICAO_X = NULL, NR_POSICAO_Y = 110 WHERE ID_ENCAMINHAMENTO = %L', (SELECT et FROM t)))),
 (14, pg_temp.tenta('losango: posição no E recusada', 'RECUSOU', format('UPDATE Processos.ENCAMINHAMENTOS SET NR_POSICAO_X = 60, NR_POSICAO_Y = 110 WHERE ID_ENCAMINHAMENTO = %L', (SELECT ee FROM t)))),
 (15, pg_temp.tenta('losango: E sem posição continua aceito', 'ACEITOU', format('UPDATE Processos.ENCAMINHAMENTOS SET DS_ROTULO = %L WHERE ID_ENCAMINHAMENTO = %L', 'Não', (SELECT ee FROM t))))
) AS r(n, resultado) ORDER BY n;

ROLLBACK;
