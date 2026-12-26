package br.com.argousForms.processos;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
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

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.api.ArgousFormsJson;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.UploadArquivoService;

@WebServlet( name = "UploadAnexoProcessoServlet", urlPatterns = "/upload-anexo-processo" )
@MultipartConfig( fileSizeThreshold = 0, maxFileSize = 2147483647L, maxRequestSize = 2147549183L )
public final class UploadAnexoProcessoServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( UploadAnexoProcessoServlet.class.getName() );

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		Path temporario = null;
		Part parte = null;
		try {
			request.setCharacterEncoding( "UTF-8" );
			UUID idProcesso = UUID.fromString( request.getParameter( "idProcesso" ) );
			AutenticacaoLocalService.Usuario usuario = new AutenticacaoLocalService().consultar( tokenSessao( request ) );
			int limite = new UploadArquivoService().limiteBytes();
			parte = request.getPart( "arquivo" );
			if( parte == null || parte.getSubmittedFileName() == null || parte.getSize() == 0 ) throw new ArgousFormsApiException( 400, "ARQUIVO_OBRIGATORIO", "Escolha um arquivo não vazio." );
			if( parte.getSize() > limite ) throw new ArgousFormsApiException( 413, "ARQUIVO_GRANDE_DEMAIS", "O arquivo excede o limite da instituição." );
			String nome = parte.getSubmittedFileName().replace( '\\', '/' );
			nome = nome.substring( nome.lastIndexOf( '/' ) + 1 ).strip();
			if( nome.isBlank() || nome.length() > 255 ) throw new ArgousFormsApiException( 400, "NOME_INVALIDO", "Nome de arquivo inválido." );
			temporario = Files.createTempFile( "agforms-anexo-", ".bin" );
			MessageDigest digest = MessageDigest.getInstance( "SHA-256" );
			int tamanho = 0;
			try ( InputStream origem = parte.getInputStream(); OutputStream destino = Files.newOutputStream( temporario ) ) {
				byte[] bloco = new byte[ 65536 ];
				int lidos;
				while( ( lidos = origem.read( bloco ) ) != -1 ) {
					if( lidos > limite - tamanho ) throw new ArgousFormsApiException( 413, "ARQUIVO_GRANDE_DEMAIS", "O arquivo excede o limite da instituição." );
					destino.write( bloco, 0, lidos );
					digest.update( bloco, 0, lidos );
					tamanho += lidos;
				}
			}
			String tipo = parte.getContentType();
			if( !tipoValido( temporario, tipo ) ) throw new ArgousFormsApiException( 400, "ANEXO_INVALIDO", "O conteúdo não corresponde ao tipo do arquivo." );
			ArgousFormsJson.enviarSucesso( response, 201, new AnexosProcessoService().enviar( usuario, getServletContext(), idProcesso,
				temporario, nome, tipo, request.getParameter( "mensagem" ), tamanho, HexFormat.of().formatHex( digest.digest() ) ) );
		} catch ( ArgousFormsApiException e ) {
			ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( IllegalArgumentException e ) {
			ArgousFormsJson.enviarErro( response, 400, "PROCESSO_INVALIDO", "Informe um Processo válido." );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao anexar arquivo ao fórum", e );
			ArgousFormsJson.enviarErro( response, 500, "ERRO_INTERNO", "Não foi possível anexar o arquivo." );
		} finally {
			if( temporario != null ) try { Files.deleteIfExists( temporario ); } catch ( IOException e ) { LOG.log( Level.WARNING, "Falha ao limpar arquivo temporário", e ); }
			if( parte != null ) try { parte.delete(); } catch ( IOException e ) { LOG.log( Level.WARNING, "Falha ao limpar multipart", e ); }
		}
	}

	private boolean tipoValido( Path arquivo, String tipo ) throws IOException {

		if( !( "application/pdf".equals( tipo ) || "image/png".equals( tipo ) || "image/jpeg".equals( tipo ) ) ) return true;
		byte[] inicio = new byte[ 8 ];
		try ( InputStream entrada = Files.newInputStream( arquivo ) ) { if( entrada.read( inicio ) < inicio.length ) return false; }
		if( "application/pdf".equals( tipo ) ) return inicio[ 0 ] == '%' && inicio[ 1 ] == 'P' && inicio[ 2 ] == 'D' && inicio[ 3 ] == 'F' && inicio[ 4 ] == '-';
		if( "image/png".equals( tipo ) ) return ( inicio[ 0 ] & 0xff ) == 0x89 && inicio[ 1 ] == 'P' && inicio[ 2 ] == 'N' && inicio[ 3 ] == 'G';
		return ( inicio[ 0 ] & 0xff ) == 0xff && ( inicio[ 1 ] & 0xff ) == 0xd8;
	}

	private String tokenSessao( HttpServletRequest request ) {

		if( request.getCookies() == null ) return null;
		for( Cookie cookie : request.getCookies() ) if( "AF_SESSAO".equals( cookie.getName() ) ) return cookie.getValue();
		return null;
	}
}
