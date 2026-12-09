-- Testes do rótulo Início, do Fim como marcador (T16), das etapas livres no rascunho e da condição vazia (M-01, 05/12/2026; T15).
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script.
-- Executar como usuário com DML em Cadastro e Processos, com ao menos um usuário cadastrado.
-- Os dados são temporários: a transação sempre termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
BEGIN;

-- Monta um protocolo: nós "Nome:Tipo[:Resultado]"; cadeias "Origem>Tipo:Destino,..."; inicial = nome da etapa (ou '' sem Início);
-- teste = condição gravada em T/C; publica = tenta publicar. Devolve PUBLICOU / ACEITOU / RECUSOU: mensagem.
CREATE FUNCTION pg_temp.montar(nos text[], cadeias text[], inicial text, teste text, publica boolean, regra_inicial text DEFAULT 'F', sem_fim text[] DEFAULT '{}')
RETURNS text LANGUAGE plpgsql AS $f$
DECLARE u uuid; prot uuid := gen_random_uuid(); ver uuid := gen_random_uuid();
  ids jsonb := '{}'; n text; p text[]; c text; origem text; itens text[]; i int; prox uuid; enc uuid; form uuid; partes text[];
BEGIN
  SELECT ID_USUARIO_SISTEMA INTO u FROM Cadastro.USUARIOS_SISTEMA ORDER BY DT_INCLUSAO LIMIT 1;
  INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO)
  VALUES (prot, u, 'Teste Início', now(), true, 'I' || upper(substr(md5(prot::text), 1, 5)));
  INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL,
         DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
  VALUES (ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste Início', false);
  INSERT INTO Processos.PROTOCOLO_GESTORES_ELEGIVEIS (ID_GESTOR_ELEGIVEL, ID_PROTOCOLO_VERSAO, ID_USUARIO_SISTEMA) VALUES (gen_random_uuid(), ver, u);
  FOREACH n IN ARRAY nos LOOP
    p := string_to_array(n, ':'); form := NULL;
    IF p[2] = 'E' THEN form := gen_random_uuid();
      INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) VALUES (form, ver, p[1], now()); END IF;
    ids := ids || jsonb_build_object(p[1], gen_random_uuid());
    INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y, TP_RESULTADO_PADRAO)
    VALUES ((ids->>p[1])::uuid, ver, p[2], form, p[1], 0, 0, NULLIF(p[3], ''));
    IF p[2] = 'E' THEN
      IF p[1] = inicial AND regra_inicial = 'I' THEN
        INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, TP_REFERENCIA) VALUES (gen_random_uuid(), (ids->>p[1])::uuid, 'I');
      ELSE
        INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA) VALUES (gen_random_uuid(), (ids->>p[1])::uuid, u);
      END IF;
    END IF;
  END LOOP;
  FOREACH c IN ARRAY cadeias LOOP
    origem := split_part(c, '>', 1); itens := string_to_array(split_part(c, '>', 2), ','); prox := NULL;
    FOR i IN REVERSE array_length(itens, 1)..1 LOOP
      partes := string_to_array(itens[i], ':'); enc := gen_random_uuid();
      INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TX_TESTE, ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO)
      VALUES (enc, ver, partes[1], CASE WHEN partes[1] IN ('T', 'C') THEN teste END, (ids->>partes[2])::uuid, prox);
      prox := enc;
    END LOOP;
    UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = prox WHERE ID_PROTOCOLO_ETAPA = (ids->>origem)::uuid;
  END LOOP;
  -- Fim (T16): etapas finais recebem o marcador, exceto as listadas em sem_fim.
  UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 500, NR_POSICAO_FIM_Y = 0
   WHERE ID_PROTOCOLO_VERSAO = ver AND TP_BLOCO = 'E' AND ID_ENCAMINHAMENTO IS NULL AND NOT DS_TITULO = ANY (sem_fim);
  BEGIN
    UPDATE Processos.PROTOCOLO_VERSOES SET ID_ETAPA_INICIAL = (ids->>inicial)::uuid WHERE ID_PROTOCOLO_VERSAO = ver;
    IF publica THEN
      UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = 'P', ID_USUARIO_PUBLICOU = u, DT_PUBLICACAO = now()
       WHERE ID_PROTOCOLO_VERSAO = ver;
      RETURN 'PUBLICOU';
    END IF;
    RETURN 'ACEITOU';
  EXCEPTION WHEN others THEN RETURN 'RECUSOU: ' || SQLERRM;
  END;
END $f$;

CREATE FUNCTION pg_temp.caso(nome text, esperado text, nos text[], cadeias text[], inicial text, teste text, publica boolean, regra text DEFAULT 'F', sem_fim text[] DEFAULT '{}')
RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN r := pg_temp.montar(nos, cadeias, inicial, teste, publica, regra, sem_fim);
  EXCEPTION WHEN others THEN r := 'RECUSOU NA MONTAGEM: ' || SQLERRM; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;

