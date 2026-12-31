package br.com.argousForms.processos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.json.JSONException;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.api.ArgousFormsJson;
import br.com.argousForms.auth.AutenticacaoLocalService;

public final class ProcessoRelatorioServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final Logger LOG = Logger.getLogger( ProcessoRelatorioServlet.class.getName() );
	private final AutenticacaoLocalService autenticacao = new AutenticacaoLocalService();
	private final RelatorioProcessoService relatorios = new RelatorioProcessoService();

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		response.setHeader( "Cache-Control", "no-store" );
		response.setHeader( "X-Content-Type-Options", "nosniff" );
		try {
			AutenticacaoLocalService.Usuario usuario = autenticacao.consultar( tokenSessao( request ) );
			byte[] entrada = request.getInputStream().readNBytes( 4097 );
			if( entrada.length > 4096 ) throw new ArgousFormsApiException( 413, "PEDIDO_EXTENSO", "Pedido de relatório muito grande." );
			JSONObject dados = new JSONObject( new String( entrada, StandardCharsets.UTF_8 ) );
			UUID idProcesso = UUID.fromString( dados.getString( "idProcesso" ) );
			RelatorioProcessoService.Relatorio relatorio = relatorios.gerar( usuario, idProcesso );
			String numero = relatorio.numero().replaceAll( "[^a-zA-Z0-9._-]", "-" );
			response.setContentType( "application/pdf" );
			response.setHeader( "Content-Disposition", "attachment; filename=\"relatorio-" + numero + ".pdf\"" );
			response.setContentLength( relatorio.pdf().length );
			response.getOutputStream().write( relatorio.pdf() );
		} catch ( ArgousFormsApiException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( IllegalArgumentException | JSONException e ) {
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 400, "PEDIDO_INVALIDO", "Informe um Processo válido." );
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao gerar relatório do Processo", e );
			if( !response.isCommitted() ) ArgousFormsJson.enviarErro( response, 500, "RELATORIO_INDISPONIVEL", "Não foi possível gerar o relatório." );
		}
	}

	private String tokenSessao( HttpServletRequest request ) {

		Cookie[] cookies = request.getCookies();
		if( cookies == null ) return null;
		for( Cookie cookie : cookies ) if( "AF_SESSAO".equals( cookie.getName() ) ) return cookie.getValue();
		return null;
	}
}
