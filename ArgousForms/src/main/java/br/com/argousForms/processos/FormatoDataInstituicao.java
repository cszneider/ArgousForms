package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import br.com.argousForms.api.ArgousFormsApiException;
import quatro.sql.Conexao;

/** Formata datas documentais segundo a escolha da instituição. */
public final class FormatoDataInstituicao {

	private static final DateTimeFormatter BRASIL = DateTimeFormatter.ofPattern( "dd/MM/uuuu" );
	private static final DateTimeFormatter EUA = DateTimeFormatter.ofPattern( "MM/dd/uuuu" );
	private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

	private FormatoDataInstituicao() {}

	public static String consultar( Conexao conexao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select TP_FORMATO_DATA from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
			if( !linha.next() ) throw new ArgousFormsApiException( 409, "INSTITUICAO_AUSENTE", "A instituição não está configurada." );
			return linha.getString( 1 );
		}
	}

	public static String formatar( String dataIso, String formato ) throws ArgousFormsApiException {

		if( dataIso == null || dataIso.isBlank() ) return "";
		try {
			DateTimeFormatter mascara = switch( formato ) {
				case "B" -> BRASIL;
				case "U" -> EUA;
				case "I" -> ISO;
				default -> throw new ArgousFormsApiException( 409, "FORMATO_DATA_INVALIDO", "O formato de data da instituição é inválido." );
			};
			return LocalDate.parse( dataIso ).format( mascara );
		} catch ( java.time.DateTimeException e ) {
			throw new ArgousFormsApiException( 409, "DATA_INVALIDA", "Uma data do documento é inválida." );
		}
	}
}
