-- Testes do M-05 "quem executa" (24/11/2026): referência e papel das regras de destinatário,
-- prazo do substituto, domínio de TP_FIM e ações do gestor do processo.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script.
-- Executar como usuário com DML em Cadastro e Processos, com ao menos um usuário cadastrado,
-- as tags de sistema carregadas e a instituição com fuso America/Sao_Paulo.
-- Os dados são temporários: a transação sempre termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
BEGIN;
SET LOCAL TIME ZONE 'America/Sao_Paulo';

CREATE FUNCTION pg_temp.confere(nome text, obtido text, esperado text) RETURNS text LANGUAGE sql AS $f$
  SELECT CASE WHEN obtido IS NOT DISTINCT FROM esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || COALESCE(obtido, 'NULL')
         || CASE WHEN obtido IS DISTINCT FROM esperado THEN ' (esperado: ' || COALESCE(esperado, 'NULL') || ')' ELSE '' END;
$f$;
CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;

-- Cenário: u (gestor do processo), u2 (ativo, não gestor), u3 (inativo); grupo 990101 ativo e 990102 inativo.
-- Protocolo em rascunho A -> B -> C. A (inicial): 1 dia corrido; B: 2 dias úteis; C: sem prazo, final.
CREATE TEMP TABLE t ON COMMIT DROP AS SELECT
  (SELECT ID_USUARIO_SISTEMA FROM Cadastro.USUARIOS_SISTEMA WHERE DT_EXCLUSAO IS NULL ORDER BY DT_INCLUSAO LIMIT 1) u,
  gen_random_uuid() u2, gen_random_uuid() u3, gen_random_uuid() p2, gen_random_uuid() p3,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() f,
  gen_random_uuid() a, gen_random_uuid() b, gen_random_uuid() c, gen_random_uuid() e1, gen_random_uuid() e2,
  gen_random_uuid() proc, gen_random_uuid() pa, gen_random_uuid() pb, gen_random_uuid() pc;
INSERT INTO Cadastro.PESSOAS (ID_PESSOA, DS_NOME_PESSOA, DT_INCLUSAO) SELECT p2, 'Teste M05 ativo', now() FROM t UNION ALL SELECT p3, 'Teste M05 inativo', now() FROM t;
INSERT INTO Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA, ID_PESSOA, DS_EMAIL, DT_INCLUSAO, DT_EXCLUSAO)
  SELECT u2, p2, 'm05-ativo@teste.invalid', now(), NULL FROM t UNION ALL SELECT u3, p3, 'm05-inativo@teste.invalid', now(), now() FROM t;
INSERT INTO Cadastro.GRUPOS (ID_GRUPO, DS_NOME_GRUPO, SN_ATIVO, DT_INCLUSAO, DT_ALTERACAO) VALUES
  (990101, 'M05 ativo', true, now(), now()), (990102, 'M05 inativo', false, now(), now());
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO) SELECT prot, u, 'Teste M05', now(), true, 'ZZM05' FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL,
       DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
  SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste M05', false FROM t;
INSERT INTO Processos.PROTOCOLO_GESTORES_ELEGIVEIS (ID_GESTOR_ELEGIVEL, ID_PROTOCOLO_VERSAO, ID_USUARIO_SISTEMA) SELECT gen_random_uuid(), ver, u FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT f, ver, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y, TP_RESULTADO_PADRAO, NR_PRAZO, TP_UNIDADE_PRAZO)
  SELECT a, ver, 'E', f, 'A', 0, 0, NULL, 1, 'C' FROM t UNION ALL
  SELECT b, ver, 'E', f, 'B', 1, 0, NULL, 2, 'U' FROM t UNION ALL
  SELECT c, ver, 'E', f, 'C', 2, 0, 'P', NULL, NULL FROM t;
INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, ID_PROXIMA_ETAPA)
  SELECT e1, ver, 'E', b FROM t UNION ALL SELECT e2, ver, 'E', c FROM t;
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT e1 FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT a FROM t);
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT e2 FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT b FROM t);

