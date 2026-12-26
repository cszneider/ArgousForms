package br.com.argousForms.processos;

import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/** Avalia a condição declarativa de visibilidade com os valores atuais do processo. */
public final class CondicaoCampoFormulario {

	private CondicaoCampoFormulario() {}

	public static boolean visivel( JSONObject condicao, Map<String, Object> valores, Map<String, String> tipos ) {

		if( condicao == null ) return true;
		JSONArray regras = condicao.optJSONArray( "regras" );
		if( regras == null || regras.length() == 0 ) return true;
		boolean qualquer = "Q".equals( condicao.optString( "modo" ) );
		for( int i = 0; i < regras.length(); i++ ) {
			JSONObject regra = regras.optJSONObject( i );
			boolean atende = regra != null && atende( regra, valores, tipos );
			if( qualquer && atende ) return true;
			if( !qualquer && !atende ) return false;
		}
		return !qualquer;
	}

	private static boolean atende( JSONObject regra, Map<String, Object> valores, Map<String, String> tipos ) {

		String id = regra.optString( "idVariavel", "" );
		Object atual = valores.get( id );
		if( atual == null || JSONObject.NULL.equals( atual ) || "".equals( atual ) ) return false;
		String tipo = tipos.get( id );
		String esperado = regra.optString( "valor", "" );
		String operador = regra.optString( "operador", "" );
		if( "C".equals( tipo ) ) {
			if( !( atual instanceof JSONArray lista ) || !"C".equals( operador ) ) return false;
			for( int i = 0; i < lista.length(); i++ ) if( esperado.equals( lista.optString( i ) ) ) return true;
			return false;
		}
		String codigo = "B".equals( tipo ) && atual instanceof Boolean sim ? sim ? "S" : "N" : atual.toString();
		return "E".equals( operador ) ? esperado.equals( codigo ) : "N".equals( operador ) && !esperado.equals( codigo );
	}
}
