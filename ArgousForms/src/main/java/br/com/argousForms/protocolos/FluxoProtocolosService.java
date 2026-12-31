package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.processos.EncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaDestinatarioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoNegocio;
import br.com.argousForms.model.persistencia.processos.Encaminhamento;
import br.com.argousForms.model.persistencia.processos.EncaminhamentoLocalizador;
import br.com.argousForms.model.persistencia.processos.Formulario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapa;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatarioLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class FluxoProtocolosService {

	private static final Logger LOG = Logger.getLogger( FluxoProtocolosService.class.getName() );

	public JSONObject catalogo( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		exigirCriador( usuario );
		JSONObject catalogo = new JSONObject().put( "usuarios", new JSONArray() ).put( "grupos", new JSONArray() ).put( "tags", new JSONArray() );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select u.ID_USUARIO_SISTEMA, coalesce(nullif(btrim(pessoa.DS_NOME_SOCIAL), ''), pessoa.DS_NOME_PESSOA) as DS_NOME, u.DS_EMAIL from Cadastro.USUARIOS_SISTEMA u join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA where u.DT_EXCLUSAO is null order by DS_NOME" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "usuarios" ).put( new JSONObject().put( "id", linhas.getString( 1 ) ).put( "nome", linhas.getString( 2 ) ).put( "email", linhas.getString( 3 ) ) );
			}
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_GRUPO, DS_NOME_GRUPO from Cadastro.GRUPOS where SN_ATIVO = true order by DS_NOME_GRUPO" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "grupos" ).put( new JSONObject().put( "id", linhas.getInt( 1 ) ).put( "nome", linhas.getString( 2 ) ) );
			}
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_TAG, coalesce(nullif(btrim(DS_NOME_EXIBICAO), ''), DS_TAG, CD_TAG), SN_GRUPO, SN_USUARIO, SN_VINCULO from Cadastro.TAGS where SN_ATIVA = true order by CD_TAG" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "tags" ).put( new JSONObject().put( "codigo", linhas.getString( 1 ) ).put( "descricao", linhas.getString( 2 ) )
					.put( "grupo", linhas.getBoolean( 3 ) ).put( "usuario", linhas.getBoolean( 4 ) ).put( "vinculo", linhas.getBoolean( 5 ) ) );
			}
		}
		return catalogo;
	}

	public JSONObject salvar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, JSONArray etapasInformadas, JSONArray ligacoesInformadas, String inicio ) throws Exception {

		long inicioMedicao = System.nanoTime();
		JSONArray formulariosCriados = new JSONArray();
		JSONObject formulariosPorEtapa = new JSONObject();
		JSONObject retorno = new JSONObject();
		exigirCriador( usuario );
		if( etapasInformadas == null || ligacoesInformadas == null
			|| etapasInformadas.length() == 0 && ( ligacoesInformadas.length() > 0 || inicio != null ) ) {
			throw invalido( "Informe um fluxo válido." );
		}
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ? for update" ) ) {
					bloqueio.setObject( 1, idVersao );
					try ( ResultSet linha = bloqueio.executeQuery() ) { if( !linha.next() ) throw invalido( "Rascunho indisponível." ); }
				}
				Map<String, UUID> ids = new HashMap<>();
				Map<String, String> blocos = new HashMap<>();
				Set<UUID> formularios = selecionarUuids( conexao, "select ID_FORMULARIO from Processos.FORMULARIOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
					Set<UUID> formulariosUsados = new HashSet<>();
				Set<UUID> modelos = selecionarUuids( conexao, "select ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
				List<JSONObject> etapas = new ArrayList<>();
				for( int i = 0; i < etapasInformadas.length(); i++ ) {
					JSONObject etapa = etapasInformadas.optJSONObject( i );
					if( etapa == null || etapa.optString( "id" ).isBlank() ) throw invalido( "Etapa sem identificador." );
					if( ids.putIfAbsent( etapa.getString( "id" ), uuidOuNovo( etapa.getString( "id" ) ) ) != null ) throw invalido( "Etapa repetida no fluxo." );
					String bloco = etapa.optString( "tipoBloco", "E" );
					if( !"E".equals( bloco ) && !"J".equals( bloco ) ) throw invalido( "Tipo de bloco inválido." );
					blocos.put( etapa.getString( "id" ), bloco );
					String titulo = etapa.optString( "titulo", "" ).strip();
					if( titulo.isEmpty() || titulo.length() > 255 ) throw invalido( "Informe um título válido para cada etapa." );
					if( temValor( etapa, "largura" ) != temValor( etapa, "altura" ) ) throw invalido( "Informe largura e altura juntas." );
					if( temValor( etapa, "largura" ) && ( etapa.getInt( "largura" ) < 120 || etapa.getInt( "altura" ) < 48
						|| etapa.getInt( "largura" ) > Short.MAX_VALUE || etapa.getInt( "altura" ) > Short.MAX_VALUE ) ) throw invalido( "Tamanho da etapa inválido." );
					if( temValor( etapa, "fimX" ) != temValor( etapa, "fimY" ) ) throw invalido( "Informe as duas coordenadas do Fim." );
					if( "E".equals( bloco ) ) {
						if( etapa.optBoolean( "criarFormulario", false ) ) {
							if( temValor( etapa, "formularioId" ) ) throw invalido( "Nova etapa não pode indicar dois formulários." );
							Formulario novo = new Formulario();
							novo.setIdProtocoloVersao( idVersao );
							String tituloFormulario = "Formulário de " + titulo;
							novo.setDsTitulo( tituloFormulario.substring( 0, Math.min( 255, tituloFormulario.length() ) ) );
							novo.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
							new FormularioNegocio( conexao, novo ).insere();
							etapa.put( "formularioId", novo.getIdFormulario().toString() );
						formulariosPorEtapa.put( etapa.getString( "id" ), novo.getIdFormulario().toString() );
						formulariosCriados.put( new JSONObject().put( "id", novo.getIdFormulario().toString() )
							.put( "titulo", novo.getDsTitulo() ).put( "descricao", "" )
							.put( "campos", new JSONArray() ).put( "itens", new JSONArray() ) );
							formularios.add( novo.getIdFormulario() );
						}
						UUID formulario = uuidObrigatorio( etapa, "formularioId" );
						if( !formularios.contains( formulario ) ) throw invalido( "O formulário da etapa não pertence ao rascunho." );
						if( !formulariosUsados.add( formulario ) ) throw invalido( "Cada formulário pode pertencer a uma única etapa." );
					} else if( temValor( etapa, "formularioId" ) ) throw invalido( "Concentrador não possui formulário." );
					String resultado = etapa.isNull( "resultadoPadrao" ) ? "" : etapa.optString( "resultadoPadrao", "" );
					if( !resultado.isBlank() && !"P".equals( resultado ) && !"N".equals( resultado ) ) throw invalido( "Resultado padrão inválido na etapa." );
					if( "J".equals( bloco ) && !resultado.isBlank() ) throw invalido( "Concentrador não possui resultado padrão." );
					int prazo = etapa.optInt( "prazo", 0 );
					String unidade = etapa.optString( "unidadePrazo", "" );
					if( prazo < 0 || ( prazo == 0 ) != unidade.isBlank() || ( !unidade.isBlank() && !"U".equals( unidade ) && !"C".equals( unidade ) && !"H".equals( unidade ) ) ) throw invalido( "Informe prazo positivo e unidade juntos, ou deixe ambos vazios." );
					if( "J".equals( bloco ) && ( prazo != 0 || etapa.optJSONArray( "destinatarios" ) != null && etapa.getJSONArray( "destinatarios" ).length() > 0 ) ) throw invalido( "Concentrador não possui prazo nem destinatários." );
					JSONArray documentos = etapa.optJSONArray( "documentos" );
					if( documentos == null ) documentos = new JSONArray();
					Set<UUID> escolhidos = new HashSet<>();
					for( int j = 0; j < documentos.length(); j++ ) {
						UUID modelo = uuid( documentos.optString( j ) );
						if( !modelos.contains( modelo ) || !escolhidos.add( modelo ) ) throw invalido( "Modelo de documento inválido ou repetido na etapa." );
					}
					if( "J".equals( bloco ) && documentos.length() > 0 ) throw invalido( "Concentrador não gera documentos." );
					etapas.add( etapa );
				}
				if( inicio != null && !"E".equals( blocos.get( inicio ) ) ) throw invalido( "O Início deve apontar para uma etapa deste fluxo." );
				Map<String, List<JSONObject>> saidas = new HashMap<>();
				Set<String> pares = new HashSet<>();
				for( int i = 0; i < ligacoesInformadas.length(); i++ ) {
					JSONObject ligacao = ligacoesInformadas.optJSONObject( i );
					if( ligacao == null ) throw invalido( "Ligação inválida." );
					String origem = ligacao.optString( "origem" );
					String destino = temValor( ligacao, "destino" ) ? ligacao.getString( "destino" ) : null;
					if( !ids.containsKey( origem ) || destino != null && ( !ids.containsKey( destino ) || origem.equals( destino ) ) ) throw invalido( "Ligação inválida." );
					String tipo = ligacao.optString( "tipo", "E" );
					if( destino == null && !"T".equals( tipo ) ) throw invalido( "Somente um teste de decisão pode ficar sem destino no rascunho." );
					String teste = ligacao.optString( "teste", "" ).strip();
					String rotulo = ligacao.optString( "rotulo", "" ).strip();
					if( !Set.of( "E", "T", "C" ).contains( tipo ) || "E".equals( tipo ) && !teste.isEmpty() ) throw invalido( "Tipo ou teste inválido na ligação." );
					if( !pares.add( origem + ":" + destino + ":" + tipo + ":" + teste ) ) throw invalido( "Ligação repetida." );
					if( rotulo.length() > 40 ) throw invalido( "Rótulo do ramo deve ter até 40 caracteres." );
					if( temValor( ligacao, "x" ) != temValor( ligacao, "y" ) ) throw invalido( "Informe as duas coordenadas da decisão." );
					saidas.computeIfAbsent( origem, chave -> new ArrayList<>() ).add( ligacao );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				if( versao.getIdEtapaInicial() != null && !versao.getIdEtapaInicial().equals( ids.get( inicio ) ) ) {
					versao.setIdEtapaInicial( null );
					new ProtocoloVersaoNegocio( conexao, versao ).altera();
				}
				atualizarFluxo( conexao, idVersao, etapas, ids, saidas );
				JSONObject idsEtapas = new JSONObject();
				for( Map.Entry<String, UUID> entrada : ids.entrySet() ) idsEtapas.put( entrada.getKey(), entrada.getValue().toString() );
				JSONArray idsLigacoes = new JSONArray();
				for( int i = 0; i < ligacoesInformadas.length(); i++ ) idsLigacoes.put( ligacoesInformadas.getJSONObject( i ).getString( "id" ) );
				retorno.put( "idsEtapas", idsEtapas ).put( "idsLigacoes", idsLigacoes )
					.put( "formulariosPorEtapa", formulariosPorEtapa ).put( "formulariosCriados", formulariosCriados );
				versao.setIdEtapaInicial( inicio == null ? null : ids.get( inicio ) );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		LOG.info( "SALVAR_FLUXO_PROTOCOLO: gravacao=" + ( System.nanoTime() - inicioMedicao ) / 1_000_000 + " ms" );
		return retorno;
	}

	public JSONObject consultar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
			return consultarVersao( conexao, idVersao );
		}
	}

	public JSONObject verificarRascunho( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
			JSONArray pendencias = pendenciasEstrutura( conexao, idVersao );
			if( !existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_GESTORES_ELEGIVEIS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) pendencia( pendencias, "GESTOR_ELEGIVEL_OBRIGATORIO", "Defina ao menos um gestor elegível.", null );
			try { new ProtocolosService().validarOpcoesPublicaveis( conexao, idVersao ); }
			catch ( ArgousFormsApiException e ) { pendencia( pendencias, e.getCodigoErro(), e.getMessage(), null ); }
			if( existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'H'", idVersao ) ) pendencia( pendencias, "HTML_AINDA_NAO_PUBLICAVEL", "A geração de documentos HTML ainda não está disponível.", null );
			if( existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = pdf.ID_ARQUIVO_MODELO_PDF left join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'P' and (pdf.ID_ARQUIVO_MODELO_PDF is null or av.ID_ARQUIVO_VERSAO is null or a.CD_CONTENT_TYPE <> 'application/pdf' or a.DT_LIXEIRA is not null or a.DT_EXCLUSAO is not null)", idVersao ) ) pendencia( pendencias, "MODELO_INDISPONIVEL", "Um PDF do Protocolo está indisponível.", null );
			if( existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS c on c.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and c.ID_VARIAVEL is null and c.ID_ATRIBUTO is null", idVersao ) ) pendencia( pendencias, "MARCA_WORD_PENDENTE", "Ligue todas as marcas dos documentos Word a campos ou dados da instituição.", null );
			if( existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = word.ID_ARQUIVO_MODELO_DOCX left join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'W' and (word.ID_ARQUIVO_MODELO_DOCX is null or av.ID_ARQUIVO_VERSAO is null or a.DT_LIXEIRA is not null or a.DT_EXCLUSAO is not null)", idVersao ) ) pendencia( pendencias, "WORD_INDISPONIVEL", "Um Word do Protocolo está indisponível.", null );
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PASTA, CD_PREFIXO from Processos.PROTOCOLOS where ID_PROTOCOLO = ?" ) ) {
				consulta.setObject( 1, idProtocolo );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( linha.next() ) {
						if( linha.getObject( 1 ) == null ) pendencia( pendencias, "PASTA_OBRIGATORIA", "Escolha a pasta do Protocolo.", null );
						if( linha.getString( 2 ) == null ) pendencia( pendencias, "PREFIXO_OBRIGATORIO", "Defina o prefixo do número do Processo.", null );
					}
				}
			}
			return new JSONObject().put( "publicavel", pendencias.length() == 0 ).put( "pendencias", pendencias );
		}
	}

	JSONArray pendenciasEstrutura( Conexao conexao, UUID idVersao ) throws Exception {

		JSONObject fluxo = consultarVersao( conexao, idVersao );
		JSONArray pendencias = new JSONArray();
		JSONArray decisoesSoltas = fluxo.getJSONArray( "decisoesSoltas" );
		for( int i = 0; i < decisoesSoltas.length(); i++ ) pendencia( pendencias, "DECISAO_SOLTA", "Ligue ou exclua a decisão antes de publicar.", decisoesSoltas.getJSONObject( i ).getString( "id" ) );
		boolean permitirNominais = fluxo.getBoolean( "permitirDestinatariosUnicos" );
		String inicio = fluxo.isNull( "idEtapaInicial" ) ? null : fluxo.getString( "idEtapaInicial" );
		if( inicio == null ) pendencia( pendencias, "INICIO_NAO_LIGADO", "Ligue o Início a uma etapa.", null );
		Set<String> alcançadas = new HashSet<>();
		Map<String, List<String>> saidas = new HashMap<>();
		Map<String, List<JSONObject>> cadeias = new HashMap<>();
		int finais = 0;
		for( int i = 0; i < fluxo.getJSONArray( "ligacoes" ).length(); i++ ) {
			JSONObject ligacao = fluxo.getJSONArray( "ligacoes" ).getJSONObject( i );
			String origem = ligacao.getString( "origem" );
			String destino = temValor( ligacao, "destino" ) ? ligacao.getString( "destino" ) : null;
			if( destino != null ) saidas.computeIfAbsent( origem, chave -> new ArrayList<>() ).add( destino );
			cadeias.computeIfAbsent( origem, chave -> new ArrayList<>() ).add( ligacao );
			if( destino == null ) pendencia( pendencias, "LIGACAO_SEM_DESTINO", "Conecte a saída da decisão antes de publicar.", ligacao.getString( "id" ) );
			if( destino != null && destino.equals( inicio ) ) pendencia( pendencias, "INICIO_COM_ENTRADA", "A etapa inicial não pode receber ligações.", inicio );
			if( Set.of( "T", "C" ).contains( ligacao.getString( "tipo" ) ) && ligacao.optString( "teste", "" ).isBlank() ) {
				pendencia( pendencias, "CONDICAO_VAZIA", "Preencha a condição da decisão ou do ramo.", ligacao.getString( "id" ) );
			}
		}
		if( inicio != null ) {
			List<String> fila = new ArrayList<>();
			fila.add( inicio );
			for( int i = 0; i < fila.size(); i++ ) if( alcançadas.add( fila.get( i ) ) ) fila.addAll( saidas.getOrDefault( fila.get( i ), List.of() ) );
			Map<String, Integer> entradas = new HashMap<>();
			for( String id : alcançadas ) entradas.put( id, 0 );
			for( String id : alcançadas ) for( String destino : saidas.getOrDefault( id, List.of() ) ) if( entradas.containsKey( destino ) ) entradas.put( destino, entradas.get( destino ) + 1 );
			List<String> semEntrada = new ArrayList<>();
			for( Map.Entry<String, Integer> entrada : entradas.entrySet() ) if( entrada.getValue() == 0 ) semEntrada.add( entrada.getKey() );
			int processadas = 0;
			for( int i = 0; i < semEntrada.size(); i++ ) {
				processadas++;
				for( String destino : saidas.getOrDefault( semEntrada.get( i ), List.of() ) ) if( entradas.containsKey( destino ) ) {
					int restantes = entradas.get( destino ) - 1;
					entradas.put( destino, restantes );
					if( restantes == 0 ) semEntrada.add( destino );
				}
			}
			if( processadas != alcançadas.size() ) pendencia( pendencias, "CICLO_NO_FLUXO", "Remova o ciclo do fluxo antes de publicar.", null );
		}
		for( int i = 0; i < fluxo.getJSONArray( "etapas" ).length(); i++ ) {
			JSONObject etapa = fluxo.getJSONArray( "etapas" ).getJSONObject( i );
			String id = etapa.getString( "id" );
			String bloco = etapa.getString( "tipoBloco" );
			if( inicio != null && !alcançadas.contains( id ) ) pendencia( pendencias, "ETAPA_NAO_LIGADA", "Ligue a etapa ao caminho que sai do Início.", id );
			boolean responsavel = false;
			boolean alternativaNaoNominal = false;
			for( int j = 0; j < etapa.getJSONArray( "destinatarios" ).length(); j++ ) {
				JSONObject destinatario = etapa.getJSONArray( "destinatarios" ).getJSONObject( j );
				responsavel |= "R".equals( destinatario.optString( "tpPapel" ) );
				alternativaNaoNominal |= !"F".equals( destinatario.optString( "tpReferencia" ) ) || !destinatario.isNull( "idGrupo" ) || !destinatario.isNull( "cdTagGrupo" ) || !destinatario.isNull( "cdTagUsuario" ) || !destinatario.isNull( "cdTagVinculo" );
			}
			if( "E".equals( bloco ) && !responsavel ) pendencia( pendencias, "ETAPA_SEM_RESPONSAVEL", "Defina um responsável para a etapa.", id );
			if( "E".equals( bloco ) && !permitirNominais && !alternativaNaoNominal ) pendencia( pendencias, "DESTINATARIO_NOMINAL", "A política da instituição exige uma alternativa não nominal.", id );
			if( "E".equals( bloco ) && !saidas.containsKey( id ) && etapa.isNull( "resultadoPadrao" ) ) pendencia( pendencias, "RESULTADO_FINAL_OBRIGATORIO", "Defina o resultado da etapa final.", id );
				if( "E".equals( bloco ) && !saidas.containsKey( id ) && etapa.isNull( "fimX" ) ) pendencia( pendencias, "ETAPA_SEM_FIM", "A etapa '" + etapa.getString( "titulo" ) + "' não possui saída nem Fim.", id );
				if( "E".equals( bloco ) && !saidas.containsKey( id ) && !etapa.isNull( "fimX" ) ) finais++;
			if( "E".equals( bloco ) && saidas.containsKey( id ) && !etapa.isNull( "resultadoPadrao" ) ) pendencia( pendencias, "RESULTADO_NAO_FINAL", "Remova o resultado da etapa que possui saídas.", id );
			if( "J".equals( bloco ) && !saidas.containsKey( id ) ) pendencia( pendencias, "CONCENTRADOR_SEM_SAIDA", "Conecte a saída do concentrador.", id );
			if( "J".equals( bloco ) && !temEntrada( fluxo.getJSONArray( "ligacoes" ), id ) ) pendencia( pendencias, "CONCENTRADOR_SEM_ENTRADA", "Ligue um ramo ao concentrador.", id );
			if( "J".equals( bloco ) && etapa.getJSONArray( "destinatarios" ).length() > 0 ) pendencia( pendencias, "CONCENTRADOR_COM_DESTINATARIO", "Concentrador não possui destinatários.", id );
			if( id.equals( inicio ) ) for( int j = 0; j < etapa.getJSONArray( "destinatarios" ).length(); j++ ) {
				JSONObject destinatario = etapa.getJSONArray( "destinatarios" ).getJSONObject( j );
				if( !"F".equals( destinatario.optString( "tpReferencia" ) ) || !"R".equals( destinatario.optString( "tpPapel" ) ) ) pendencia( pendencias, "RESPONSAVEL_INICIAL_INVALIDO", "A etapa inicial aceita apenas responsáveis fixos.", id );
			}
		}
		if( finais == 0 ) pendencia( pendencias, "ETAPA_FINAL_OBRIGATORIA", "Defina ao menos uma etapa final.", null );
		for( Map.Entry<String, List<JSONObject>> entrada : cadeias.entrySet() ) {
			List<JSONObject> cadeia = entrada.getValue();
			boolean teste = cadeia.stream().anyMatch( caminho -> "T".equals( caminho.optString( "tipo" ) ) );
			boolean direta = cadeia.stream().anyMatch( caminho -> "E".equals( caminho.optString( "tipo" ) ) );
			boolean formaValida = !teste && ( cadeia.size() == 1 && "E".equals( cadeia.get( 0 ).getString( "tipo" ) ) || cadeia.size() > 1 && direta && cadeia.stream().allMatch( caminho -> Set.of( "E", "C" ).contains( caminho.optString( "tipo" ) ) ) );
			if( teste ) {
				formaValida = cadeia.size() >= 2 && "E".equals( cadeia.get( cadeia.size() - 1 ).getString( "tipo" ) );
				for( int i = 0; i < cadeia.size() - 1; i++ ) formaValida &= "T".equals( cadeia.get( i ).getString( "tipo" ) );
			}
			if( !formaValida ) {
				pendencia( pendencias, "CADEIA_INCOMPLETA", "Complete os ramos da decisão ou do paralelo.", entrada.getKey() );
			}
		}
		return pendencias;
	}

	private boolean temEntrada( JSONArray ligacoes, String destino ) throws Exception {

		for( int i = 0; i < ligacoes.length(); i++ ) if( destino.equals( ligacoes.getJSONObject( i ).optString( "destino" ) ) ) return true;
		return false;
	}

	private void pendencia( JSONArray lista, String codigo, String mensagem, String id ) throws Exception {

		lista.put( new JSONObject().put( "codigo", codigo ).put( "mensagem", mensagem ).put( "id", id == null ? JSONObject.NULL : id ) );
	}

	public JSONObject definirInicio( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				if( idEtapa != null ) {
					exigirEtapa( conexao, idVersao, idEtapa, "E" );
					if( existeAtivo( conexao, "select 1 from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ? and ID_PROXIMA_ETAPA = ?", idVersao, idEtapa ) ) throw invalido( "A etapa inicial não pode receber ligações." );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				versao.setIdEtapaInicial( idEtapa );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
				return new JSONObject().put( "idEtapaInicial", idEtapa == null ? JSONObject.NULL : idEtapa.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject incluirEtapa( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, JSONObject dados ) throws Exception {

		exigirCriador( usuario );
		String bloco = dados.optString( "tipoBloco", "E" );
		String titulo = dados.optString( "titulo", "" ).strip();
		if( !Set.of( "E", "J" ).contains( bloco ) || titulo.isEmpty() || titulo.length() > 255 ) throw invalido( "Tipo ou título inválido para o bloco." );
		if( temValor( dados, "largura" ) != temValor( dados, "altura" ) ) throw invalido( "Informe largura e altura juntas." );
		if( "J".equals( bloco ) && temValor( dados, "largura" ) ) throw invalido( "Concentrador tem tamanho fixo." );
		if( temValor( dados, "largura" ) && ( dados.getInt( "largura" ) < 120 || dados.getInt( "altura" ) < 48 || dados.getInt( "largura" ) > Short.MAX_VALUE || dados.getInt( "altura" ) > Short.MAX_VALUE ) ) throw invalido( "Tamanho inválido para a etapa." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				Formulario formulario = null;
				if( "E".equals( bloco ) ) {
					formulario = new Formulario();
					formulario.setIdProtocoloVersao( idVersao );
					formulario.setDsTitulo( ( "Formulário de " + titulo ).substring( 0, Math.min( 255, 14 + titulo.length() ) ) );
					formulario.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
					new FormularioNegocio( conexao, formulario ).insere();
				}
				ProtocoloEtapa etapa = new ProtocoloEtapa();
				if( temValor( dados, "idCliente" ) ) etapa.setIdProtocoloEtapa( uuidObrigatorio( dados, "idCliente" ) );
				etapa.setIdProtocoloVersao( idVersao );
				etapa.setTpBloco( bloco );
				etapa.setIdFormulario( formulario == null ? null : formulario.getIdFormulario() );
				etapa.setDsTitulo( titulo );
				if( dados.has( "codigo" ) ) etapa.setCdEtapa( codigoEtapaInformado( dados.getString( "codigo" ) ) );
				etapa.setNrPosicaoX( dados.getInt( "x" ) );
				etapa.setNrPosicaoY( dados.getInt( "y" ) );
				if( temValor( dados, "largura" ) ) { etapa.setVlLargura( dados.getInt( "largura" ) ); etapa.setVlAltura( dados.getInt( "altura" ) ); }
				new ProtocoloEtapaNegocio( conexao, etapa ).insere();
				String codigoCriado = codigoEtapa( conexao, etapa.getIdProtocoloEtapa() );
				if( dados.optBoolean( "ligarInicio" ) ) {
					if( formulario == null ) throw invalido( "O Início precisa apontar para uma etapa de execução." );
					ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
					versao.setIdEtapaInicial( etapa.getIdProtocoloEtapa() );
					versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
					new ProtocoloVersaoNegocio( conexao, versao ).altera();
				} else tocarVersao( conexao, idVersao );
				conexao.commit();
				JSONObject resposta = new JSONObject().put( "idEtapa", etapa.getIdProtocoloEtapa().toString() )
					.put( "idCliente", temValor( dados, "idCliente" ) ? dados.getString( "idCliente" ) : JSONObject.NULL )
					.put( "formularioId", formulario == null ? JSONObject.NULL : formulario.getIdFormulario().toString() )
					.put( "etapa", new JSONObject().put( "id", etapa.getIdProtocoloEtapa().toString() ).put( "tipoBloco", bloco )
					.put( "titulo", titulo ).put( "codigo", codigoCriado ).put( "x", etapa.getNrPosicaoX() ).put( "y", etapa.getNrPosicaoY() )
					.put( "formularioId", formulario == null ? JSONObject.NULL : formulario.getIdFormulario().toString() )
					.put( "largura", etapa.getVlLargura() == null ? JSONObject.NULL : etapa.getVlLargura() )
					.put( "altura", etapa.getVlAltura() == null ? JSONObject.NULL : etapa.getVlAltura() )
					.put( "ladoEntrada", "C" ).put( "ladoSaida", "B" ) );
				if( formulario != null ) resposta.put( "formularioCriado", new JSONObject().put( "id", formulario.getIdFormulario().toString() ).put( "titulo", formulario.getDsTitulo() ).put( "campos", new JSONArray() ).put( "itens", new JSONArray() ) );
				if( dados.optBoolean( "ligarInicio" ) ) resposta.put( "inicio", etapa.getIdProtocoloEtapa().toString() );
				return resposta;
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject incluirDecisaoSolta( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, JSONObject dados ) throws Exception {

		exigirCriador( usuario );
		int x = dados.getInt( "x" );
		int y = dados.getInt( "y" );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				Encaminhamento decisao = new Encaminhamento();
				if( temValor( dados, "idCliente" ) ) decisao.setIdEncaminhamento( uuidObrigatorio( dados, "idCliente" ) );
				decisao.setIdProtocoloVersao( idVersao );
				decisao.setTpEncaminhamento( "T" );
				decisao.setNrPosicaoX( x );
				decisao.setNrPosicaoY( y );
				new EncaminhamentoNegocio( conexao, decisao ).insere();
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idCliente", temValor( dados, "idCliente" ) ? dados.getString( "idCliente" ) : JSONObject.NULL )
					.put( "decisao", new JSONObject().put( "id", decisao.getIdEncaminhamento().toString() )
					.put( "x", x ).put( "y", y ).put( "teste", "" ).put( "destino", JSONObject.NULL ) );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject excluirDecisaoSolta( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idDecisao ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				Encaminhamento decisao = exigirDecisaoSolta( conexao, idVersao, idDecisao );
				new EncaminhamentoNegocio( conexao, decisao ).exclui();
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idDecisao", idDecisao.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject ligarEntradaDecisao( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, String tipoOrigem, UUID idOrigem, UUID idDecisao ) throws Exception {

		exigirCriador( usuario );
		if( !Set.of( "etapa", "decisaoNao" ).contains( tipoOrigem ) ) throw invalido( "Tipo de origem inválido para a entrada da decisão." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				exigirDecisaoSolta( conexao, idVersao, idDecisao );
				if( "etapa".equals( tipoOrigem ) ) {
					ProtocoloEtapa etapa = exigirEtapa( conexao, idVersao, idOrigem, null );
					if( etapa.getIdEncaminhamento() != null ) throw invalido( "A etapa já possui saída. Defina a cadeia completa de saídas." );
					etapa.setIdEncaminhamento( idDecisao );
					etapa.setTpResultadoPadrao( null );
					etapa.setNrPosicaoFimX( null );
					etapa.setNrPosicaoFimY( null );
					new ProtocoloEtapaNegocio( conexao, etapa ).altera();
				} else {
					Encaminhamento origem = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, idOrigem );
					if( origem == null || !idVersao.equals( origem.getIdProtocoloVersao() ) || !"T".equals( origem.getTpEncaminhamento() ) ) throw invalido( "Decisão de origem inválida." );
					String sql = "with recursive cadeia as (select ID_ENCAMINHAMENTO as id from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? and ID_ENCAMINHAMENTO is not null "
						+ "union select e.ID_PROXIMO_ENCAMINHAMENTO from Processos.ENCAMINHAMENTOS e join cadeia c on e.ID_ENCAMINHAMENTO = c.id where e.ID_PROXIMO_ENCAMINHAMENTO is not null) "
						+ "select 1 from cadeia where id = ?";
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
						consulta.setObject( 1, idVersao );
						consulta.setObject( 2, idOrigem );
						try ( ResultSet linhas = consulta.executeQuery() ) { if( !linhas.next() ) throw invalido( "Ligue a decisão de origem a uma etapa antes de continuar a cadeia." ); }
					}
					if( origem.getIdProximoEncaminhamento() != null ) throw invalido( "A saída Não já possui ligação." );
					origem.setIdProximoEncaminhamento( idDecisao );
					new EncaminhamentoNegocio( conexao, origem ).altera();
				}
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "tipoOrigem", tipoOrigem ).put( "idOrigem", idOrigem.toString() ).put( "idDecisao", idDecisao.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject salvarLadosDecisao( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idDecisao, JSONObject dados ) throws Exception {

		exigirCriador( usuario );
		String entrada = canto( dados, "ladoEntrada" );
		String sim = canto( dados, "ladoSim" );
		String nao = canto( dados, "ladoNao" );
		if( entrada.equals( sim ) || entrada.equals( nao ) || sim.equals( nao ) ) throw invalido( "Os cantos da decisão precisam ser diferentes." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				Encaminhamento decisao = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, idDecisao );
				if( decisao == null || !idVersao.equals( decisao.getIdProtocoloVersao() ) || !"T".equals( decisao.getTpEncaminhamento() ) ) throw invalido( "Decisão inválida." );
				decisao.setTpLadoEntrada( entrada );
				decisao.setTpLadoSim( sim );
				decisao.setTpLadoNao( nao );
				new EncaminhamentoNegocio( conexao, decisao ).altera();
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idDecisao", idDecisao.toString() ).put( "ladoEntrada", entrada ).put( "ladoSim", sim ).put( "ladoNao", nao );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject salvarLadosEtapa( String hashSessao, UUID idProtocolo, UUID idVersao, UUID idEtapa, JSONObject dados ) throws Exception {

		String entrada = canto( dados, "ladoEntrada" );
		String saida = canto( dados, "ladoSaida" );
		if( entrada.equals( saida ) ) throw invalido( "Entrada e saída da etapa precisam estar em lados diferentes." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "update Processos.PROTOCOLO_VERSOES v set DT_ALTERACAO = ? "
					+ "from Processos.PROTOCOLOS p, Cadastro.HISTORICO_LOGINS h "
					+ "join Cadastro.USUARIO_ORIGENS_LOGIN origem on origem.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
					+ "join Cadastro.USUARIOS_SISTEMA usuario on usuario.ID_USUARIO_SISTEMA = origem.ID_USUARIO_SISTEMA "
					+ "join Cadastro.ORIGENS_LOGIN tipo on tipo.ID_ORIGEM_LOGIN = origem.ID_ORIGEM_LOGIN "
					+ "where v.ID_PROTOCOLO_VERSAO = ? and v.ID_PROTOCOLO = ? and p.ID_PROTOCOLO = v.ID_PROTOCOLO "
					+ "and p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA and v.ID_USUARIO_RESPONSAVEL = usuario.ID_USUARIO_SISTEMA "
					+ "and v.NR_VERSAO = -1 and v.TP_SITUACAO = 'R' "
					+ "and h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
					+ "and origem.SN_EMAIL_VERIFICADO = true and origem.DT_REVOGACAO is null and usuario.DT_EXCLUSAO is null "
					+ "and tipo.CD_ORIGEM = 1 and tipo.SN_ATIVA = true and tipo.DT_EXCLUSAO is null";
				try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
					alteracao.setTimestamp( 1, Timestamp.from( Instant.now() ) );
					alteracao.setObject( 2, idVersao );
					alteracao.setObject( 3, idProtocolo );
					alteracao.setString( 4, hashSessao );
					if( alteracao.executeUpdate() != 1 ) throw new ArgousFormsApiException( 409, "GRAVACAO_INDISPONIVEL", "Sessão ou rascunho indisponível para edição." );
				}
				ProtocoloEtapa etapa = exigirEtapa( conexao, idVersao, idEtapa, "E" );
				etapa.setTpLadoEntrada( entrada );
				etapa.setTpLadoSaida( saida );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "ladoEntrada", entrada ).put( "ladoSaida", saida );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject salvarVisao( String hashSessao, UUID idProtocolo, UUID idVersao, JSONObject dados ) throws Exception {

		if( !dados.has( "zoom" ) || !dados.has( "x" ) || !dados.has( "y" ) ) throw invalido( "Informe zoom e posição da visão." );
		double zoom = dados.getDouble( "zoom" );
		if( !( zoom > 0 ) || zoom > 99.99 ) throw invalido( "Zoom inválido." );
		int x = dados.getInt( "x" );
		int y = dados.getInt( "y" );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "update Processos.PROTOCOLO_VERSOES v set VL_ZOOM = ?, NR_VISAO_X = ?, NR_VISAO_Y = ?, DT_ALTERACAO = ? "
					+ "from Processos.PROTOCOLOS p, Cadastro.HISTORICO_LOGINS h "
					+ "join Cadastro.USUARIO_ORIGENS_LOGIN origem on origem.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
					+ "join Cadastro.USUARIOS_SISTEMA usuario on usuario.ID_USUARIO_SISTEMA = origem.ID_USUARIO_SISTEMA "
					+ "join Cadastro.ORIGENS_LOGIN tipo on tipo.ID_ORIGEM_LOGIN = origem.ID_ORIGEM_LOGIN "
					+ "where v.ID_PROTOCOLO_VERSAO = ? and v.ID_PROTOCOLO = ? and p.ID_PROTOCOLO = v.ID_PROTOCOLO "
					+ "and h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
					+ "and origem.SN_EMAIL_VERIFICADO = true and origem.DT_REVOGACAO is null and usuario.DT_EXCLUSAO is null "
					+ "and tipo.CD_ORIGEM = 1 and tipo.SN_ATIVA = true and tipo.DT_EXCLUSAO is null "
					+ "and ((v.NR_VERSAO = -1 and v.TP_SITUACAO = 'R' and p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA "
					+ "and v.ID_USUARIO_RESPONSAVEL = usuario.ID_USUARIO_SISTEMA) "
					+ "or (v.NR_VERSAO > 0 and v.TP_SITUACAO = 'P' and (p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA "
					+ "or exists (select 1 from Cadastro.USUARIO_PERFIS up "
					+ "join Cadastro.PERFIS perfil on perfil.ID_PERFIL = up.ID_PERFIL "
					+ "join Cadastro.PERFIL_PAPEIS vinculo on vinculo.ID_PERFIL = perfil.ID_PERFIL "
					+ "join Cadastro.PAPEIS papel on papel.ID_PAPEL = vinculo.ID_PAPEL "
					+ "where up.ID_USUARIO_SISTEMA = usuario.ID_USUARIO_SISTEMA and papel.CD_PAPEL = 'GESTOR_DE_PROTOCOLOS' "
					+ "and perfil.SN_ATIVO = true and perfil.DT_EXCLUSAO is null and vinculo.DT_EXCLUSAO is null "
					+ "and papel.SN_ATIVO = true and papel.DT_EXCLUSAO is null and up.DT_REVOGACAO is null "
					+ "and (up.DT_INICIO_VIGENCIA is null or up.DT_INICIO_VIGENCIA <= CURRENT_TIMESTAMP) "
					+ "and (up.DT_FIM_VIGENCIA is null or up.DT_FIM_VIGENCIA > CURRENT_TIMESTAMP)))))";
				try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
					alteracao.setDouble( 1, zoom );
					alteracao.setInt( 2, x );
					alteracao.setInt( 3, y );
					alteracao.setTimestamp( 4, Timestamp.from( Instant.now() ) );
					alteracao.setObject( 5, idVersao );
					alteracao.setObject( 6, idProtocolo );
					alteracao.setString( 7, hashSessao );
					if( alteracao.executeUpdate() != 1 ) throw invalido( "Versão indisponível para a visão." );
				}
				conexao.commit();
				return new JSONObject().put( "idVersao", idVersao.toString() ).put( "zoom", zoom ).put( "visaoX", x ).put( "visaoY", y );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject salvarTipoLigacao( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, String tipo ) throws Exception {

		exigirCriador( usuario );
		if( !Set.of( "O", "R", "C" ).contains( tipo ) ) throw invalido( "Tipo de ligação inválido." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				if( versao == null ) throw invalido( "Rascunho indisponível para o tipo de ligação." );
				versao.setTpLigacao( tipo );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
				return new JSONObject().put( "idVersao", idVersao.toString() ).put( "tipoLigacao", tipo );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject alterarEtapa( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa, JSONObject alteracoes ) throws Exception {

		exigirCriador( usuario );
		if( alteracoes == null || alteracoes.length() == 0 ) throw invalido( "Informe o que deseja alterar na etapa." );
		for( Iterator<String> chaves = alteracoes.keys(); chaves.hasNext(); ) {
			String chave = chaves.next();
			if( !Set.of( "idProtocolo", "idEtapa", "titulo", "codigo", "descricao", "scriptInicializacao", "scriptFinalizacao", "prazo", "unidadePrazo", "resultadoPadrao", "documentos" ).contains( chave ) ) throw invalido( "Campo não editável nesta operação: " + chave + "." );
		}
		if( alteracoes.length() <= 2 ) throw invalido( "Informe um campo para alterar." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				ProtocoloEtapa etapa = exigirEtapa( conexao, idVersao, idEtapa, null );
				if( alteracoes.has( "tipoBloco" ) || alteracoes.has( "formularioId" ) || alteracoes.has( "id" ) || alteracoes.has( "idEncaminhamento" ) ) throw invalido( "Tipo, formulário e identificadores não podem ser alterados aqui." );
				if( alteracoes.has( "titulo" ) ) {
					String titulo = alteracoes.getString( "titulo" ).strip();
					if( titulo.isEmpty() || titulo.length() > 255 ) throw invalido( "Título inválido para a etapa." );
					etapa.setDsTitulo( titulo );
				}
				if( alteracoes.has( "codigo" ) ) etapa.setCdEtapa( codigoEtapaInformado( alteracoes.getString( "codigo" ) ) );
				if( alteracoes.has( "descricao" ) ) etapa.setDsObservacoes( alteracoes.isNull( "descricao" ) ? null : vazioParaNulo( alteracoes.getString( "descricao" ) ) );
				if( alteracoes.has( "scriptInicializacao" ) ) etapa.setTxScriptInicializacao( alteracoes.isNull( "scriptInicializacao" ) ? null : vazioParaNulo( alteracoes.getString( "scriptInicializacao" ) ) );
				if( alteracoes.has( "scriptFinalizacao" ) ) etapa.setTxScriptFinalizacao( alteracoes.isNull( "scriptFinalizacao" ) ? null : vazioParaNulo( alteracoes.getString( "scriptFinalizacao" ) ) );
				if( alteracoes.has( "prazo" ) || alteracoes.has( "unidadePrazo" ) ) {
					if( !"E".equals( etapa.getTpBloco() ) ) throw invalido( "Concentrador não possui prazo." );
					int prazo = alteracoes.has( "prazo" ) ? alteracoes.isNull( "prazo" ) ? 0 : alteracoes.getInt( "prazo" ) : etapa.getNrPrazo() == null ? 0 : etapa.getNrPrazo();
					String unidade = alteracoes.has( "unidadePrazo" ) ? alteracoes.isNull( "unidadePrazo" ) ? "" : alteracoes.getString( "unidadePrazo" ) : etapa.getTpUnidadePrazo() == null ? "" : etapa.getTpUnidadePrazo();
					if( prazo < 0 || prazo > Short.MAX_VALUE || ( prazo == 0 ) != unidade.isBlank() || !unidade.isBlank() && !Set.of( "U", "C", "H" ).contains( unidade ) ) throw invalido( "Informe prazo positivo e unidade juntos, ou remova ambos." );
					etapa.setNrPrazo( prazo == 0 ? null : prazo );
					etapa.setTpUnidadePrazo( prazo == 0 ? null : unidade );
				}
				if( alteracoes.has( "resultadoPadrao" ) ) {
					String resultado = alteracoes.isNull( "resultadoPadrao" ) ? "" : alteracoes.getString( "resultadoPadrao" );
					if( !"E".equals( etapa.getTpBloco() ) || !resultado.isBlank() && !Set.of( "P", "N" ).contains( resultado ) ) throw invalido( "Resultado padrão inválido." );
					etapa.setTpResultadoPadrao( resultado.isBlank() ? null : resultado );
				}
				if( alteracoes.has( "documentos" ) ) {
					if( !"E".equals( etapa.getTpBloco() ) ) throw invalido( "Concentrador não gera documentos." );
					JSONArray documentos = alteracoes.getJSONArray( "documentos" );
					Set<UUID> modelos = selecionarUuids( conexao, "select ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
					Set<UUID> recebidos = new HashSet<>();
					for( int i = 0; i < documentos.length(); i++ ) if( !modelos.contains( uuid( documentos.getString( i ) ) ) || !recebidos.add( uuid( documentos.getString( i ) ) ) ) throw invalido( "Documento inválido ou repetido na etapa." );
					etapa.setJsGeracaoDocumentos( documentos.length() == 0 ? null : new JSONObject().put( "aoFinalizar", documentos ).toString() );
				}
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "alteracoes", alteracoes );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject definirSaidas( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa, JSONArray saidas ) throws Exception {

		exigirCriador( usuario );
		if( saidas == null ) throw invalido( "Informe a lista de saídas da etapa." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				JSONArray gravadas = substituirSaidas( conexao, idVersao, idEtapa, saidas );
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idOrigem", idEtapa.toString() ).put( "saidas", gravadas );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject excluirLigacao( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idLigacao ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				UUID idOrigem = null;
				String sql = "with recursive cadeia as (select e.ID_PROTOCOLO_ETAPA as origem, e.ID_ENCAMINHAMENTO as caminho "
					+ "from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_VERSAO = ? and e.ID_ENCAMINHAMENTO is not null "
					+ "union select c.origem, x.ID_PROXIMO_ENCAMINHAMENTO from cadeia c join Processos.ENCAMINHAMENTOS x on x.ID_ENCAMINHAMENTO = c.caminho "
					+ "where x.ID_PROXIMO_ENCAMINHAMENTO is not null) select origem from cadeia where caminho = ?";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idVersao );
					consulta.setObject( 2, idLigacao );
					try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) idOrigem = linha.getObject( 1, UUID.class ); }
				}
				if( idOrigem == null ) throw invalido( "Ligação não encontrada neste rascunho." );
				ProtocoloEtapa origem = exigirEtapa( conexao, idVersao, idOrigem, null );
				JSONArray restantes = new JSONArray();
				List<Encaminhamento> caminhos = encaminhamentosDaEtapa( conexao, origem );
				int indiceExcluido = -1;
				for( int i = 0; i < caminhos.size(); i++ ) {
					Encaminhamento caminho = caminhos.get( i );
					if( idLigacao.equals( caminho.getIdEncaminhamento() ) ) { indiceExcluido = i; continue; }
					restantes.put( new JSONObject().put( "id", caminho.getIdEncaminhamento().toString() )
						.put( "destino", caminho.getIdProximaEtapa() == null ? JSONObject.NULL : caminho.getIdProximaEtapa().toString() ).put( "tipo", caminho.getTpEncaminhamento() )
						.put( "teste", caminho.getTxTeste() == null ? "" : caminho.getTxTeste() )
						.put( "rotulo", caminho.getDsRotulo() == null ? "" : caminho.getDsRotulo() )
						.put( "x", caminho.getNrPosicaoX() == null ? JSONObject.NULL : caminho.getNrPosicaoX() )
						.put( "y", caminho.getNrPosicaoY() == null ? JSONObject.NULL : caminho.getNrPosicaoY() ) );
				}
				if( indiceExcluido < 0 ) throw invalido( "Ligação não encontrada na origem." );
				Encaminhamento excluido = caminhos.get( indiceExcluido );
				if( "T".equals( excluido.getTpEncaminhamento() ) ) {
					excluido.setIdProximaEtapa( null );
					new EncaminhamentoNegocio( conexao, excluido ).altera();
					restantes.put( new JSONObject().put( "id", excluido.getIdEncaminhamento().toString() )
						.put( "destino", JSONObject.NULL ).put( "tipo", excluido.getTpEncaminhamento() )
						.put( "teste", excluido.getTxTeste() == null ? "" : excluido.getTxTeste() )
						.put( "rotulo", excluido.getDsRotulo() == null ? "" : excluido.getDsRotulo() )
						.put( "x", excluido.getNrPosicaoX() == null ? JSONObject.NULL : excluido.getNrPosicaoX() )
						.put( "y", excluido.getNrPosicaoY() == null ? JSONObject.NULL : excluido.getNrPosicaoY() ) );
					tocarVersao( conexao, idVersao );
					conexao.commit();
					return new JSONObject().put( "idOrigem", idOrigem.toString() ).put( "idLigacao", idLigacao.toString() ).put( "saidas", restantes );
				}
				if( indiceExcluido == 0 ) {
					origem.setIdEncaminhamento( excluido.getIdProximoEncaminhamento() );
					new ProtocoloEtapaNegocio( conexao, origem ).altera();
				} else {
					Encaminhamento anterior = caminhos.get( indiceExcluido - 1 );
					anterior.setIdProximoEncaminhamento( excluido.getIdProximoEncaminhamento() );
					new EncaminhamentoNegocio( conexao, anterior ).altera();
				}
				new EncaminhamentoNegocio( conexao, excluido ).exclui();
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idOrigem", idOrigem.toString() ).put( "idLigacao", idLigacao.toString() ).put( "saidas", restantes );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject excluirEtapa( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				ProtocoloEtapa etapa = exigirEtapa( conexao, idVersao, idEtapa, null );
				JSONArray removidas = new JSONArray();
				JSONArray origens = new JSONArray();
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				if( idEtapa.equals( versao.getIdEtapaInicial() ) ) {
					versao.setIdEtapaInicial( null );
					versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
					new ProtocoloVersaoNegocio( conexao, versao ).altera();
				}
				String origensAfetadas = "with recursive cadeia as (select e.ID_PROTOCOLO_ETAPA as origem, e.ID_ENCAMINHAMENTO as caminho "
					+ "from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_VERSAO = ? and e.ID_ENCAMINHAMENTO is not null "
					+ "union select c.origem, x.ID_PROXIMO_ENCAMINHAMENTO from cadeia c join Processos.ENCAMINHAMENTOS x on x.ID_ENCAMINHAMENTO = c.caminho "
					+ "where x.ID_PROXIMO_ENCAMINHAMENTO is not null) "
					+ "select distinct c.origem from cadeia c join Processos.ENCAMINHAMENTOS x on x.ID_ENCAMINHAMENTO = c.caminho "
					+ "where c.origem = ? or x.ID_PROXIMA_ETAPA = ?";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( origensAfetadas ) ) {
					consulta.setObject( 1, idVersao );
					consulta.setObject( 2, idEtapa );
					consulta.setObject( 3, idEtapa );
					List<UUID> ids = new ArrayList<>();
					try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) ids.add( linhas.getObject( 1, UUID.class ) ); }
					for( UUID idOrigem : ids ) {
						ProtocoloEtapa origem = exigirEtapa( conexao, idVersao, idOrigem, null );
						List<Encaminhamento> caminhos = encaminhamentosDaEtapa( conexao, origem );
						JSONArray restantes = new JSONArray();
						boolean mudou = false;
						for( Encaminhamento caminho : caminhos ) {
							if( idOrigem.equals( idEtapa ) || idEtapa.equals( caminho.getIdProximaEtapa() ) ) { removidas.put( caminho.getIdEncaminhamento().toString() ); mudou = true; }
							else restantes.put( new JSONObject().put( "id", caminho.getIdEncaminhamento().toString() ).put( "destino", caminho.getIdProximaEtapa() == null ? JSONObject.NULL : caminho.getIdProximaEtapa().toString() )
								.put( "tipo", caminho.getTpEncaminhamento() ).put( "teste", caminho.getTxTeste() == null ? "" : caminho.getTxTeste() )
								.put( "rotulo", caminho.getDsRotulo() == null ? "" : caminho.getDsRotulo() )
								.put( "x", caminho.getNrPosicaoX() == null ? JSONObject.NULL : caminho.getNrPosicaoX() )
								.put( "y", caminho.getNrPosicaoY() == null ? JSONObject.NULL : caminho.getNrPosicaoY() ) );
						}
						if( mudou ) {
							substituirSaidas( conexao, idVersao, idOrigem, restantes );
							if( !idOrigem.equals( idEtapa ) ) origens.put( idOrigem.toString() );
						}
					}
				}
				JSONArray destinatariosRemovidos = new JSONArray();
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ? or ID_ETAPA_REFERENCIA = ?" ) ) {
					consulta.setObject( 1, idEtapa );
					consulta.setObject( 2, idEtapa );
					List<UUID> ids = new ArrayList<>();
					try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) {
						ids.add( linhas.getObject( 1, UUID.class ) );
						destinatariosRemovidos.put( new JSONObject().put( "id", linhas.getString( 1 ) ).put( "idEtapa", linhas.getString( 2 ) ) );
					} }
					for( UUID id : ids ) new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, id ) ).exclui();
				}
				new ProtocoloEtapaNegocio( conexao, etapa ).exclui();
				boolean formularioRemovido = new FormularioExclusaoService().excluirSeOrfao( conexao, etapa.getIdFormulario() );
				tocarVersao( conexao, idVersao );
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "idEtapaInicial", versao.getIdEtapaInicial() == null ? JSONObject.NULL : versao.getIdEtapaInicial().toString() )
					.put( "ligacoesRemovidas", removidas ).put( "origensAlteradas", origens ).put( "destinatariosRemovidos", destinatariosRemovidos )
					.put( "idFormularioRemovido", formularioRemovido ? etapa.getIdFormulario().toString() : JSONObject.NULL );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private JSONArray substituirSaidas( Conexao conexao, UUID idVersao, UUID idEtapa, JSONArray saidas ) throws Exception {

		ProtocoloEtapa origem = exigirEtapa( conexao, idVersao, idEtapa, null );
		List<Encaminhamento> antigos = encaminhamentosDaEtapa( conexao, origem );
		Map<UUID, Encaminhamento> porId = new HashMap<>();
		for( Encaminhamento antigo : antigos ) porId.put( antigo.getIdEncaminhamento(), antigo );
		Set<UUID> usados = new HashSet<>();
		Set<UUID> soltos = new HashSet<>();
		List<Encaminhamento> desejados = new ArrayList<>();
		for( int i = 0; i < saidas.length(); i++ ) {
			JSONObject dados = saidas.optJSONObject( i );
			if( dados == null ) throw invalido( "Saída inválida." );
			String tipo = dados.optString( "tipo", "E" );
			if( !Set.of( "E", "T", "C" ).contains( tipo ) ) throw invalido( "Tipo de saída inválido." );
			UUID destino = temValor( dados, "destino" ) ? uuidObrigatorio( dados, "destino" ) : null;
			if( destino == null && !"T".equals( tipo ) ) throw invalido( "Somente uma decisão pode ficar sem destino no rascunho." );
			if( destino != null ) {
				if( destino.equals( idEtapa ) ) throw invalido( "Uma etapa não pode ligar-se a si mesma." );
				exigirEtapa( conexao, idVersao, destino, null );
				if( existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ? and ID_ETAPA_INICIAL = ?", idVersao, destino ) ) throw invalido( "A etapa inicial não pode receber ligações." );
			}
			String teste = dados.optString( "teste", "" ).strip();
			if( "E".equals( tipo ) && !teste.isEmpty() ) throw invalido( "Saída direta não possui condição." );
			String rotulo = dados.optString( "rotulo", "" ).strip();
			if( rotulo.length() > 40 || temValor( dados, "x" ) != temValor( dados, "y" ) || !"T".equals( tipo ) && temValor( dados, "x" ) ) throw invalido( "Rótulo ou posição inválida na saída." );
			UUID id = temValor( dados, "id" ) ? uuidObrigatorio( dados, "id" ) : null;
			if( id == null ) for( Encaminhamento antigo : antigos ) {
				if( usados.contains( antigo.getIdEncaminhamento() ) ) continue;
				if( Objects.equals( destino, antigo.getIdProximaEtapa() ) && tipo.equals( antigo.getTpEncaminhamento() )
					&& Objects.equals( "E".equals( tipo ) ? null : teste, antigo.getTxTeste() ) && Objects.equals( vazioParaNulo( rotulo ), antigo.getDsRotulo() ) ) {
					id = antigo.getIdEncaminhamento();
					break;
				}
			}
			if( id == null && antigos.size() == saidas.length() && !usados.contains( antigos.get( i ).getIdEncaminhamento() ) ) id = antigos.get( i ).getIdEncaminhamento();
			if( id == null ) id = UUID.randomUUID();
			if( !usados.add( id ) ) throw invalido( "Saída repetida." );
			Encaminhamento caminho = porId.get( id );
			if( caminho == null && dados.has( "id" ) ) {
				if( !"T".equals( tipo ) ) throw invalido( "O encaminhamento não pertence à origem." );
				caminho = exigirDecisaoSolta( conexao, idVersao, id );
				soltos.add( id );
			}
			if( caminho == null ) { caminho = new Encaminhamento(); caminho.setIdEncaminhamento( id ); caminho.setIdProtocoloVersao( idVersao ); }
			caminho.setTpEncaminhamento( tipo );
			caminho.setIdProximaEtapa( destino );
			caminho.setTxTeste( "E".equals( tipo ) ? null : teste );
			caminho.setDsRotulo( rotulo.isEmpty() ? null : rotulo );
			if( !"T".equals( tipo ) ) {
				caminho.setNrPosicaoX( null );
				caminho.setNrPosicaoY( null );
			} else if( dados.has( "x" ) || dados.has( "y" ) ) {
				caminho.setNrPosicaoX( temValor( dados, "x" ) ? dados.getInt( "x" ) : null );
				caminho.setNrPosicaoY( temValor( dados, "y" ) ? dados.getInt( "y" ) : null );
			}
			desejados.add( caminho );
		}
		origem.setIdEncaminhamento( null );
		new ProtocoloEtapaNegocio( conexao, origem ).altera();
		for( Encaminhamento antigo : antigos ) if( antigo.getIdProximoEncaminhamento() != null ) {
			antigo.setIdProximoEncaminhamento( null );
			new EncaminhamentoNegocio( conexao, antigo ).altera();
		}
		for( Encaminhamento antigo : antigos ) if( !usados.contains( antigo.getIdEncaminhamento() ) ) new EncaminhamentoNegocio( conexao, antigo ).exclui();
		UUID proximo = null;
		for( int i = desejados.size() - 1; i >= 0; i-- ) {
			Encaminhamento caminho = desejados.get( i );
			caminho.setIdProximoEncaminhamento( proximo );
			if( porId.containsKey( caminho.getIdEncaminhamento() ) || soltos.contains( caminho.getIdEncaminhamento() ) ) new EncaminhamentoNegocio( conexao, caminho ).altera();
			else new EncaminhamentoNegocio( conexao, caminho ).insere();
			proximo = caminho.getIdEncaminhamento();
		}
		if( proximo != null ) {
			origem.setIdEncaminhamento( proximo );
			origem.setTpResultadoPadrao( null );
			origem.setNrPosicaoFimX( null );
			origem.setNrPosicaoFimY( null );
			new ProtocoloEtapaNegocio( conexao, origem ).altera();
		}
		JSONArray retorno = new JSONArray();
		for( Encaminhamento caminho : desejados ) retorno.put( new JSONObject().put( "id", caminho.getIdEncaminhamento().toString() )
			.put( "origem", idEtapa.toString() ).put( "destino", caminho.getIdProximaEtapa() == null ? JSONObject.NULL : caminho.getIdProximaEtapa().toString() ).put( "tipo", caminho.getTpEncaminhamento() )
			.put( "teste", caminho.getTxTeste() == null ? "" : caminho.getTxTeste() ).put( "rotulo", caminho.getDsRotulo() == null ? "" : caminho.getDsRotulo() )
			.put( "x", caminho.getNrPosicaoX() == null ? JSONObject.NULL : caminho.getNrPosicaoX() )
			.put( "y", caminho.getNrPosicaoY() == null ? JSONObject.NULL : caminho.getNrPosicaoY() ) );
		return retorno;
	}

	private List<Encaminhamento> encaminhamentosDaEtapa( Conexao conexao, ProtocoloEtapa etapa ) throws Exception {

		List<Encaminhamento> lista = new ArrayList<>();
		Set<UUID> vistos = new HashSet<>();
		UUID atual = etapa.getIdEncaminhamento();
		while( atual != null ) {
			if( !vistos.add( atual ) ) throw invalido( "Cadeia de saídas circular." );
			Encaminhamento caminho = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, atual );
			if( caminho == null || !etapa.getIdProtocoloVersao().equals( caminho.getIdProtocoloVersao() ) ) throw invalido( "Saída da etapa indisponível." );
			lista.add( caminho );
			atual = caminho.getIdProximoEncaminhamento();
		}
		return lista;
	}

	public JSONObject salvarDestinatarios( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa, JSONArray regras ) throws Exception {

		exigirCriador( usuario );
		if( regras == null ) throw invalido( "Informe as regras da etapa." );
		long inicio = System.nanoTime();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select TP_BLOCO from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? for update" ) ) {
					bloqueio.setObject( 1, idEtapa );
					bloqueio.setObject( 2, idVersao );
					try ( ResultSet linha = bloqueio.executeQuery() ) {
						if( !linha.next() || !"E".equals( linha.getString( 1 ) ) ) throw invalido( "Etapa indisponível para destinatários." );
					}
				}
				Map<String, UUID> ids = new HashMap<>();
				for( UUID id : selecionarUuids( conexao, "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) ids.put( id.toString(), id );
				boolean inicial = existeAtivo( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ? and ID_ETAPA_INICIAL = ?", idVersao, idEtapa );
				if( inicial ) for( int i = 0; i < regras.length(); i++ ) {
					JSONObject regra = regras.optJSONObject( i );
					if( regra == null || !"F".equals( regra.optString( "tpReferencia", "F" ) ) || !"R".equals( regra.optString( "tpPapel", "R" ) ) ) throw invalido( "A etapa inicial aceita apenas destinatários fixos, sem substitutos." );
				}
				for( UUID id : selecionarUuids( conexao, "select ID_ETAPA_DESTINATARIO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?", idEtapa ) ) {
					new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, id ) ).exclui();
				}
				for( int i = 0; i < regras.length(); i++ ) {
					JSONObject regra = regras.optJSONObject( i );
					if( regra == null ) throw invalido( "Regra de destinatário inválida." );
					inserirDestinatario( conexao, idEtapa, regra, ids );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		LOG.info( "SALVAR_DESTINATARIOS_ETAPA: gravacao=" + ( System.nanoTime() - inicio ) / 1_000_000 + " ms" );
		return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "destinatarios", regras );
	}

	public JSONObject salvarPosicoes( String hashSessao, UUID idProtocolo, UUID idVersao, JSONArray posicoes ) throws Exception {

		long inicio = System.nanoTime();
		if( posicoes == null || posicoes.length() == 0 ) throw invalido( "Informe as posições dos blocos." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			long conexaoObtida = System.nanoTime();
			conexao.beginTransaction();
			try {
				String sql = "update Processos.PROTOCOLO_VERSOES v set DT_ALTERACAO = ? "
					+ "from Processos.PROTOCOLOS p, Cadastro.HISTORICO_LOGINS h "
					+ "join Cadastro.USUARIO_ORIGENS_LOGIN origem on origem.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
					+ "join Cadastro.USUARIOS_SISTEMA usuario on usuario.ID_USUARIO_SISTEMA = origem.ID_USUARIO_SISTEMA "
					+ "join Cadastro.ORIGENS_LOGIN tipo on tipo.ID_ORIGEM_LOGIN = origem.ID_ORIGEM_LOGIN "
					+ "where v.ID_PROTOCOLO_VERSAO = ? and v.ID_PROTOCOLO = ? and p.ID_PROTOCOLO = v.ID_PROTOCOLO "
					+ "and p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA and v.ID_USUARIO_RESPONSAVEL = usuario.ID_USUARIO_SISTEMA "
					+ "and v.NR_VERSAO = -1 and v.TP_SITUACAO = 'R' "
					+ "and h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
					+ "and origem.SN_EMAIL_VERIFICADO = true and origem.DT_REVOGACAO is null and usuario.DT_EXCLUSAO is null "
					+ "and tipo.CD_ORIGEM = 1 and tipo.SN_ATIVA = true and tipo.DT_EXCLUSAO is null";
				try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
					alteracao.setTimestamp( 1, Timestamp.from( Instant.now() ) );
					alteracao.setObject( 2, idVersao );
					alteracao.setObject( 3, idProtocolo );
					alteracao.setString( 4, hashSessao );
					if( alteracao.executeUpdate() != 1 ) throw new ArgousFormsApiException( 409, "GRAVACAO_INDISPONIVEL", "Sessão ou rascunho indisponível para edição." );
				}
				long rascunhoValidado = System.nanoTime();
				Set<String> recebidos = new HashSet<>();
				long gravacaoNanos = 0;
				for( int i = 0; i < posicoes.length(); i++ ) {
					JSONObject posicao = posicoes.optJSONObject( i );
					if( posicao == null ) throw invalido( "Posição de bloco inválida." );
					String tipo = posicao.optString( "tipo", "etapa" );
					UUID id = uuidObrigatorio( posicao, "id" );
					if( !recebidos.add( tipo + id ) ) throw invalido( "Elemento repetido nas posições." );
					if( "decisao".equals( tipo ) ) {
						long inicioGravacao = System.nanoTime();
						try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.ENCAMINHAMENTOS set NR_POSICAO_X = ?, NR_POSICAO_Y = ? where ID_ENCAMINHAMENTO = ? and ID_PROTOCOLO_VERSAO = ? and TP_ENCAMINHAMENTO = 'T'" ) ) {
							alteracao.setInt( 1, posicao.getInt( "x" ) );
							alteracao.setInt( 2, posicao.getInt( "y" ) );
							alteracao.setObject( 3, id );
							alteracao.setObject( 4, idVersao );
							if( alteracao.executeUpdate() != 1 ) throw invalido( "Decisão inválida." );
						}
						gravacaoNanos += System.nanoTime() - inicioGravacao;
				} else if( "inicio".equals( tipo ) ) {
					long inicioGravacao = System.nanoTime();
					try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLO_VERSOES set NR_POSICAO_INICIO_X = ?, NR_POSICAO_INICIO_Y = ? where ID_PROTOCOLO_VERSAO = ? and NR_VERSAO = -1 and TP_SITUACAO = 'R'" ) ) {
						alteracao.setInt( 1, posicao.getInt( "x" ) );
						alteracao.setInt( 2, posicao.getInt( "y" ) );
						alteracao.setObject( 3, idVersao );
						if( alteracao.executeUpdate() != 1 ) throw invalido( "Início indisponível." );
					}
					gravacaoNanos += System.nanoTime() - inicioGravacao;
				} else if( "tamanhoDecisao".equals( tipo ) ) {
						int tamanho = posicao.getInt( "tamanho" );
						if( tamanho < 48 || tamanho > Short.MAX_VALUE ) throw invalido( "Tamanho da decisão inválido." );
						long inicioGravacao = System.nanoTime();
						try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLO_VERSOES set VL_TAMANHO_DECISAO = ? where ID_PROTOCOLO_VERSAO = ? and NR_VERSAO = -1 and TP_SITUACAO = 'R'" ) ) {
							alteracao.setInt( 1, tamanho );
							alteracao.setObject( 2, idVersao );
							if( alteracao.executeUpdate() != 1 ) throw invalido( "Versão inválida para a decisão." );
						}
						gravacaoNanos += System.nanoTime() - inicioGravacao;
					} else {
						long inicioGravacao = System.nanoTime();
						if( "fim".equals( tipo ) ) {
							boolean limpar = posicao.optBoolean( "limpar", false );
							if( limpar && ( temValor( posicao, "x" ) || temValor( posicao, "y" ) ) ) throw invalido( "Não informe coordenadas ao remover o Fim." );
							if( !limpar && ( !temValor( posicao, "x" ) || !temValor( posicao, "y" ) ) ) throw invalido( "Informe as duas coordenadas do Fim." );
							try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLOS_ETAPAS set NR_POSICAO_FIM_X = ?, NR_POSICAO_FIM_Y = ? where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? and TP_BLOCO = 'E' and ID_ENCAMINHAMENTO is null" ) ) {
								if( limpar ) { alteracao.setNull( 1, java.sql.Types.INTEGER ); alteracao.setNull( 2, java.sql.Types.INTEGER ); }
								else { alteracao.setInt( 1, posicao.getInt( "x" ) ); alteracao.setInt( 2, posicao.getInt( "y" ) ); }
								alteracao.setObject( 3, id );
								alteracao.setObject( 4, idVersao );
								if( alteracao.executeUpdate() != 1 ) throw invalido( "Fim inválido nas posições." );
							}
						} else if( "etapa".equals( tipo ) ) {
							if( posicao.has( "x" ) != posicao.has( "y" ) ) throw invalido( "Informe as duas coordenadas da etapa." );
							if( posicao.has( "largura" ) != posicao.has( "altura" ) ) throw invalido( "Informe largura e altura juntas." );
							boolean temPosicao = posicao.has( "x" );
							boolean temTamanho = posicao.has( "largura" );
							if( !temPosicao && !temTamanho ) throw invalido( "Informe a posição ou o tamanho da etapa." );
							if( temTamanho ) {
								int largura = posicao.getInt( "largura" );
								int altura = posicao.getInt( "altura" );
								if( largura < 120 || altura < 48 || largura > Short.MAX_VALUE || altura > Short.MAX_VALUE ) throw invalido( "Tamanho da etapa inválido." );
							}
							String campos = temPosicao && temTamanho ? "NR_POSICAO_X = ?, NR_POSICAO_Y = ?, VL_LARGURA = ?, VL_ALTURA = ?"
								: temPosicao ? "NR_POSICAO_X = ?, NR_POSICAO_Y = ?" : "VL_LARGURA = ?, VL_ALTURA = ?";
							try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLOS_ETAPAS set " + campos + " where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ?" ) ) {
								int parametro = 1;
								if( temPosicao ) { alteracao.setInt( parametro++, posicao.getInt( "x" ) ); alteracao.setInt( parametro++, posicao.getInt( "y" ) ); }
								if( temTamanho ) { alteracao.setInt( parametro++, posicao.getInt( "largura" ) ); alteracao.setInt( parametro++, posicao.getInt( "altura" ) ); }
								alteracao.setObject( parametro++, id );
								alteracao.setObject( parametro, idVersao );
								if( alteracao.executeUpdate() != 1 ) throw invalido( "Bloco inválido nas posições." );
							}
						} else throw invalido( "Tipo de elemento inválido." );
						gravacaoNanos += System.nanoTime() - inicioGravacao;
					}
				}
				long alteracoesConcluidas = System.nanoTime();
				conexao.commit();
				LOG.info( "SALVAR_POSICOES_FLUXO_PROTOCOLO: conexao=" + ( conexaoObtida - inicio ) / 1_000_000 + " ms, rascunho_e_versao=" + ( rascunhoValidado - conexaoObtida ) / 1_000_000 + " ms, gravacao=" + gravacaoNanos / 1_000_000 + " ms, commit=" + ( System.nanoTime() - alteracoesConcluidas ) / 1_000_000 + " ms, elementos=" + posicoes.length() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "gravadas", posicoes.length() );
	}

	public JSONObject consultarPublicado( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, int numeroVersao ) throws Exception {

		if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode consultar este Protocolo." );
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_VERSAO, p.ID_USUARIO_CRIADOR from Processos.PROTOCOLO_VERSOES v join Processos.PROTOCOLOS p on p.ID_PROTOCOLO = v.ID_PROTOCOLO where v.ID_PROTOCOLO = ? and v.NR_VERSAO = ? and v.TP_SITUACAO = 'P'" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setInt( 2, numeroVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "VERSAO_NAO_ENCONTRADA", "Versão publicada não encontrada." );
				if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) && !usuario.idUsuario().toString().equals( linha.getString( 2 ) ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode consultar este Protocolo." );
				return consultarVersao( conexao, linha.getObject( 1, UUID.class ) );
			}
		}
	}

	private JSONObject consultarVersao( Conexao conexao, UUID idVersao ) throws Exception {

			JSONArray etapas = new JSONArray();
			JSONArray ligacoes = new JSONArray();
			JSONArray decisoesSoltas = new JSONArray();
			String inicio = null;
			Map<UUID, UUID> encaminhamentos = new HashMap<>();
			Set<String> destinos = new HashSet<>();
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA, ID_FORMULARIO, DS_TITULO, DS_OBSERVACOES, NR_POSICAO_X, NR_POSICAO_Y, TX_SCRIPT_INICIALIZACAO, TX_SCRIPT_FINALIZACAO, ID_ENCAMINHAMENTO, JS_GERACAO_DOCUMENTOS, TP_RESULTADO_PADRAO, NR_PRAZO, TP_UNIDADE_PRAZO, TP_BLOCO, VL_LARGURA, VL_ALTURA, NR_POSICAO_FIM_X, NR_POSICAO_FIM_Y, TP_LADO_ENTRADA, TP_LADO_SAIDA, CD_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? order by DS_TITULO" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) {
						UUID id = (UUID) linhas.getObject( 1 );
						JSONObject etapa = new JSONObject().put( "id", id.toString() ).put( "formularioId", linhas.getString( 2 ) ).put( "titulo", linhas.getString( 3 ) ).put( "codigo", linhas.getString( 21 ) )
							.put( "descricao", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
							.put( "x", linhas.getObject( 5 ) == null ? JSONObject.NULL : linhas.getInt( 5 ) )
							.put( "y", linhas.getObject( 6 ) == null ? JSONObject.NULL : linhas.getInt( 6 ) )
							.put( "scriptInicializacao", linhas.getString( 7 ) == null ? "" : linhas.getString( 7 ) ).put( "scriptFinalizacao", linhas.getString( 8 ) == null ? "" : linhas.getString( 8 ) )
							.put( "destinatarios", new JSONArray() ).put( "documentos", new JSONArray() )
							.put( "resultadoPadrao", linhas.getString( 11 ) == null ? JSONObject.NULL : linhas.getString( 11 ) )
							.put( "prazo", linhas.getObject( 12 ) == null ? JSONObject.NULL : linhas.getInt( 12 ) )
							.put( "unidadePrazo", linhas.getString( 13 ) == null ? JSONObject.NULL : linhas.getString( 13 ) )
							.put( "tipoBloco", linhas.getString( 14 ) )
							.put( "largura", linhas.getObject( 15 ) == null ? JSONObject.NULL : linhas.getInt( 15 ) )
							.put( "altura", linhas.getObject( 16 ) == null ? JSONObject.NULL : linhas.getInt( 16 ) )
							.put( "fimX", linhas.getObject( 17 ) == null ? JSONObject.NULL : linhas.getInt( 17 ) )
							.put( "fimY", linhas.getObject( 18 ) == null ? JSONObject.NULL : linhas.getInt( 18 ) )
							.put( "ladoEntrada", linhas.getString( 19 ) == null ? "C" : linhas.getString( 19 ) )
							.put( "ladoSaida", linhas.getString( 20 ) == null ? "B" : linhas.getString( 20 ) );
						String js = linhas.getString( 10 );
						if( js != null ) {
							JSONArray automaticos = new JSONObject( js ).optJSONArray( "aoFinalizar" );
							if( automaticos != null ) etapa.put( "documentos", automaticos );
						}
						UUID encaminhamento = (UUID) linhas.getObject( 9 );
						if( encaminhamento != null ) encaminhamentos.put( id, encaminhamento );
						etapas.put( etapa );
					}
				}
			}
			for( int i = 0; i < etapas.length(); i++ ) {
				JSONObject etapa = etapas.getJSONObject( i );
				UUID id = uuid( etapa.getString( "id" ) );
				etapa.put( "camposCondicao", camposDirecionamento( conexao, idVersao, id ) );
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG_GRUPO, CD_TAG_USUARIO, CD_TAG_VINCULO, TP_REFERENCIA, ID_ETAPA_REFERENCIA, TP_PAPEL, JS_CONDICAO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?" ) ) {
					consulta.setObject( 1, id );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) etapa.getJSONArray( "destinatarios" ).put( new JSONObject()
							.put( "idUsuarioSistema", linhas.getString( 1 ) == null ? JSONObject.NULL : linhas.getString( 1 ) )
							.put( "idGrupo", linhas.getObject( 2 ) == null ? JSONObject.NULL : linhas.getInt( 2 ) )
							.put( "cdTagGrupo", linhas.getString( 3 ) == null ? JSONObject.NULL : linhas.getString( 3 ) )
							.put( "cdTagUsuario", linhas.getString( 4 ) == null ? JSONObject.NULL : linhas.getString( 4 ) )
							.put( "cdTagVinculo", linhas.getString( 5 ) == null ? JSONObject.NULL : linhas.getString( 5 ) )
							.put( "tpReferencia", linhas.getString( 6 ) ).put( "idEtapaReferencia", linhas.getString( 7 ) == null ? JSONObject.NULL : linhas.getString( 7 ) )
							.put( "tpPapel", linhas.getString( 8 ) )
							.put( "condicao", linhas.getString( 9 ) == null ? JSONObject.NULL : new JSONObject( linhas.getString( 9 ) ) ) );
					}
				}
				UUID atual = encaminhamentos.get( id );
				Set<UUID> visitados = new HashSet<>();
				while( atual != null && visitados.add( atual ) ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO, TP_ENCAMINHAMENTO, TX_TESTE, DS_ROTULO, NR_POSICAO_X, NR_POSICAO_Y, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO from Processos.ENCAMINHAMENTOS where ID_ENCAMINHAMENTO = ? and ID_PROTOCOLO_VERSAO = ?" ) ) {
						consulta.setObject( 1, atual );
						consulta.setObject( 2, idVersao );
						try ( ResultSet linhas = consulta.executeQuery() ) {
							if( !linhas.next() ) throw invalido( "O fluxo contém um encaminhamento inexistente." );
							String destino = linhas.getString( 1 );
						ligacoes.put( new JSONObject().put( "id", atual.toString() ).put( "origem", id.toString() ).put( "destino", destino == null ? JSONObject.NULL : destino )
								.put( "tipo", linhas.getString( 3 ) ).put( "teste", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
								.put( "rotulo", linhas.getString( 5 ) == null ? "" : linhas.getString( 5 ) )
								.put( "x", linhas.getObject( 6 ) == null ? JSONObject.NULL : linhas.getInt( 6 ) )
								.put( "y", linhas.getObject( 7 ) == null ? JSONObject.NULL : linhas.getInt( 7 ) )
								.put( "ladoEntrada", linhas.getString( 8 ) == null ? JSONObject.NULL : linhas.getString( 8 ) )
								.put( "ladoSim", linhas.getString( 9 ) == null ? JSONObject.NULL : linhas.getString( 9 ) )
								.put( "ladoNao", linhas.getString( 10 ) == null ? JSONObject.NULL : linhas.getString( 10 ) ) );
							destinos.add( destino );
							atual = (UUID) linhas.getObject( 2 );
						}
					}
				}
			}
			Integer inicioX = null;
			Integer inicioY = null;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_INICIAL, NR_POSICAO_INICIO_X, NR_POSICAO_INICIO_Y from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( linha.next() ) {
						inicio = linha.getString( 1 );
						inicioX = linha.getObject( 2 ) == null ? null : linha.getInt( 2 );
						inicioY = linha.getObject( 3 ) == null ? null : linha.getInt( 3 );
					}
				}
			}
			Set<String> alcançadas = new HashSet<>();
			if( inicio != null ) {
				List<String> fila = new ArrayList<>();
				fila.add( inicio );
				for( int i = 0; i < fila.size(); i++ ) if( alcançadas.add( fila.get( i ) ) ) {
					for( int j = 0; j < ligacoes.length(); j++ ) {
						JSONObject ligacao = ligacoes.getJSONObject( j );
						if( fila.get( i ).equals( ligacao.getString( "origem" ) ) && temValor( ligacao, "destino" ) ) fila.add( ligacao.getString( "destino" ) );
					}
				}
			}
			for( int i = 0; i < etapas.length(); i++ ) {
				JSONObject etapa = etapas.getJSONObject( i );
				etapa.put( "foraDoPercurso", !alcançadas.contains( etapa.getString( "id" ) ) );
			}
			String sqlSoltas = "select d.ID_ENCAMINHAMENTO, d.NR_POSICAO_X, d.NR_POSICAO_Y, d.TX_TESTE, d.TP_LADO_ENTRADA, d.TP_LADO_SIM, d.TP_LADO_NAO from Processos.ENCAMINHAMENTOS d "
				+ "where d.ID_PROTOCOLO_VERSAO = ? and d.TP_ENCAMINHAMENTO = 'T' "
				+ "and not exists (select 1 from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_VERSAO = d.ID_PROTOCOLO_VERSAO and e.ID_ENCAMINHAMENTO = d.ID_ENCAMINHAMENTO) "
				+ "and not exists (select 1 from Processos.ENCAMINHAMENTOS anterior where anterior.ID_PROTOCOLO_VERSAO = d.ID_PROTOCOLO_VERSAO and anterior.ID_PROXIMO_ENCAMINHAMENTO = d.ID_ENCAMINHAMENTO)";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sqlSoltas ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) decisoesSoltas.put( new JSONObject()
					.put( "id", linhas.getString( 1 ) ).put( "x", linhas.getObject( 2 ) == null ? JSONObject.NULL : linhas.getInt( 2 ) )
					.put( "y", linhas.getObject( 3 ) == null ? JSONObject.NULL : linhas.getInt( 3 ) )
					.put( "teste", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) ).put( "destino", JSONObject.NULL )
					.put( "ladoEntrada", linhas.getString( 5 ) == null ? JSONObject.NULL : linhas.getString( 5 ) )
					.put( "ladoSim", linhas.getString( 6 ) == null ? JSONObject.NULL : linhas.getString( 6 ) )
					.put( "ladoNao", linhas.getString( 7 ) == null ? JSONObject.NULL : linhas.getString( 7 ) ) ); }
			}
			boolean permitirUnicos = true;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select SN_PERMITIR_DESTINATARIOS_UNICOS from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" );
				ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) permitirUnicos = linha.getBoolean( 1 ); }
			int tamanhoDecisao = 72;
			Double zoom = null;
			Integer visaoX = null;
			Integer visaoY = null;
			String tipoLigacao = "O";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select VL_TAMANHO_DECISAO, VL_ZOOM, NR_VISAO_X, NR_VISAO_Y, TP_LIGACAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( linha.next() ) {
						if( linha.getObject( 1 ) != null ) tamanhoDecisao = linha.getInt( 1 );
						zoom = linha.getObject( 2 ) == null ? null : linha.getDouble( 2 );
						visaoX = linha.getObject( 3 ) == null ? null : linha.getInt( 3 );
						visaoY = linha.getObject( 4 ) == null ? null : linha.getInt( 4 );
						if( linha.getString( 5 ) != null ) tipoLigacao = linha.getString( 5 );
					}
				}
			}
			return new JSONObject().put( "idVersao", idVersao.toString() ).put( "etapas", etapas ).put( "ligacoes", ligacoes )
				.put( "decisoesSoltas", decisoesSoltas ).put( "inicio", inicio == null ? JSONObject.NULL : inicio )
				.put( "idEtapaInicial", inicio == null ? JSONObject.NULL : inicio )
				.put( "inicioX", inicioX == null ? JSONObject.NULL : inicioX ).put( "inicioY", inicioY == null ? JSONObject.NULL : inicioY )
				.put( "tamanhoDecisao", tamanhoDecisao ).put( "geometriaLivre", true )
				.put( "zoom", zoom == null ? JSONObject.NULL : zoom ).put( "visaoX", visaoX == null ? JSONObject.NULL : visaoX ).put( "visaoY", visaoY == null ? JSONObject.NULL : visaoY )
				.put( "tipoLigacao", tipoLigacao )
				.put( "permitirDestinatariosUnicos", permitirUnicos );
	}

	private void validarCadeias( Map<String, List<JSONObject>> saidas ) throws ArgousFormsApiException {

		for( List<JSONObject> cadeia : saidas.values() ) {
			if( cadeia.isEmpty() ) continue;
			boolean decisao = "T".equals( cadeia.get( 0 ).optString( "tipo", "E" ) );
			if( decisao ) {
				if( cadeia.size() < 2 ) throw invalido( "Decisão precisa de teste e de um caso contrário." );
				for( int i = 0; i < cadeia.size() - 1; i++ ) if( !"T".equals( cadeia.get( i ).optString( "tipo", "E" ) ) ) throw invalido( "Decisão só aceita testes antes do caso contrário." );
				if( !"E".equals( cadeia.get( cadeia.size() - 1 ).optString( "tipo", "E" ) ) ) throw invalido( "Decisão deve terminar com caso contrário." );
			} else {
				if( cadeia.size() == 1 && !"E".equals( cadeia.get( 0 ).optString( "tipo", "E" ) ) ) throw invalido( "Uma saída única precisa ser direta." );
				boolean direta = false;
				for( JSONObject ligacao : cadeia ) {
					String tipo = ligacao.optString( "tipo", "E" );
					if( "T".equals( tipo ) ) throw invalido( "Teste de decisão não pode misturar-se com saídas paralelas." );
					if( "E".equals( tipo ) ) direta = true;
				}
				if( !direta ) throw invalido( "Saídas paralelas precisam de ao menos um ramo direto." );
			}
		}
	}

	private void atualizarFluxo( Conexao conexao, UUID idVersao, List<JSONObject> etapas, Map<String, UUID> ids, Map<String, List<JSONObject>> saidas ) throws Exception {

		JSONObject anterior = consultarVersao( conexao, idVersao );
		Map<String, JSONObject> etapasAnteriores = new HashMap<>();
		Map<String, List<JSONObject>> saidasAnteriores = new HashMap<>();
		for( int i = 0; i < anterior.getJSONArray( "etapas" ).length(); i++ ) {
			JSONObject etapa = anterior.getJSONArray( "etapas" ).getJSONObject( i );
			etapasAnteriores.put( etapa.getString( "id" ), etapa );
		}
		for( int i = 0; i < anterior.getJSONArray( "ligacoes" ).length(); i++ ) {
			JSONObject ligacao = anterior.getJSONArray( "ligacoes" ).getJSONObject( i );
			saidasAnteriores.computeIfAbsent( ligacao.getString( "origem" ), chave -> new ArrayList<>() ).add( ligacao );
		}

		Set<String> mantidas = new HashSet<>();
		for( JSONObject etapa : etapas ) if( etapasAnteriores.containsKey( etapa.getString( "id" ) ) ) mantidas.add( etapa.getString( "id" ) );
		Set<String> alteradas = new HashSet<>();
		for( String origem : etapasAnteriores.keySet() ) {
			if( !mesmasLigacoes( saidasAnteriores.getOrDefault( origem, List.of() ), saidas.getOrDefault( origem, List.of() ) ) ) alteradas.add( origem );
		}
		for( String origem : saidas.keySet() ) if( !etapasAnteriores.containsKey( origem ) ) alteradas.add( origem );

		for( String origem : alteradas ) {
			JSONObject antiga = etapasAnteriores.get( origem );
			if( antiga == null ) continue;
			UUID id = UUID.fromString( origem );
			ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, id );
			if( etapa.getIdEncaminhamento() != null ) {
				etapa.setIdEncaminhamento( null );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			}
			List<JSONObject> caminhos = saidasAnteriores.getOrDefault( origem, List.of() );
			for( JSONObject caminhoAntigo : caminhos ) {
				Encaminhamento caminho = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, UUID.fromString( caminhoAntigo.getString( "id" ) ) );
				if( caminho.getIdProximoEncaminhamento() != null ) {
					caminho.setIdProximoEncaminhamento( null );
					new EncaminhamentoNegocio( conexao, caminho ).altera();
				}
			}
			for( JSONObject caminhoAntigo : caminhos ) new EncaminhamentoNegocio( conexao,
				EncaminhamentoLocalizador.buscaEncaminhamento( conexao, UUID.fromString( caminhoAntigo.getString( "id" ) ) ) ).exclui();
		}

		for( String idAntigo : etapasAnteriores.keySet() ) {
			if( mantidas.contains( idAntigo ) ) continue;
			UUID id = UUID.fromString( idAntigo );
			for( UUID destinatario : selecionarUuids( conexao, "select ID_ETAPA_DESTINATARIO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?", id ) ) {
				new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, destinatario ) ).exclui();
			}
			new ProtocoloEtapaNegocio( conexao, ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, id ) ).exclui();
		}

		for( JSONObject dados : etapas ) {
			String idCliente = dados.getString( "id" );
			boolean existente = etapasAnteriores.containsKey( idCliente );
			if( existente && mesmaEtapa( etapasAnteriores.get( idCliente ), dados, saidas.containsKey( idCliente ) ) ) {
				ids.put( idCliente, UUID.fromString( idCliente ) );
				continue;
			}
			ProtocoloEtapa etapa = existente ? ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, UUID.fromString( idCliente ) ) : new ProtocoloEtapa();
			if( !existente ) etapa.setIdProtocoloVersao( idVersao );
			preencherEtapa( etapa, dados, saidas.containsKey( idCliente ) );
			if( existente ) new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			else new ProtocoloEtapaNegocio( conexao, etapa ).insere();
			ids.put( idCliente, etapa.getIdProtocoloEtapa() );
		}

		for( JSONObject dados : etapas ) {
			String origem = dados.getString( "id" );
			if( etapasAnteriores.containsKey( origem ) ) continue;
			JSONArray destinatarios = dados.optJSONArray( "destinatarios" );
			if( destinatarios != null ) for( int i = 0; i < destinatarios.length(); i++ ) inserirDestinatario( conexao,
				ids.get( origem ), destinatarios.getJSONObject( i ), ids );
		}

		for( JSONObject dados : etapas ) {
			String origem = dados.getString( "id" );
			if( !alteradas.contains( origem ) ) continue;
			List<JSONObject> destinos = saidas.getOrDefault( origem, List.of() );
			UUID proximo = null;
			for( int i = destinos.size() - 1; i >= 0; i-- ) {
				JSONObject ligacao = destinos.get( i );
				Encaminhamento caminho = new Encaminhamento();
				caminho.setIdEncaminhamento( UUID.randomUUID() );
				caminho.setIdProtocoloVersao( idVersao );
				caminho.setTpEncaminhamento( ligacao.optString( "tipo", "E" ) );
				caminho.setTxTeste( vazioParaNulo( ligacao.optString( "teste" ) ) );
				caminho.setDsRotulo( vazioParaNulo( ligacao.optString( "rotulo" ) ) );
				if( "T".equals( caminho.getTpEncaminhamento() ) && temValor( ligacao, "x" ) && temValor( ligacao, "y" ) ) {
					caminho.setNrPosicaoX( ligacao.getInt( "x" ) );
					caminho.setNrPosicaoY( ligacao.getInt( "y" ) );
				}
				caminho.setIdProximaEtapa( temValor( ligacao, "destino" ) ? ids.get( ligacao.getString( "destino" ) ) : null );
				caminho.setIdProximoEncaminhamento( proximo );
				new EncaminhamentoNegocio( conexao, caminho ).insere();
				ligacao.put( "id", caminho.getIdEncaminhamento().toString() );
				proximo = caminho.getIdEncaminhamento();
			}
			if( proximo != null ) {
				ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, ids.get( origem ) );
				etapa.setIdEncaminhamento( proximo );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			}
		}
	}

	private boolean mesmasLigacoes( List<JSONObject> anteriores, List<JSONObject> atuais ) {

		if( anteriores.size() != atuais.size() ) return false;
		for( int i = 0; i < anteriores.size(); i++ ) {
			JSONObject antiga = anteriores.get( i );
			JSONObject atual = atuais.get( i );
			for( String chave : List.of( "id", "origem", "destino", "tipo", "teste", "rotulo", "x", "y" ) ) {
				if( !valorComparavel( antiga, chave ).equals( valorComparavel( atual, chave ) ) ) return false;
			}
		}
		return true;
	}

	private boolean mesmaEtapa( JSONObject antiga, JSONObject atual, boolean temSaida ) {

		for( String chave : List.of( "tipoBloco", "formularioId", "titulo", "descricao", "x", "y", "scriptInicializacao",
			"scriptFinalizacao", "prazo", "unidadePrazo", "largura", "altura", "fimX", "fimY" ) ) {
			if( !valorComparavel( antiga, chave ).equals( valorComparavel( atual, chave ) ) ) return false;
		}
		if( atual.has( "ladoEntrada" ) && !valorComparavel( antiga, "ladoEntrada" ).equals( valorComparavel( atual, "ladoEntrada" ) ) ) return false;
		if( atual.has( "codigo" ) && !valorComparavel( antiga, "codigo" ).equals( valorComparavel( atual, "codigo" ) ) ) return false;
		if( atual.has( "ladoSaida" ) && !valorComparavel( antiga, "ladoSaida" ).equals( valorComparavel( atual, "ladoSaida" ) ) ) return false;
		if( !valorComparavel( antiga, "resultadoPadrao" ).equals( temSaida ? "" : valorComparavel( atual, "resultadoPadrao" ) ) ) return false;
		JSONArray documentosAntigos = antiga.optJSONArray( "documentos" );
		JSONArray documentosAtuais = atual.optJSONArray( "documentos" );
		return Objects.equals( documentosAntigos == null ? "[]" : documentosAntigos.toString(), documentosAtuais == null ? "[]" : documentosAtuais.toString() );
	}

	private String valorComparavel( JSONObject dados, String chave ) {

		Object valor = dados.opt( chave );
		return valor == null || JSONObject.NULL.equals( valor ) ? "" : valor.toString();
	}

	private void preencherEtapa( ProtocoloEtapa etapa, JSONObject dados, boolean temSaida ) throws Exception {

		String bloco = dados.optString( "tipoBloco", "E" );
		etapa.setTpBloco( bloco );
		etapa.setIdFormulario( "E".equals( bloco ) ? uuidObrigatorio( dados, "formularioId" ) : null );
		if( "E".equals( bloco ) && ( dados.has( "ladoEntrada" ) || dados.has( "ladoSaida" ) ) ) {
			String entrada = dados.has( "ladoEntrada" ) ? canto( dados, "ladoEntrada" ) : etapa.getTpLadoEntrada() == null ? "C" : etapa.getTpLadoEntrada();
			String saida = dados.has( "ladoSaida" ) ? canto( dados, "ladoSaida" ) : etapa.getTpLadoSaida() == null ? "B" : etapa.getTpLadoSaida();
			if( entrada.equals( saida ) ) throw invalido( "Entrada e saída da etapa precisam estar em lados diferentes." );
			etapa.setTpLadoEntrada( entrada );
			etapa.setTpLadoSaida( saida );
		}
		String resultado = dados.isNull( "resultadoPadrao" ) ? "" : dados.optString( "resultadoPadrao", "" );
		etapa.setTpResultadoPadrao( "J".equals( bloco ) || temSaida || resultado.isBlank() ? null : resultado );
		int prazo = dados.optInt( "prazo", 0 );
		etapa.setNrPrazo( prazo > 0 ? prazo : null );
		etapa.setTpUnidadePrazo( prazo > 0 ? dados.optString( "unidadePrazo" ) : null );
		etapa.setDsTitulo( dados.getString( "titulo" ).strip() );
		if( dados.has( "codigo" ) ) etapa.setCdEtapa( codigoEtapaInformado( dados.getString( "codigo" ) ) );
		etapa.setDsObservacoes( vazioParaNulo( dados.optString( "descricao" ) ) );
		etapa.setNrPosicaoX( dados.optInt( "x" ) );
		etapa.setNrPosicaoY( dados.optInt( "y" ) );
		etapa.setVlLargura( "E".equals( bloco ) && temValor( dados, "largura" ) ? dados.getInt( "largura" ) : null );
		etapa.setVlAltura( "E".equals( bloco ) && temValor( dados, "altura" ) ? dados.getInt( "altura" ) : null );
		etapa.setNrPosicaoFimX( "E".equals( bloco ) && !temSaida && temValor( dados, "fimX" ) ? dados.getInt( "fimX" ) : null );
		etapa.setNrPosicaoFimY( "E".equals( bloco ) && !temSaida && temValor( dados, "fimY" ) ? dados.getInt( "fimY" ) : null );
		etapa.setTxScriptInicializacao( vazioParaNulo( dados.optString( "scriptInicializacao" ) ) );
		etapa.setTxScriptFinalizacao( vazioParaNulo( dados.optString( "scriptFinalizacao" ) ) );
		JSONArray documentos = dados.optJSONArray( "documentos" );
		etapa.setJsGeracaoDocumentos( documentos == null || documentos.length() == 0 ? null : new JSONObject().put( "aoFinalizar", documentos ).toString() );
	}

	private JSONArray camposDirecionamento( Conexao conexao, UUID idVersao, UUID idEtapa ) throws Exception {

		JSONArray campos = new JSONArray();
		String sql = "select distinct v.ID_VARIAVEL, coalesce(fv.DS_NOME_ALTERNATIVO, vv.DS_NOME), v.TP_DADO, vv.JS_DEFINICAO "
			+ "from Processos.PROTOCOLOS_ETAPAS anterior "
			+ "join Processos.FORMULARIO_VARIAVEIS fv on fv.ID_FORMULARIO = anterior.ID_FORMULARIO "
			+ "join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = fv.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VERSAO_VARIAVEIS pv on pv.ID_PROTOCOLO_VERSAO = ? and pv.ID_VARIAVEL = v.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "where anterior.ID_PROTOCOLO_ETAPA = any(Processos.etapas_sempre_antes(?, ?)) "
			+ "and fv.TP_ACESSO = 'E' and fv.SN_OBRIGATORIA and fv.JS_CONDICAO is null order by 2";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idVersao );
			consulta.setObject( 3, idEtapa );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					JSONObject campo = new JSONObject().put( "idVariavel", linhas.getString( 1 ) ).put( "nome", linhas.getString( 2 ) ).put( "tipo", linhas.getString( 3 ) );
					String definicao = linhas.getString( 4 );
					if( definicao != null ) {
						JSONArray opcoes = new JSONObject( definicao ).optJSONArray( "opcoes" );
						if( opcoes != null ) campo.put( "opcoes", opcoes );
					}
					campos.put( campo );
				}
			}
		}
		return campos;
	}

	private void inserirDestinatario( Conexao conexao, UUID idEtapa, JSONObject dados, Map<String, UUID> ids ) throws Exception {

		ProtocoloEtapaDestinatario destinatario = new ProtocoloEtapaDestinatario();
		destinatario.setIdProtocoloEtapa( idEtapa );
		String referencia = dados.optString( "tpReferencia", "F" );
		String papel = dados.optString( "tpPapel", "R" );
		if( !Set.of( "F", "O", "I", "E" ).contains( referencia ) || !Set.of( "R", "S" ).contains( papel ) ) throw invalido( "Regra de destinatário inválida." );
		destinatario.setTpReferencia( referencia );
		destinatario.setTpPapel( papel );
		JSONObject condicao = dados.optJSONObject( "condicao" );
		if( dados.has( "condicao" ) && !dados.isNull( "condicao" ) && condicao == null ) throw invalido( "A condição do destinatário precisa ser um objeto JSON." );
		if( condicao != null ) {
			String sql = "select Processos.erro_condicao(e.ID_PROTOCOLO_VERSAO, null, ?::jsonb) from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_ETAPA = ?";
			try ( PreparedStatement validacao = conexao.getConnection().prepareStatement( sql ) ) {
				validacao.setString( 1, condicao.toString() );
				validacao.setObject( 2, idEtapa );
				try ( ResultSet linha = validacao.executeQuery() ) {
					if( linha.next() && linha.getString( 1 ) != null ) throw invalido( linha.getString( 1 ) );
				}
			}
		}
		destinatario.setJsCondicao( condicao == null ? null : condicao.toString() );
		if( "E".equals( referencia ) ) {
			UUID referenciaEtapa = ids.get( dados.optString( "idEtapaReferencia" ) );
			if( referenciaEtapa == null ) throw invalido( "A etapa de referência não pertence ao fluxo." );
			destinatario.setIdEtapaReferencia( referenciaEtapa );
		}
		if( temValor( dados, "idUsuarioSistema" ) ) destinatario.setIdUsuarioSistema( uuid( dados.getString( "idUsuarioSistema" ) ) );
		if( temValor( dados, "idGrupo" ) ) {
			try { destinatario.setIdGrupo( Integer.parseInt( dados.get( "idGrupo" ).toString() ) ); }
			catch ( NumberFormatException e ) { throw invalido( "Grupo inválido na regra de destinatários." ); }
		}
		if( temValor( dados, "cdTagGrupo" ) ) destinatario.setCdTagGrupo( dados.getString( "cdTagGrupo" ) );
		if( temValor( dados, "cdTagUsuario" ) ) destinatario.setCdTagUsuario( dados.getString( "cdTagUsuario" ) );
		if( temValor( dados, "cdTagVinculo" ) ) destinatario.setCdTagVinculo( dados.getString( "cdTagVinculo" ) );
		if( "F".equals( referencia ) && destinatario.getIdUsuarioSistema() == null && destinatario.getIdGrupo() == null && destinatario.getCdTagGrupo() == null && destinatario.getCdTagUsuario() == null && destinatario.getCdTagVinculo() == null ) throw invalido( "Destinatário vazio." );
		if( destinatario.getIdUsuarioSistema() != null && !existeAtivo( conexao, "select 1 from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null", destinatario.getIdUsuarioSistema() ) ) throw invalido( "Usuário inativo na regra de destinatários." );
		if( destinatario.getIdGrupo() != null && !existeAtivo( conexao, "select 1 from Cadastro.GRUPOS where ID_GRUPO = ? and SN_ATIVO = true", destinatario.getIdGrupo() ) ) throw invalido( "Grupo inativo na regra de destinatários." );
		new ProtocoloEtapaDestinatarioNegocio( conexao, destinatario ).insere();
	}

	private boolean existeAtivo( Conexao conexao, String sql, Object id ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, id );
			try ( ResultSet linhas = consulta.executeQuery() ) { return linhas.next(); }
		}
	}

	private boolean existeAtivo( Conexao conexao, String sql, Object primeiro, Object segundo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, primeiro );
			consulta.setObject( 2, segundo );
			try ( ResultSet linhas = consulta.executeQuery() ) { return linhas.next(); }
		}
	}

	private ProtocoloEtapa exigirEtapa( Conexao conexao, UUID idVersao, UUID idEtapa, String tipo ) throws Exception {

		ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, idEtapa );
		if( etapa == null || !idVersao.equals( etapa.getIdProtocoloVersao() ) || tipo != null && !tipo.equals( etapa.getTpBloco() ) ) throw invalido( "Etapa não pertence ao rascunho." );
		return etapa;
	}

	private String canto( JSONObject dados, String chave ) throws ArgousFormsApiException {

		String valor = dados.optString( chave, "" ).strip();
		if( !Set.of( "C", "D", "B", "E" ).contains( valor ) ) throw invalido( "Canto inválido." );
		return valor;
	}

	private Encaminhamento exigirDecisaoSolta( Conexao conexao, UUID idVersao, UUID idDecisao ) throws Exception {

		Encaminhamento decisao = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, idDecisao );
		if( decisao == null || !idVersao.equals( decisao.getIdProtocoloVersao() ) || !"T".equals( decisao.getTpEncaminhamento() ) ) throw invalido( "Decisão solta não pertence ao rascunho." );
		String sql = "select 1 from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? and ID_ENCAMINHAMENTO = ? "
			+ "union all select 1 from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ? and ID_PROXIMO_ENCAMINHAMENTO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idDecisao );
			consulta.setObject( 3, idVersao );
			consulta.setObject( 4, idDecisao );
			try ( ResultSet linhas = consulta.executeQuery() ) { if( linhas.next() ) throw invalido( "A decisão já pertence ao fluxo." ); }
		}
		return decisao;
	}

	private void tocarVersao( Conexao conexao, UUID idVersao ) throws Exception {

		try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLO_VERSOES set DT_ALTERACAO = ? where ID_PROTOCOLO_VERSAO = ? and NR_VERSAO = -1 and TP_SITUACAO = 'R'" ) ) {
			alteracao.setTimestamp( 1, Timestamp.from( Instant.now() ) );
			alteracao.setObject( 2, idVersao );
			if( alteracao.executeUpdate() != 1 ) throw invalido( "Rascunho indisponível." );
		}
	}

	private String codigoEtapa( Conexao conexao, UUID idEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw invalido( "Etapa recém-criada não foi encontrada." );
				return linha.getString( 1 );
			}
		}
	}

	private String codigoEtapaInformado( String codigo ) throws ArgousFormsApiException {

		if( codigo == null || !codigo.matches( "[a-z][a-z0-9_]{0,39}" ) ) throw invalido( "O código da etapa deve começar com letra minúscula e conter apenas letras minúsculas, dígitos e _." );
		return codigo;
	}

	private UUID exigirRascunho( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		return exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
	}

	private UUID exigirRascunho( Conexao conexao, UUID idUsuario, UUID idProtocolo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES v join Processos.PROTOCOLOS p on p.ID_PROTOCOLO = v.ID_PROTOCOLO where p.ID_PROTOCOLO = ? and p.ID_USUARIO_CRIADOR = ? and v.NR_VERSAO = -1 and v.ID_USUARIO_RESPONSAVEL = ?" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setObject( 2, idUsuario );
			consulta.setObject( 3, idUsuario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				if( !linhas.next() ) throw new ArgousFormsApiException( 404, "RASCUNHO_NAO_ENCONTRADO", "Rascunho não encontrado ou indisponível para edição." );
				return (UUID) linhas.getObject( 1 );
			}
		}
	}

	private Set<UUID> selecionarUuids( Conexao conexao, String sql, UUID parametro ) throws Exception {

		Set<UUID> valores = new HashSet<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, parametro );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) valores.add( (UUID) linhas.getObject( 1 ) ); }
		}
		return valores;
	}

	private UUID uuidObrigatorio( JSONObject dados, String chave ) throws ArgousFormsApiException { return uuid( dados.optString( chave ) ); }

	private UUID uuid( String valor ) throws ArgousFormsApiException {

		try { return UUID.fromString( valor ); }
		catch ( RuntimeException e ) { throw invalido( "Identificador inválido no fluxo." ); }
	}

	private UUID uuidOuNovo( String valor ) {

		try { return UUID.fromString( valor ); }
		catch ( IllegalArgumentException e ) { return UUID.randomUUID(); }
	}

	private String vazioParaNulo( String valor ) { return valor == null || valor.isBlank() ? null : valor; }

	private boolean temValor( JSONObject dados, String chave ) { return dados.has( chave ) && !dados.isNull( chave ) && !dados.optString( chave, "" ).isBlank(); }

	private ArgousFormsApiException invalido( String mensagem ) { return new ArgousFormsApiException( 400, "FLUXO_INVALIDO", mensagem ); }

	private void exigirCriador( AutenticacaoLocalService.Usuario usuario ) throws ArgousFormsApiException {

		if( !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode criar Protocolos." );
		}
	}
}