-- 1. Combinações de referência (sempre na etapa A).
CREATE FUNCTION pg_temp.regra(colunas text, valores text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA%s) VALUES (gen_random_uuid(), %L%s)',
                CASE WHEN colunas = '' THEN '' ELSE ', ' || colunas END, (SELECT a FROM t), CASE WHEN valores = '' THEN '' ELSE ', ' || valores END);
$f$;
SELECT pg_temp.tenta('fixo sem pessoa, grupo nem tag', 'RECUSOU: Regra de destinatário precisa indicar', pg_temp.regra('', ''));
SELECT pg_temp.tenta('fixo com grupo', 'ACEITOU', pg_temp.regra('ID_GRUPO', '990101'));
SELECT pg_temp.tenta('fixo com etapa de referência', 'RECUSOU: Etapa de referência só', pg_temp.regra('ID_GRUPO, ID_ETAPA_REFERENCIA', format('990101, %L', (SELECT b FROM t))));
SELECT pg_temp.tenta('origem sem tag (todo o grupo)', 'ACEITOU', pg_temp.regra('TP_REFERENCIA', '''O'''));
SELECT pg_temp.tenta('origem com tag gestor', 'ACEITOU', pg_temp.regra('TP_REFERENCIA, CD_TAG_VINCULO', '''O'', ''gestor'''));
SELECT pg_temp.tenta('origem com grupo fixo', 'RECUSOU: Regra "grupo de origem"', pg_temp.regra('TP_REFERENCIA, ID_GRUPO', '''O'', 990101'));
SELECT pg_temp.tenta('origem com tag de grupo', 'RECUSOU: Regra "grupo de origem"', pg_temp.regra('TP_REFERENCIA, CD_TAG_GRUPO', '''O'', ''departamento'''));
SELECT pg_temp.tenta('quem iniciou', 'ACEITOU', pg_temp.regra('TP_REFERENCIA', '''I'''));
SELECT pg_temp.tenta('quem iniciou com tag', 'RECUSOU: Regra "quem iniciou', pg_temp.regra('TP_REFERENCIA, CD_TAG_VINCULO', '''I'', ''gestor'''));
SELECT pg_temp.tenta('executor sem etapa', 'RECUSOU: Regra "quem executou a etapa" precisa', pg_temp.regra('TP_REFERENCIA', '''E'''));
SELECT pg_temp.tenta('executor da etapa B', 'ACEITOU', pg_temp.regra('TP_REFERENCIA, ID_ETAPA_REFERENCIA', format('''E'', %L', (SELECT b FROM t))));
SELECT pg_temp.tenta('executor com pessoa', 'RECUSOU: Regra "quem executou a etapa" não', pg_temp.regra('TP_REFERENCIA, ID_ETAPA_REFERENCIA, ID_USUARIO_SISTEMA', format('''E'', %L, %L', (SELECT b FROM t), (SELECT u FROM t))));
SELECT pg_temp.tenta('referência desconhecida', 'RECUSOU', pg_temp.regra('TP_REFERENCIA', '''Z'''));
SELECT pg_temp.tenta('papel desconhecido', 'RECUSOU', pg_temp.regra('ID_GRUPO, TP_PAPEL', '990101, ''X'''));
SELECT pg_temp.tenta('substituto fixo', 'ACEITOU', pg_temp.regra('ID_USUARIO_SISTEMA, TP_PAPEL', format('%L, ''S''', (SELECT u2 FROM t))));

-- 2. Publicação: cada etapa precisa de responsável; a política de destinatários únicos aceita O, I e E.
-- A (inicial): responsável = grupo 990101. B: gestor do grupo de origem (responsável) e u2 (substituto). C: só substituto (por enquanto).
INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, TP_REFERENCIA, CD_TAG_VINCULO, ID_USUARIO_SISTEMA, ID_GRUPO, TP_PAPEL)
  SELECT gen_random_uuid(), a, 'F', NULL::varchar, NULL::uuid, 990101, 'R' FROM t UNION ALL
  SELECT gen_random_uuid(), b, 'O', 'gestor', NULL, NULL, 'R' FROM t UNION ALL
  SELECT gen_random_uuid(), b, 'F', NULL, u2, NULL, 'S' FROM t UNION ALL
  SELECT gen_random_uuid(), b, 'I', NULL, NULL, NULL, 'R' FROM t UNION ALL
  SELECT gen_random_uuid(), c, 'F', NULL, u2, NULL, 'S' FROM t;
CREATE TEMP TABLE politica ON COMMIT DROP AS SELECT SN_PERMITIR_DESTINATARIOS_UNICOS v FROM Cadastro.INSTITUICAO WHERE ID_INSTITUICAO = 1;
UPDATE Cadastro.INSTITUICAO SET SN_PERMITIR_DESTINATARIOS_UNICOS = false WHERE ID_INSTITUICAO = 1;
UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 500, NR_POSICAO_FIM_Y = 0 WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t) AND TP_BLOCO = 'E' AND ID_ENCAMINHAMENTO IS NULL; -- Fim (T16)
CREATE FUNCTION pg_temp.publicar() RETURNS text LANGUAGE sql AS $f$
  SELECT format('UPDATE Processos.PROTOCOLO_VERSOES SET ID_ETAPA_INICIAL = (SELECT e.ID_PROTOCOLO_ETAPA FROM Processos.PROTOCOLOS_ETAPAS e WHERE e.ID_PROTOCOLO_VERSAO = PROTOCOLO_VERSOES.ID_PROTOCOLO_VERSAO AND e.TP_BLOCO = ''E'' AND NOT EXISTS (SELECT 1 FROM Processos.ENCAMINHAMENTOS c WHERE c.ID_PROXIMA_ETAPA = e.ID_PROTOCOLO_ETAPA) ORDER BY e.ID_PROTOCOLO_ETAPA LIMIT 1), NR_VERSAO = 1, TP_SITUACAO = ''P'', ID_USUARIO_PUBLICOU = %L, DT_PUBLICACAO = now() WHERE ID_PROTOCOLO_VERSAO = %L',
                (SELECT u FROM t), (SELECT ver FROM t));
$f$;
SELECT pg_temp.tenta('publicar com etapa só com substituto', 'RECUSOU: Cada etapa precisa ter pelo menos uma regra de responsáveis', pg_temp.publicar());
INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, TP_REFERENCIA, ID_ETAPA_REFERENCIA)
  SELECT gen_random_uuid(), c, 'E', a FROM t;
