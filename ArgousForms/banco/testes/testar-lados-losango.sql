-- Testes dos cantos do losango, da visão gravada e do tipo de ligação (M-01, T17). Executar como script; termina em ROLLBACK. Cada linha começa com "ok" ou "FALHA".
BEGIN;
CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;
CREATE TEMP TABLE t AS SELECT gen_random_uuid() u, gen_random_uuid() prot, gen_random_uuid() ver;
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO)
SELECT prot, (SELECT ID_USUARIO_SISTEMA FROM Cadastro.USUARIOS_SISTEMA LIMIT 1), 'Teste lados', now(), true, 'L' || upper(substr(md5(prot::text), 1, 5)) FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL, DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
SELECT ver, prot, -1, 'R', x, x, now(), now(), false, 'Teste lados', false FROM t, (SELECT ID_USUARIO_SISTEMA x FROM Cadastro.USUARIOS_SISTEMA LIMIT 1) y;
SELECT r FROM (VALUES
 (1, pg_temp.tenta('decisão sem lados (padrão)', 'ACEITOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO) SELECT gen_random_uuid(), ver, ''T'' FROM t')),
 (2, pg_temp.tenta('decisão com entrada E, Sim B, Não D', 'ACEITOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO) SELECT gen_random_uuid(), ver, ''T'', ''E'', ''B'', ''D'' FROM t')),
 (3, pg_temp.tenta('dois no mesmo canto', 'RECUSOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO) SELECT gen_random_uuid(), ver, ''T'', ''E'', ''E'', ''D'' FROM t')),
 (4, pg_temp.tenta('só um lado preenchido', 'RECUSOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TP_LADO_ENTRADA) SELECT gen_random_uuid(), ver, ''T'', ''E'' FROM t')),
 (5, pg_temp.tenta('canto inválido', 'RECUSOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO) SELECT gen_random_uuid(), ver, ''T'', ''X'', ''B'', ''D'' FROM t')),
 (6, pg_temp.tenta('lados em ligação direta', 'RECUSOU', 'INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO) SELECT gen_random_uuid(), ver, ''E'', ''E'', ''B'', ''D'' FROM t')),
 (7, pg_temp.tenta('visão completa no rascunho', 'ACEITOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET VL_ZOOM = 0.75, NR_VISAO_X = -120, NR_VISAO_Y = 40 WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (8, pg_temp.tenta('visão incompleta', 'RECUSOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET VL_ZOOM = 0.75 WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (9, pg_temp.tenta('zoom zero', 'RECUSOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET VL_ZOOM = 0, NR_VISAO_X = 0, NR_VISAO_Y = 0 WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (10, pg_temp.tenta('tipo de ligação curva', 'ACEITOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET TP_LIGACAO = ''C'' WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (11, pg_temp.tenta('tipo de ligação inválido', 'RECUSOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET TP_LIGACAO = ''X'' WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (12, CASE WHEN (SELECT TP_LIGACAO FROM Processos.PROTOCOLO_VERSOES WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)) = 'O' THEN 'ok    ' ELSE 'FALHA ' END || 'tipo de ligação padrão O')
) AS x(n, r) ORDER BY n;

-- Versão publicada (o fluxo completo não importa aqui: a publicação é simulada com a trava suspensa).
ALTER TABLE Processos.PROTOCOLO_VERSOES DISABLE TRIGGER USER;
UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = 'P', ID_USUARIO_PUBLICOU = ID_USUARIO_ABRIU, DT_PUBLICACAO = now()
 WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t);
ALTER TABLE Processos.PROTOCOLO_VERSOES ENABLE TRIGGER USER;
SELECT r FROM (VALUES
 (13, pg_temp.tenta('publicada: gravar visão', 'ACEITOU', 'UPDATE Processos.PROTOCOLO_VERSOES SET VL_ZOOM = 1.25, NR_VISAO_X = 10, NR_VISAO_Y = 20, DT_ALTERACAO = now() WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (14, pg_temp.tenta('publicada: trocar tipo de ligação', 'RECUSOU: Versão publicada', 'UPDATE Processos.PROTOCOLO_VERSOES SET TP_LIGACAO = ''R'' WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)')),
 (15, pg_temp.tenta('publicada: trocar título', 'RECUSOU: Versão publicada', 'UPDATE Processos.PROTOCOLO_VERSOES SET DS_TITULO = ''outro'' WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)'))
) AS x(n, r) ORDER BY n;
ROLLBACK;
