package br.com.argousForms.processos;

import java.io.IOException;
import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.api.ArgousFormsJson;

@WebServlet( name = "FonteAssinaturaServlet", urlPatterns = "/fonte-assinatura" )
public final class FonteAssinaturaServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( FonteAssinaturaServlet.class.getName() );

	@Override
	protected void doGet( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		response.setHeader( "X-Content-Type-Options", "nosniff" );
		try ( InputStream arquivo = FontesAssinatura.abrir( request.getParameter( "codigo" ) ) ) {
			response.setContentType( "font/ttf" );
			response.setHeader( "Cache-Control", "public, max-age=31536000, immutable" );
			arquivo.transferTo( response.getOutputStream() );
		} catch ( ArgousFormsApiException e ) {
			ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao servir fonte de assinatura", e );
			ArgousFormsJson.enviarErro( response, 500, "FONTE_INDISPONIVEL", "Não foi possível carregar a fonte de assinatura." );
		}
	}
}
