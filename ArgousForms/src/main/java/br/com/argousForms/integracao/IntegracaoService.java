package br.com.argousForms.integracao;

import java.net.URI;
import java.io.InputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.ServletContext;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.cadastro.IntegracaoConsultaNegocio;
import br.com.argousForms.model.persistencia.cadastro.IntegracaoConsulta;
import br.com.argousForms.model.persistencia.cadastro.IntegracaoConsultaLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

/** GET_DATA: consulta assinada e cache por Protocolo, sem executar scripts de formulário. */
public final class IntegracaoService {

	private final HttpClient cliente = HttpClient.newBuilder().connectTimeout( Duration.ofSeconds( 3 ) )
		.followRedirects( HttpClient.Redirect.NEVER ).build();

	public JSONObject listarProtocolos( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		exigirDesenvolvedor( usuario );
		JSONArray itens = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( "select distinct p.ID_PROTOCOLO, p.DS_TITULO from Processos.PROTOCOLOS p join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO = p.ID_PROTOCOLO where v.NR_VERSAO > 0 order by p.DS_TITULO" ); ResultSet linhas = consulta.executeQuery() ) {
			while( linhas.next() ) itens.put( new JSONObject().put( "id", linhas.getString( 1 ) ).put( "titulo", linhas.getString( 2 ) ) );
		}
		return new JSONObject().put( "protocolos", itens );
	}

	public JSONObject documentacao( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		exigirDesenvolvedor( usuario );
		try ( InputStream arquivo = IntegracaoService.class.getResourceAsStream( "/integracao/WEBHOOK.md" ) ) {
			if( arquivo == null ) throw new IllegalStateException( "Documentação de integração não encontrada." );
			return new JSONObject().put( "markdown", new String( arquivo.readAllBytes(), StandardCharsets.UTF_8 ) );
		}
	}

	public JSONObject testar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, String codigo, JSONObject parametros ) throws Exception {

		if( !usuario.papeis().contains( "DESENVOLVEDOR" ) ) {
			if( idProtocolo == null || !( usuario.papeis().contains( "MODELADOR" ) || usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) ) ) exigirDesenvolvedor( usuario );
			try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS p join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO = p.ID_PROTOCOLO where p.ID_PROTOCOLO = ? and p.ID_USUARIO_CRIADOR = ? and v.NR_VERSAO = -1 and v.ID_USUARIO_RESPONSAVEL = ?" ) ) {
				consulta.setObject( 1, idProtocolo );
				consulta.setObject( 2, usuario.idUsuario() );
				consulta.setObject( 3, usuario.idUsuario() );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Este rascunho não está disponível para seu usuário." );
				}
			}
		}
		return consultar( usuario, contexto, idProtocolo, null, codigo, parametros );
	}

	public JSONObject consultarDadoErp( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idProcesso, String codigo, JSONObject parametros ) throws Exception {

		return consultar( usuario, contexto, idProtocolo, idProcesso, codigo, parametros );
	}

	private JSONObject consultar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idProcesso, String codigo, JSONObject parametros ) throws Exception {

		if( codigo == null || !codigo.matches( "[A-Za-z][A-Za-z0-9_.-]{0,99}" ) || parametros == null || parametros.length() != 1 ) {
			throw new ArgousFormsApiException( 400, "INTEGRACAO_INVALIDA", "Informe o código e uma única chave da consulta." );
		}
		String nomeChave = String.valueOf( parametros.keys().next() );
		String chave = parametros.optString( nomeChave, "" ).strip();
		if( chave.isEmpty() || chave.length() > 255 ) throw new ArgousFormsApiException( 400, "CHAVE_INVALIDA", "Informe uma chave de até 255 caracteres." );

		UUID idRequisicao = UUID.randomUUID();
		String principal;
		String alternativo;
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			if( idProtocolo != null ) verificarProtocolo( conexao, idProtocolo );
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_URL_WEBHOOK, DS_URL_WEBHOOK_ALTERNATIVO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 503, "INSTITUICAO_NAO_CONFIGURADA", "A instituição ainda não está configurada." );
				principal = linha.getString( 1 );
				alternativo = linha.getString( 2 );
			}
		}
		if( principal == null || principal.isBlank() ) throw new ArgousFormsApiException( 503, "WEBHOOK_NAO_CONFIGURADO", "Configure o webhook da instituição." );
		String idCache = WebhookHmac.sha256( ( idProtocolo + "\n" + codigo + "\n" + chave ).getBytes( StandardCharsets.UTF_8 ) );
		registrarInicio( idRequisicao, usuario, idProtocolo, idProcesso, codigo );
		try {
			CacheIntegracaoService cache = new CacheIntegracaoService();
			try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
				JSONObject existente = cache.buscar( conexao, idCache );
				if( existente != null ) {
					registrarFim( idRequisicao, "C", idCache, null );
					return existente.put( "origem", "cache" ).put( "idRequisicao", idRequisicao.toString() );
				}
			}
			JSONObject resposta = consultarWebhook( principal, alternativo, idProtocolo, codigo, parametros, idRequisicao.toString() );
			Instant validade = validade( resposta );
			String gravado = null;
			if( resposta.optBoolean( "status" ) && validade != null && validade.isAfter( Instant.now() ) ) {
				try ( Conexao conexao = PoolDeConexoes.getConexao() ) { cache.guardar( conexao, idCache, idProtocolo, codigo, chave, resposta, validade ); }
				gravado = idCache;
			}
			registrarFim( idRequisicao, resposta.optBoolean( "status" ) ? "S" : "N", gravado, null );
			return resposta;
		} catch ( Exception e ) {
			try { registrarFim( idRequisicao, "E", null, e instanceof ArgousFormsApiException api ? api.getCodigoErro() : "INTEGRACAO_FALHOU" ); }
			catch ( Exception falhaLog ) { e.addSuppressed( falhaLog ); }
			throw e;
		}
	}

	public JSONObject listarCache( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo ) throws Exception {

		exigirDesenvolvedor( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			verificarProtocolo( conexao, idProtocolo );
			return new CacheIntegracaoService().listar( conexao, idProtocolo );
		}
	}

	public JSONObject invalidarCache( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, String idCache ) throws Exception {

		exigirDesenvolvedor( usuario );
		if( idCache == null || !idCache.matches( "[0-9a-f]{64}" ) ) throw new ArgousFormsApiException( 400, "CACHE_INVALIDO", "Informe uma entrada de cache válida." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			verificarProtocolo( conexao, idProtocolo );
			return new JSONObject().put( "invalidado", new CacheIntegracaoService().invalidar( conexao, idProtocolo, idCache ) );
		}
	}

	private void verificarProtocolo( Conexao conexao, UUID idProtocolo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS where ID_PROTOCOLO = ?" ) ) {
			consulta.setObject( 1, idProtocolo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo não encontrado." );
			}
		}
	}

	private void registrarInicio( UUID idRequisicao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idProcesso, String codigo ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				IntegracaoConsulta registro = new IntegracaoConsulta();
				registro.setIdRequisicao( idRequisicao );
				registro.setDtInicio( new QtData( Instant.now().toEpochMilli() ) );
				registro.setIdUsuarioOrigem( usuario.idUsuario() );
				registro.setIdProtocolo( idProtocolo );
				registro.setIdProcesso( idProcesso );
				registro.setTpOrigem( "U" );
				registro.setCdAcao( "GET_DATA" );
				registro.setCdConsulta( codigo );
				registro.setTpResultado( "P" );
				new IntegracaoConsultaNegocio( conexao, registro ).insere();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void registrarFim( UUID idRequisicao, String resultado, String idCache, String erro ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				IntegracaoConsulta registro = IntegracaoConsultaLocalizador.buscaIntegracaoConsulta( conexao, idRequisicao );
				registro.setDtFim( new QtData( Instant.now().toEpochMilli() ) );
				registro.setTpResultado( resultado );
				registro.setIdCache( idCache );
				registro.setCdErro( erro );
				new IntegracaoConsultaNegocio( conexao, registro ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private JSONObject consultarWebhook( String principal, String alternativo, UUID idProtocolo, String codigo, JSONObject parametros, String id ) throws Exception {

		try {
			try { return chamar( principal, id, idProtocolo, codigo, parametros ).put( "origem", "webhook" ); }
			catch ( IOException e ) {
				if( alternativo == null || alternativo.isBlank() ) throw e;
				return chamar( alternativo, id, idProtocolo, codigo, parametros ).put( "origem", "webhook" );
			}
		} catch ( IOException e ) {
			throw new ArgousFormsApiException( 502, "WEBHOOK_INDISPONIVEL", "O webhook não respondeu. Referência: " + id );
		} catch ( SecurityException e ) {
			throw new ArgousFormsApiException( 502, "WEBHOOK_ASSINATURA_INVALIDA", "A assinatura da resposta do webhook é inválida. Referência: " + id );
		}
	}

	private JSONObject chamar( String endereco, String id, UUID idProtocolo, String codigo, JSONObject parametros ) throws Exception {

		URI url = URI.create( endereco );
		boolean httpDesenvolvimento = "true".equalsIgnoreCase( System.getenv( "ARGOUSFORMS_WEBHOOK_HTTP_DESENVOLVIMENTO" ) );
		if( url.getHost() == null || url.getUserInfo() != null || url.getFragment() != null || !( "https".equalsIgnoreCase( url.getScheme() ) || ( httpDesenvolvimento && "http".equalsIgnoreCase( url.getScheme() ) ) ) ) {
			throw new ArgousFormsApiException( 400, "WEBHOOK_INSEGURO", "O webhook deve usar HTTPS. HTTP é permitido somente no desenvolvimento configurado." );
		}
		WebhookHmac hmac = new WebhookHmac();
		String instante = Instant.now().toString();
		JSONObject conteudo = new JSONObject().put( "acao", "GET_DATA" ).put( "idRequisicao", id )
			.put( "codigo", codigo ).put( "parametros", parametros );
		if( idProtocolo != null ) conteudo.put( "idProtocolo", idProtocolo.toString() );
		byte[] corpo = conteudo.toString().getBytes( StandardCharsets.UTF_8 );
		HttpRequest requisicao = HttpRequest.newBuilder( url ).timeout( Duration.ofSeconds( 10 ) )
			.header( "Content-Type", "application/json; charset=utf-8" ).header( "X-Argous-Request-Id", id )
			.header( "X-Argous-Timestamp", instante ).header( "X-Argous-Signature", hmac.assinar( "REQUISICAO", id, instante, corpo ) )
			.POST( HttpRequest.BodyPublishers.ofByteArray( corpo ) ).build();
		HttpResponse<InputStream> resposta = cliente.send( requisicao, HttpResponse.BodyHandlers.ofInputStream() );
		byte[] corpoResposta;
		try ( InputStream fluxo = resposta.body() ) { corpoResposta = fluxo.readNBytes( 1024 * 1024 + 1 ); }
		if( corpoResposta.length > 1024 * 1024 ) throw new ArgousFormsApiException( 502, "WEBHOOK_RESPOSTA_GRANDE", "A resposta do webhook excedeu 1 MB." );
		if( resposta.statusCode() >= 500 ) throw new IOException( "Webhook indisponível." );
		if( resposta.statusCode() != 200 ) throw new ArgousFormsApiException( 502, "WEBHOOK_FALHOU", "O webhook respondeu com HTTP " + resposta.statusCode() + "." );
		hmac.verificarResposta( id, resposta.headers().firstValue( "X-Argous-Request-Id" ).orElse( null ),
			resposta.headers().firstValue( "X-Argous-Timestamp" ).orElse( null ),
			resposta.headers().firstValue( "X-Argous-Signature" ).orElse( null ), corpoResposta );
		JSONObject dados = new JSONObject( new String( corpoResposta, StandardCharsets.UTF_8 ) );
		if( !id.equals( dados.optString( "idRequisicao" ) ) || !codigo.equals( dados.optString( "codigo" ) ) || !( dados.opt( "status" ) instanceof Boolean ) ) {
			throw new ArgousFormsApiException( 502, "WEBHOOK_RESPOSTA_INVALIDA", "O webhook devolveu uma resposta incompatível com a requisição." );
		}
		if( dados.optBoolean( "status" ) && !( dados.opt( "dados" ) instanceof JSONObject ) ) {
			throw new ArgousFormsApiException( 502, "WEBHOOK_RESPOSTA_INVALIDA", "A resposta de sucesso precisa conter dados JSON." );
		}
		return dados;
	}

	private Instant validade( JSONObject resposta ) throws ArgousFormsApiException {

		String informada = resposta.optString( "validadeCacheEm", "" );
		if( informada.isBlank() ) return null;
		try { return Instant.parse( informada ); }
		catch ( Exception e ) { throw new ArgousFormsApiException( 502, "WEBHOOK_VALIDADE_INVALIDA", "A validade do cache deve ser um instante ISO-8601." ); }
	}

	private void exigirDesenvolvedor( AutenticacaoLocalService.Usuario usuario ) throws ArgousFormsApiException {

		if( !usuario.papeis().contains( "DESENVOLVEDOR" ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "O papel DESENVOLVEDOR é necessário." );
	}
}
