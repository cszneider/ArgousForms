package br.com.argousForms.processos;

import java.util.Collection;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.protocolos.OpcoesVariavel;

/** Aplica a regra de conteúdo de um espaço ao valor bruto do dado. */
public final class ConteudoEspacoDocumento {

	private ConteudoEspacoDocumento() {}

	public static String apresentar( String texto, Object valorBruto, JSONObject apresentacao ) {

		JSONObject regra = apresentacao == null ? null : apresentacao.optJSONObject( "conteudo" );
		if( regra == null ) return texto == null ? "" : texto;
		String esperado = regra.optString( "valor", "" );
		String operador = regra.optString( "operador", "" );
		boolean corresponde = valorBruto instanceof Collection<?> codigos ? codigos.contains( esperado )
			: valorBruto != null && esperado.equals( valorBruto.toString() );
		if( valorBruto == null || valorBruto instanceof Collection<?> codigos && codigos.isEmpty() ) return "";
		return ( "N".equals( operador ) ? !corresponde : corresponde ) ? regra.optString( "simbolo", "X" ) : "";
	}

	public static void validar( JSONObject apresentacao, String tipoDado, JSONObject definicao ) throws ArgousFormsApiException {

		if( apresentacao == null || !apresentacao.has( "conteudo" ) ) return;
		JSONObject regra = apresentacao.optJSONObject( "conteudo" );
		if( regra == null || !"marca".equals( regra.optString( "tipo" ) ) || !"X".equals( regra.optString( "simbolo" ) ) ) throw invalida();
		String operador = regra.optString( "operador", "" );
		String codigo = regra.optString( "valor", "" );
		if( "B".equals( tipoDado ) && Set.of( "E", "N" ).contains( operador ) && Set.of( "S", "N" ).contains( codigo ) ) return;
		if( "O".equals( tipoDado ) && Set.of( "E", "N" ).contains( operador ) && existe( definicao, codigo ) ) return;
		if( "C".equals( tipoDado ) && "C".equals( operador ) && existe( definicao, codigo ) ) return;
		throw invalida();
	}

	private static boolean existe( JSONObject definicao, String codigo ) {

		JSONArray opcoes = OpcoesVariavel.lista( definicao );
		for( int i = 0; i < opcoes.length(); i++ ) {
			JSONObject opcao = opcoes.optJSONObject( i );
			if( opcao != null && codigo.equals( opcao.optString( "codigo" ) ) ) return true;
		}
		return false;
	}

	private static ArgousFormsApiException invalida() {
		return new ArgousFormsApiException( 400, "CONTEUDO_PDF_INVALIDO", "A regra de marcação não combina com o tipo ou as opções da variável." );
	}
}
