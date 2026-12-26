package br.com.argousForms.protocolos;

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

@WebServlet( name = "ModeloPreviaServlet", urlPatterns = "/modelo-previa" )
public final class ModeloPreviaServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( ModeloPreviaServlet.class.getName() );
	private final AutenticacaoLocalService autenticacao = new AutenticacaoLocalService();
	private final ProtocolosService protocolos = new ProtocolosService();

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		response.setHeader( "Cache-Control", "no-store" );
		response.setHeader( "X-Content-Type-Options", "nosniff" );
		response.setHeader( "Content-Security-Policy", "default-src 'none'; sandbox" );
		try {
			byte[] entrada = request.getInputStream().readNBytes( 1_000_001 );
			if( entrada.length > 1_000_000 ) throw new ArgousFormsApiException( 413, "PEDIDO_EXTENSO", "A prévia recebeu dados demais." );
			JSONObject dados = new JSONObject( new String( entrada, StandardCharsets.UTF_8 ) );
			UUID idProtocolo = UUID.fromString( dados.getString( "idProtocolo" ) );
			UUID idModelo = UUID.fromString( dados.getString( "idModelo" ) );
			AutenticacaoLocalService.Usuario usuario = autenticacao.consultar( tokenSessao( request ) );
			byte[] pdf = protocolos.previsualizarModelo( usuario, getServletContext(), idProtocolo, idModelo, dados.optJSONObject( "exemplos" ) );
			response.setContentType( "application/pdf" );
			response.setHeader( "Content-Disposition", "inline; filename=previa.pdf" );
			response.setContentLength( pdf.length );
			response.getOutputStream().write( pdf );
		} catch ( ArgousFormsApiException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( IllegalArgumentException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 400, "PEDIDO_INVALIDO", "Informe Protocolo e modelo válidos." );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao gerar prévia do modelo", e );
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 500, "PREVIA_INDISPONIVEL", "Não foi possível gerar a prévia do modelo." );
		}
	}

	private String tokenSessao( HttpServletRequest request ) {

		Cookie[] cookies = request.getCookies();
		if( cookies == null ) return null;
		for( Cookie cookie : cookies ) if( "AF_SESSAO".equals( cookie.getName() ) ) return cookie.getValue();
		return null;
	}
}