-- Etapa inicial (A) só aceita regras fixas de responsável.
SELECT pg_temp.tenta('etapa inicial com regra "quem iniciou"', 'RECUSOU: A etapa inicial define quem pode abrir',
  'DO $x$ BEGIN INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, TP_REFERENCIA) SELECT gen_random_uuid(), a, ''I'' FROM t; EXECUTE pg_temp.publicar(); END $x$');
SELECT pg_temp.tenta('etapa inicial com substituto', 'RECUSOU: A etapa inicial define quem pode abrir',
  'DO $x$ BEGIN INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_GRUPO, TP_PAPEL) SELECT gen_random_uuid(), a, 990101, ''S'' FROM t; EXECUTE pg_temp.publicar(); END $x$');
-- As regras soltas do bloco 1 foram desfeitas; B e C só têm regras O, I e E como responsáveis.
SELECT pg_temp.tenta('publicar com grupo, O, I e E sob a política de destinatários não nominais', 'ACEITOU', pg_temp.publicar());
DO $$ BEGIN EXECUTE pg_temp.publicar(); END $$;
UPDATE Cadastro.INSTITUICAO SET SN_PERMITIR_DESTINATARIOS_UNICOS = (SELECT v FROM politica) WHERE ID_INSTITUICAO = 1;

-- 3. Prazo do substituto. Processo iniciado na sexta 20/11/2026 15h.
INSERT INTO Processos.PROCESSOS (ID_PROCESSO, ID_PROTOCOLO_VERSAO, ID_USUARIO_INICIOU, ID_USUARIO_GESTOR, TP_SITUACAO, DT_INICIO)
  SELECT proc, ver, u, u, 'E', '2026-11-20 15:00-03' FROM t;
