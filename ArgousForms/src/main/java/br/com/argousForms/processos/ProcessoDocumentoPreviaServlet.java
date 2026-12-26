package br.com.argousForms.processos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.api.ArgousFormsJson;
import br.com.argousForms.auth.AutenticacaoLocalService;

/** Prévia não persistida de um documento de um Processo. */
@WebServlet( name = "ProcessoDocumentoPreviaServlet", urlPatterns = "/processo-documento-previa" )
public final class ProcessoDocumentoPreviaServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( ProcessoDocumentoPreviaServlet.class.getName() );
	private final AutenticacaoLocalService autenticacao = new AutenticacaoLocalService();
	private final DocumentoPdfProcessoService documentos = new DocumentoPdfProcessoService();

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		response.setHeader( "Cache-Control", "no-store" );
		response.setHeader( "X-Content-Type-Options", "nosniff" );
		response.setHeader( "Content-Security-Policy", "default-src 'none'; sandbox" );
		try {
			byte[] entrada = request.getInputStream().readNBytes( 1_000_001 );
			if( entrada.length > 1_000_000 ) throw new ArgousFormsApiException( 413, "PEDIDO_EXTENSO", "A prévia recebeu dados demais." );
			JSONObject dados = new JSONObject( new String( entrada, StandardCharsets.UTF_8 ) );
			UUID idProcesso = UUID.fromString( dados.getString( "idProcesso" ) );
			UUID idModelo = UUID.fromString( dados.getString( "idModelo" ) );
			byte[] pdf = documentos.previsualizar( autenticacao.consultar( tokenSessao( request ) ), getServletContext(), idProcesso, idModelo );
			response.setContentType( "application/pdf" );
			response.setHeader( "Content-Disposition", "inline; filename=previa-processo.pdf" );
			response.setContentLength( pdf.length );
			response.getOutputStream().write( pdf );
		} catch ( ArgousFormsApiException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( IllegalArgumentException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 400, "PEDIDO_INVALIDO", "Informe Processo e modelo válidos." );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao gerar prévia do documento do Processo", e );
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 500, "PREVIA_INDISPONIVEL", "Não foi possível gerar a prévia." );
		}
	}

	private String tokenSessao( HttpServletRequest request ) {

		Cookie[] cookies = request.getCookies();
		if( cookies == null ) return null;
		for( Cookie cookie : cookies ) if( "AF_SESSAO".equals( cookie.getName() ) ) return cookie.getValue();
		return null;
	}
}
