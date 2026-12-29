package br.com.argousForms.processos;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HexFormat;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.api.ArgousFormsJson;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.MongoArmazenamento;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;

@WebServlet( name = "VerificacaoPublicaServlet", urlPatterns = "/verificacao-publica" )
@MultipartConfig( maxFileSize = 33554432, maxRequestSize = 34000000 )
public final class VerificacaoPublicaServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( VerificacaoPublicaServlet.class.getName() );
	private record Documento( UUID idProcesso, UUID idArquivoVersao, String titulo, String numero, String hash ) {}

	@Override
	protected void doGet( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		cabecalhos( response );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			Documento documento = documento( conexao, codigo( request ) );
			if( "baixar".equals( request.getParameter( "modo" ) ) ) {
				AutenticacaoLocalService.Usuario usuario = usuario( request );
				if( !gestor( conexao, documento.idProcesso(), usuario.idUsuario() ) ) {
					throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Somente gestores deste Protocolo podem baixar o documento pela verificação pública." );
				}
				response.setContentType( "application/pdf" );
				response.setHeader( "Content-Disposition", "attachment; filename=Documento-verificado.pdf" );
				try ( MongoArmazenamento mongo = new MongoArmazenamento( getServletContext() ) ) {
					mongo.baixar( documento.idArquivoVersao(), response.getOutputStream() );
				}
				return;
			}
			JSONObject dados = new JSONObject().put( "titulo", documento.titulo() ).put( "numero", documento.numero() )
				.put( "assinaturas", assinaturas( conexao, documento.idProcesso(), codigo( request ) ) )
				.put( "avisoCopia", "A comparação só confere o arquivo original; cópias escaneadas ou salvas novamente podem ser diferentes." );
			ArgousFormsJson.enviarSucesso( response, 200, dados );
		} catch ( ArgousFormsApiException e ) {
			ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha na verificação pública", e );
			ArgousFormsJson.enviarErro( response, 500, "ERRO_INTERNO", "Não foi possível consultar a verificação." );
		}
	}

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		cabecalhos( response );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			Documento documento = documento( conexao, codigo( request ) );
			Part arquivo = request.getPart( "arquivo" );
			if( arquivo == null || arquivo.getSize() == 0 ) throw new ArgousFormsApiException( 400, "ARQUIVO_AUSENTE", "Anexe o PDF original para comparar." );
			MessageDigest resumo = MessageDigest.getInstance( "SHA-256" );
			try ( InputStream entrada = new DigestInputStream( arquivo.getInputStream(), resumo ) ) {
				entrada.transferTo( java.io.OutputStream.nullOutputStream() );
			}
			boolean identico = MessageDigest.isEqual( HexFormat.of().parseHex( documento.hash() ), resumo.digest() );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "resultado", identico ? "IDENTICO" : "DIFERENTE" )
				.put( "mensagem", identico ? "Arquivo idêntico ao documento final guardado." : "Arquivo diferente do documento final guardado." ) );
		} catch ( ArgousFormsApiException e ) {
			ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao comparar arquivo na verificação pública", e );
			ArgousFormsJson.enviarErro( response, 500, "ERRO_INTERNO", "Não foi possível comparar o arquivo." );
		}
	}

	private Documento documento( Conexao conexao, String codigo ) throws Exception {

		String sql = "select d.ID_PROCESSO, d.ID_ARQUIVO_VERSAO, m.DS_TITULO, p.CD_NUMERO, av.CD_HASH_SHA256 "
			+ "from Processos.PROCESSO_DOCUMENTO d join Processos.PROCESSOS p on p.ID_PROCESSO = d.ID_PROCESSO "
			+ "join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Processos.PROTOCOLO_DOCUMENTOS m on m.ID_PROTOCOLO_DOCUMENTO = v.ID_PROTOCOLO_DOCUMENTO "
			+ "join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = d.ID_ARQUIVO_VERSAO "
			+ "where d.CD_VERIFICACAO = ? and d.DT_PUBLICACAO is not null and d.DT_INVALIDACAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setString( 1, codigo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "VERIFICACAO_NAO_ENCONTRADA", "Documento não encontrado ou invalidado." );
				return new Documento( linha.getObject( 1, UUID.class ), linha.getObject( 2, UUID.class ), linha.getString( 3 ), linha.getString( 4 ), linha.getString( 5 ) );
			}
		}
	}

	private JSONArray assinaturas( Conexao conexao, UUID idProcesso, String codigo ) throws Exception {

		JSONArray itens = new JSONArray();
		String sql = "select a.DS_ROTULO, pa.DS_NOME_ASSINANTE, pa.DT_ASSINATURA, pa.TP_NIVEL, pa.TP_SITUACAO_CARIMBO, "
			+ "pa.DT_CONFIRMACAO_CARIMBO, ident.CD_IDENTIFICACAO "
			+ "from Processos.PROCESSO_DOCUMENTO d join Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a "
			+ "on a.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Processos.PROCESSO_ASSINATURAS pa on pa.ID_PROCESSO = d.ID_PROCESSO and pa.ID_ASSINATURA = a.ID_ASSINATURA and pa.DT_INVALIDACAO is null "
			+ "left join Cadastro.PESSOA_IDENTIFICACOES ident on ident.ID_PESSOA = pa.ID_PESSOA and ident.ID_TIPO_IDENTIFICACAO "
			+ "in (select ID_TIPO_IDENTIFICACAO from Cadastro.TIPOS_IDENTIFICACAO where CD_TIPO = 'CPF') "
			+ "where d.CD_VERIFICACAO = ? and d.ID_PROCESSO = ? order by a.NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setString( 1, codigo );
			consulta.setObject( 2, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					String cpf = linha.getString( "CD_IDENTIFICACAO" );
					String digitos = cpf == null ? "" : cpf.replaceAll( "\\D", "" );
					String mascarado = digitos.length() == 11 ? "***." + digitos.substring( 3, 6 ) + "." + digitos.substring( 6, 9 ) + "-**" : "***.***.***-**";
					itens.put( new JSONObject().put( "rotulo", linha.getString( "DS_ROTULO" ) ).put( "nome", linha.getString( "DS_NOME_ASSINANTE" ) )
						.put( "cpf", mascarado ).put( "data", linha.getTimestamp( "DT_ASSINATURA" ).toInstant().toString() )
						.put( "nivel", linha.getString( "TP_NIVEL" ) ).put( "carimbo", linha.getString( "TP_SITUACAO_CARIMBO" ) == null ? JSONObject.NULL : linha.getString( "TP_SITUACAO_CARIMBO" ) )
						.put( "confirmacaoCarimbo", linha.getTimestamp( "DT_CONFIRMACAO_CARIMBO" ) == null ? JSONObject.NULL : linha.getTimestamp( "DT_CONFIRMACAO_CARIMBO" ).toInstant().toString() ) );
				}
			}
		}
		return itens;
	}

	private boolean gestor( Conexao conexao, UUID idProcesso, UUID idUsuario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_VERSAO from Processos.PROCESSOS where ID_PROCESSO = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				return linha.next() && new ProcessosService().elegivelGestor( conexao, linha.getObject( 1, UUID.class ), idUsuario );
			}
		}
	}

	private AutenticacaoLocalService.Usuario usuario( HttpServletRequest request ) throws Exception {

		Cookie[] cookies = request.getCookies();
		if( cookies != null ) {
			for( Cookie cookie : cookies ) if( "AF_SESSAO".equals( cookie.getName() ) ) return new AutenticacaoLocalService().consultar( cookie.getValue() );
		}
		throw new ArgousFormsApiException( 401, "SESSAO_OBRIGATORIA", "Entre no ArgousForms para baixar o documento." );
	}

	private String codigo( HttpServletRequest request ) throws ArgousFormsApiException {

		String codigo = request.getParameter( "codigo" );
		if( codigo == null || !codigo.matches( "[0-9a-f]{32}" ) ) throw new ArgousFormsApiException( 400, "CODIGO_INVALIDO", "Informe o código de verificação." );
		return codigo;
	}

	private void cabecalhos( HttpServletResponse response ) {

		response.setHeader( "Cache-Control", "no-store" );
		response.setHeader( "X-Content-Type-Options", "nosniff" );
		response.setHeader( "Content-Security-Policy", "default-src 'none'" );
		response.setHeader( "Cross-Origin-Resource-Policy", "same-origin" );
	}
}