SELECT resultado FROM (VALUES
 -- Rascunho
 (1, pg_temp.caso('rascunho: Início vazio e etapas soltas', 'ACEITOU', ARRAY['A:E','B:E','C:E'], ARRAY[]::text[], '', NULL, false)),
 (2, pg_temp.caso('rascunho: Início apontando para concentrador', 'RECUSOU', ARRAY['A:E','J:J','B:E'], ARRAY['A>E:J','J>E:B'], 'J', NULL, false)),
 (3, pg_temp.caso('rascunho: decisão sem condição', 'ACEITOU', ARRAY['A:E','S:E:P','N:E:N'], ARRAY['A>T:S,E:N'], 'A', NULL, false)),
 (4, pg_temp.caso('rascunho: paralelo condicional sem condição', 'ACEITOU', ARRAY['A:E','B:E','C:E','J:J','F:E:P'], ARRAY['A>E:B,C:C','B>E:J','C>E:J','J>E:F'], 'A', '', false)),
 -- Publicação
 (5, pg_temp.caso('publica: linear com Início', 'PUBLICOU', ARRAY['A:E','B:E:P'], ARRAY['A>E:B'], 'A', NULL, true)),
 (6, pg_temp.caso('publica: sem Início', 'RECUSOU: Ligue o Início', ARRAY['A:E','B:E:P'], ARRAY['A>E:B'], '', NULL, true)),
 (7, pg_temp.caso('publica: etapa solta', 'RECUSOU: Há 1 etapa', ARRAY['A:E','B:E:P','X:E:P'], ARRAY['A>E:B'], 'A', NULL, true)),
 (8, pg_temp.caso('publica: ciclo desligado do Início', 'RECUSOU: Há 2 etapa', ARRAY['A:E','B:E:P','X:E','Y:E'], ARRAY['A>E:B','X>E:Y','Y>E:X'], 'A', NULL, true)),
 (9, pg_temp.caso('publica: Início apontando para etapa que recebe ligação', 'RECUSOU: A etapa inicial', ARRAY['A:E','B:E','C:E:P'], ARRAY['A>E:B','B>T:A,E:C'], 'A', 'x > 1', true)),
 (10, pg_temp.caso('publica: decisão sem condição', 'RECUSOU: Há decisão', ARRAY['A:E','S:E:P','N:E:N'], ARRAY['A>T:S,E:N'], 'A', NULL, true)),
 (11, pg_temp.caso('publica: decisão com condição em branco', 'RECUSOU: Há decisão', ARRAY['A:E','S:E:P','N:E:N'], ARRAY['A>T:S,E:N'], 'A', '   ', true)),
 (12, pg_temp.caso('publica: decisão com condição false (intencional)', 'PUBLICOU', ARRAY['A:E','S:E:P','N:E:N'], ARRAY['A>T:S,E:N'], 'A', 'false', true)),
 (13, pg_temp.caso('publica: paralelo com concentrador', 'PUBLICOU', ARRAY['A:E','B:E','C:E','J:J','F:E:P'], ARRAY['A>E:B,E:C','B>E:J','C>E:J','J>E:F'], 'A', NULL, true)),
 (14, pg_temp.caso('publica: etapa inicial com regra "quem iniciou"', 'RECUSOU: A etapa inicial define', ARRAY['A:E','B:E:P'], ARRAY['A>E:B'], 'A', NULL, true, 'I')),
 (15, pg_temp.caso('publica: regra "quem iniciou" fora da etapa inicial', 'PUBLICOU', ARRAY['B:E','A:E:P'], ARRAY['B>E:A'], 'B', NULL, true)),
 -- Fim como marcador (T16)
 (16, pg_temp.caso('publica: etapa final sem Fim', 'RECUSOU: Etapa sem saída e sem Fim', ARRAY['A:E','B:E:P'], ARRAY['A>E:B'], 'A', NULL, true, 'F', ARRAY['B'])),
 (17, pg_temp.caso('rascunho: etapa final sem Fim', 'ACEITOU', ARRAY['A:E','B:E:P'], ARRAY['A>E:B'], 'A', NULL, false, 'F', ARRAY['B'])),
 -- Ligação sem destino (T16): X no lugar do destino grava a ligação sem etapa
 (18, pg_temp.caso('rascunho: decisão sem saídas', 'ACEITOU', ARRAY['A:E','S:E:P'], ARRAY['A>T:X,E:X'], 'A', NULL, false)),
 (19, pg_temp.caso('publica: decisão sem saída Sim', 'RECUSOU: Há ligação sem destino', ARRAY['A:E','N:E:N'], ARRAY['A>T:X,E:N'], 'A', 'x > 1', true))
) AS r(n, resultado) ORDER BY n;

ROLLBACK;