INSERT INTO Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO, ID_PROTOCOLO_ETAPA, NR_PASSAGEM, TP_SITUACAO, DT_DISPONIBILIZACAO, DT_LIMITE_SUBSTITUTO)
  SELECT pa, proc, a, 1, 'D', '2026-11-20 15:00-03'::timestamptz, '2030-01-01'::timestamptz FROM t UNION ALL
  SELECT pb, proc, b, 1, 'D', '2026-11-20 15:00-03'::timestamptz, NULL::timestamptz FROM t UNION ALL
  SELECT pc, proc, c, 1, 'D', '2026-11-20 15:00-03'::timestamptz, NULL::timestamptz FROM t;
SELECT pg_temp.confere('B: limite (2 dias úteis)', DT_LIMITE::text, '2026-11-24 23:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('B: limite do substituto (+2 dias úteis)', DT_LIMITE_SUBSTITUTO::text, '2026-11-26 23:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('A: com prazo e sem substituto, valor informado ignorado', DT_LIMITE_SUBSTITUTO::text, NULL) FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pa FROM t);
SELECT pg_temp.confere('C: com substituto e sem prazo', DT_LIMITE_SUBSTITUTO::text, NULL) FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pc FROM t);
UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE = '2026-11-25 23:59:59-03' WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('B: novo limite recalcula o do substituto', DT_LIMITE_SUBSTITUTO::text, '2026-11-27 23:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.tenta('alterar o limite do substituto à mão é ignorado', 'ACEITOU',
  format('UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE_SUBSTITUTO = ''2030-01-01'' WHERE ID_PROCESSO_ETAPA = %L', (SELECT pb FROM t)));
