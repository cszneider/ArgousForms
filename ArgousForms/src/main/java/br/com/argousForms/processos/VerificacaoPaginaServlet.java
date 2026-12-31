package br.com.argousForms.processos;

import java.io.IOException;
import java.io.InputStream;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Entrega a página pública mantendo o código de verificação na URL. */
public final class VerificacaoPaginaServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;

	@Override
	protected void doGet( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		try ( InputStream pagina = getServletContext().getResourceAsStream( "/verificar/index.html" ) ) {
			if( pagina == null ) {
				response.sendError( HttpServletResponse.SC_SERVICE_UNAVAILABLE );
				return;
			}

			response.setContentType( "text/html;charset=UTF-8" );
			response.setHeader( "Cache-Control", "no-cache" );
			pagina.transferTo( response.getOutputStream() );
		}
	}
}
