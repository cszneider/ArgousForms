package br.com.argousForms.processos;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/** Avalia a condição declarativa de visibilidade com os valores atuais do processo. */
public final class CondicaoCampoFormulario {

	private CondicaoCampoFormulario() {}

	public static boolean visivel( JSONObject condicao, Map<String, Object> valores, Map<String, String> tipos ) {

		return visivel( condicao, valores, tipos, ZoneOffset.UTC );
	}

	public static boolean visivel( JSONObject condicao, Map<String, Object> valores, Map<String, String> tipos, ZoneId fuso ) {

		if( condicao == null ) return true;
		JSONArray regras = condicao.optJSONArray( "regras" );
		if( regras == null || regras.length() == 0 ) return true;
		boolean qualquer = "Q".equals( condicao.optString( "modo" ) );
		for( int i = 0; i < regras.length(); i++ ) {
			JSONObject regra = regras.optJSONObject( i );
			boolean atende = regra != null && atende( regra, valores, tipos, fuso );
			if( qualquer && atende ) return true;
			if( !qualquer && !atende ) return false;
		}
		return !qualquer;
	}

	private static boolean atende( JSONObject regra, Map<String, Object> valores, Map<String, String> tipos, ZoneId fuso ) {

		String id = regra.optString( "idVariavel", "" );
		Object atual = valores.get( id );
		if( atual == null || JSONObject.NULL.equals( atual ) || atual.toString().isBlank() ) return false;
		String tipo = tipos.get( id );
		String esperado = regra.optString( "valor", "" );
		String operador = regra.optString( "operador", "" );
		if( esperado.isBlank() ) return false;

		if( "C".equals( tipo ) ) {
			if( !( atual instanceof JSONArray lista ) || !"C".equals( operador ) ) return false;
			for( int i = 0; i < lista.length(); i++ ) if( esperado.equals( lista.optString( i ) ) ) return true;
			return false;
		}

		try {
			if( "V".equals( tipo ) ) {
				if( !( atual instanceof JSONObject valor ) || !regra.optString( "moeda" ).equals( valor.optString( "moeda" ) ) ) return false;
				Object numero = valor.opt( "valor" );
				if( numero == null || JSONObject.NULL.equals( numero ) || numero.toString().isBlank() ) return false;
				return compara( new BigDecimal( numero.toString() ).compareTo( new BigDecimal( esperado ) ), operador );
			}
			if( "I".equals( tipo ) || "R".equals( tipo ) ) return compara( new BigDecimal( atual.toString() ).compareTo( new BigDecimal( esperado ) ), operador );
			if( "D".equals( tipo ) ) return compara( LocalDate.parse( atual.toString() ).compareTo( LocalDate.parse( esperado ) ), operador );
			if( "H".equals( tipo ) ) return compara( hora( atual.toString() ).compareTo( hora( esperado ) ), operador );
			if( "T".equals( tipo ) ) return compara( instante( atual.toString(), fuso ).compareTo( instante( esperado, fuso ) ), operador );
		} catch ( RuntimeException e ) {
			return false;
		}

		String codigo = "B".equals( tipo ) && atual instanceof Boolean sim ? sim ? "S" : "N" : atual.toString();
		if( "S".equals( tipo ) ) {
			codigo = codigo.strip().toLowerCase( Locale.ROOT );
			esperado = esperado.strip().toLowerCase( Locale.ROOT );
		}
		if( !( "S".equals( tipo ) || "M".equals( tipo ) || "B".equals( tipo ) || "O".equals( tipo ) ) ) return false;
		return compara( codigo.compareTo( esperado ), operador ) && ( "E".equals( operador ) || "N".equals( operador ) );
	}

	private static boolean compara( int resultado, String operador ) {

		return switch ( operador ) {
			case "E" -> resultado == 0;
			case "N" -> resultado != 0;
			case ">" -> resultado > 0;
			case ">=" -> resultado >= 0;
			case "<" -> resultado < 0;
			case "<=" -> resultado <= 0;
			default -> false;
		};
	}

	private static LocalTime hora( String valor ) {

		try {
			return LocalTime.parse( valor );
		} catch ( RuntimeException e ) {
			return OffsetTime.parse( valor ).toLocalTime();
		}
	}

	private static Instant instante( String valor, ZoneId fuso ) {

		try {
			return Instant.parse( valor );
		} catch ( RuntimeException e ) {
			try {
				return OffsetDateTime.parse( valor ).toInstant();
			} catch ( RuntimeException semFuso ) {
				return LocalDateTime.parse( valor ).atZone( fuso ).toInstant();
			}
		}
	}
}