SELECT pg_temp.confere('B: limite do substituto continua calculado', DT_LIMITE_SUBSTITUTO::text, '2026-11-27 23:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);

-- 3b. Prorrogação (M-19, retomada da suspensão): os dois prazos andam o mesmo intervalo e o do substituto é mantido. 31/12/2026.
UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE = DT_LIMITE + interval '3 days 4 hours', DT_LIMITE_SUBSTITUTO = DT_LIMITE_SUBSTITUTO + interval '3 days 4 hours'
 WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('B: prorrogação mantém o substituto + o mesmo intervalo', DT_LIMITE_SUBSTITUTO::text, '2026-12-01 03:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE = DT_LIMITE + interval '1 day', DT_LIMITE_SUBSTITUTO = DT_LIMITE_SUBSTITUTO + interval '2 days'
 WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('B: intervalos diferentes recalculam o substituto', DT_LIMITE_SUBSTITUTO::text, '2026-12-02 23:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE = DT_LIMITE + interval '0.000123 second', DT_LIMITE_SUBSTITUTO = DT_LIMITE_SUBSTITUTO + interval '0.000123 second'
 WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
UPDATE Processos.PROCESSO_ETAPAS SET DT_LIMITE = date_trunc('milliseconds', DT_LIMITE) + interval '1 hour', DT_LIMITE_SUBSTITUTO = date_trunc('milliseconds', DT_LIMITE_SUBSTITUTO) + interval '1 hour'
 WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);
SELECT pg_temp.confere('B: prorrogação com valores lidos pelo Java (milissegundos)', DT_LIMITE_SUBSTITUTO::text, '2026-12-03 00:59:59-03') FROM Processos.PROCESSO_ETAPAS WHERE ID_PROCESSO_ETAPA = (SELECT pb FROM t);

-- 4. Fim da responsabilidade.
CREATE FUNCTION pg_temp.fim(tipo text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROCESSO_ETAPA_RESPONSAVEIS (ID_ETAPA_RESPONSAVEL, ID_PROCESSO_ETAPA, ID_USUARIO_SISTEMA, DT_INICIO, DT_FIM, TP_FIM) VALUES (gen_random_uuid(), %L, %L, now(), now(), %L)',
                (SELECT pa FROM t), (SELECT u FROM t), tipo);
$f$;
SELECT pg_temp.tenta('fim D (devolveu à fila)', 'ACEITOU', pg_temp.fim('D'));
SELECT pg_temp.tenta('fim X (desconhecido)', 'RECUSOU', pg_temp.fim('X'));

-- 5. Ações do gestor do processo (etapa A).
CREATE FUNCTION pg_temp.acao(gestor uuid, tipo text, destino uuid, grupo int, motivo text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROCESSO_ETAPA_ACOES_GESTOR (ID_ACAO_GESTOR, ID_PROCESSO_ETAPA, ID_USUARIO_GESTOR, TP_ACAO, ID_USUARIO_DESTINO, ID_GRUPO, DS_MOTIVO) VALUES (gen_random_uuid(), %L, %L, %L, %L, %L, %L)',
                (SELECT pa FROM t), gestor, tipo, destino, grupo, motivo);
$f$;
SELECT pg_temp.tenta('transferir para pessoa sem pessoa', 'RECUSOU', pg_temp.acao((SELECT u FROM t), 'P', NULL, NULL, 'motivo'));
SELECT pg_temp.tenta('transferir para grupo com pessoa', 'RECUSOU', pg_temp.acao((SELECT u FROM t), 'G', (SELECT u2 FROM t), 990101, 'motivo'));
SELECT pg_temp.tenta('assumir com destino', 'RECUSOU', pg_temp.acao((SELECT u FROM t), 'A', (SELECT u2 FROM t), NULL, 'motivo'));
SELECT pg_temp.tenta('motivo em branco', 'RECUSOU', pg_temp.acao((SELECT u FROM t), 'D', NULL, NULL, '  '));
SELECT pg_temp.tenta('quem não é gestor do processo', 'RECUSOU: Só o gestor do processo', pg_temp.acao((SELECT u2 FROM t), 'A', NULL, NULL, 'motivo'));
SELECT pg_temp.tenta('transferir para pessoa inativa', 'RECUSOU: A pessoa de destino não está ativa', pg_temp.acao((SELECT u FROM t), 'P', (SELECT u3 FROM t), NULL, 'motivo'));
SELECT pg_temp.tenta('transferir para grupo inativo', 'RECUSOU: O grupo de destino não está ativo', pg_temp.acao((SELECT u FROM t), 'G', NULL, 990102, 'motivo'));
SELECT pg_temp.tenta('transferir para pessoa (qualquer uma)', 'ACEITOU', pg_temp.acao((SELECT u FROM t), 'P', (SELECT u2 FROM t), NULL, 'cobrir férias'));
SELECT pg_temp.tenta('devolver à fila', 'ACEITOU', pg_temp.acao((SELECT u FROM t), 'D', NULL, NULL, 'redistribuir'));
SELECT pg_temp.tenta('assumir', 'ACEITOU', pg_temp.acao((SELECT u FROM t), 'A', NULL, NULL, 'urgente'));
INSERT INTO Processos.PROCESSO_ETAPA_ACOES_GESTOR (ID_ACAO_GESTOR, ID_PROCESSO_ETAPA, ID_USUARIO_GESTOR, TP_ACAO, ID_GRUPO, DS_MOTIVO, DT_INCLUSAO)
  SELECT gen_random_uuid(), pa, u, 'G', 990101, 'setor certo', '2000-01-01' FROM t;
SELECT pg_temp.confere('transferir para grupo; data informada ignorada', (DT_INCLUSAO > '2020-01-01')::text, 'true')
  FROM Processos.PROCESSO_ETAPA_ACOES_GESTOR WHERE ID_PROCESSO_ETAPA = (SELECT pa FROM t);
SELECT pg_temp.tenta('alterar ação registrada', 'RECUSOU: Ações do gestor são histórico',
  format('UPDATE Processos.PROCESSO_ETAPA_ACOES_GESTOR SET DS_MOTIVO = ''outro'' WHERE ID_PROCESSO_ETAPA = %L', (SELECT pa FROM t)));
SELECT pg_temp.tenta('apagar ação registrada', 'RECUSOU: Ações do gestor são histórico',
  format('DELETE FROM Processos.PROCESSO_ETAPA_ACOES_GESTOR WHERE ID_PROCESSO_ETAPA = %L', (SELECT pa FROM t)));
UPDATE Processos.PROCESSO_ETAPAS SET DT_ASSUMIU = '2026-11-20 16:00-03', DT_FINALIZACAO = '2026-11-20 17:00-03' WHERE ID_PROCESSO_ETAPA = (SELECT pa FROM t);
SELECT pg_temp.tenta('etapa concluída', 'RECUSOU: A etapa já foi concluída', pg_temp.acao((SELECT u FROM t), 'D', NULL, NULL, 'motivo'));

ROLLBACK;
