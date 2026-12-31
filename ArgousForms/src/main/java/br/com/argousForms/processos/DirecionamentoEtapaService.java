package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.model.negocio.processos.ProcessoEtapaDestinatarioNegocio;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaDestinatario;
import quatro.sql.Conexao;

/** Fotografa as regras de destinatários válidas quando o processo chega a uma etapa. */
final class DirecionamentoEtapaService {

	void fotografar( Conexao conexao, UUID idProcesso, UUID idProtocoloEtapa, UUID idEncaminhamento ) throws Exception {

		Map<String, Object> valores = new HashMap<>();
		Map<String, String> tipos = new HashMap<>();
		ZoneId fuso;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_FUSO_HORARIO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
			linha.next();
			fuso = ZoneId.of( linha.getString( 1 ) );
		}
		String sql = "select ID_ETAPA_DESTINATARIO, JS_CONDICAO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProtocoloEtapa );
			try ( ResultSet regras = consulta.executeQuery() ) {
				while( regras.next() ) {
					String texto = regras.getString( 2 );
					JSONObject condicao = texto == null ? null : new JSONObject( texto );
					if( condicao != null ) carregarValores( conexao, idProcesso, condicao, valores, tipos );
					if( !CondicaoCampoFormulario.visivel( condicao, valores, tipos, fuso ) ) continue;

					ProcessoEtapaDestinatario destinatario = new ProcessoEtapaDestinatario();
					destinatario.setIdProcessoEtapaEncaminhamento( idEncaminhamento );
					destinatario.setIdEtapaDestinatario( regras.getObject( 1, UUID.class ) );
					new ProcessoEtapaDestinatarioNegocio( conexao, destinatario ).insere();
				}
			}
		}
	}

	private void carregarValores( Conexao conexao, UUID idProcesso, JSONObject condicao, Map<String, Object> valores, Map<String, String> tipos ) throws Exception {

		JSONArray regras = condicao.optJSONArray( "regras" );
		if( regras == null ) return;
		String sql = "select x.TP_DADO, a.ID_PROCESSO_ETAPA, v.VL_TEXTO, v.VL_INTEIRO, v.VL_DECIMAL, v.CD_MOEDA, "
			+ "v.CD_VALOR_MONETARIO, v.VL_BOOLEANO, v.CD_OPCAO, v.VL_DATA, v.VL_HORA, v.VL_DATA_HORA "
			+ "from Processos.PROTOCOLO_VARIAVEIS x "
			+ "left join Processos.PROCESSO_VARIAVEIS_ATUAIS a on a.ID_VARIAVEL = x.ID_VARIAVEL and a.ID_PROCESSO = ? "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES v on v.ID_PROCESSO_ETAPA = a.ID_PROCESSO_ETAPA and v.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "where x.ID_VARIAVEL = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			for( int i = 0; i < regras.length(); i++ ) {
				UUID id = UUID.fromString( regras.getJSONObject( i ).getString( "idVariavel" ) );
				if( tipos.containsKey( id.toString() ) ) continue;
				consulta.setObject( 1, idProcesso );
				consulta.setObject( 2, id );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) continue;
					String tipo = linha.getString( 1 );
					tipos.put( id.toString(), tipo );
					Object valor = switch ( tipo ) {
						case "S" -> linha.getString( 3 );
						case "I" -> linha.getObject( 4 );
						case "R" -> linha.getObject( 5 );
						case "M" -> linha.getString( 6 );
						case "V" -> linha.getObject( 7 ) == null ? null : new JSONObject().put( "moeda", linha.getString( 6 ) ).put( "valor", linha.getObject( 7 ) );
						case "B" -> linha.getObject( 8 );
						case "O" -> linha.getString( 9 );
						case "C" -> opcoes( conexao, linha.getObject( 2, UUID.class ), id );
						case "D" -> linha.getObject( 10 );
						case "H" -> linha.getObject( 11, OffsetTime.class );
						case "T" -> linha.getObject( 12, OffsetDateTime.class );
						default -> null;
					};
					valores.put( id.toString(), valor );
				}
			}
		}
	}

	private JSONArray opcoes( Conexao conexao, UUID idEtapa, UUID idVariavel ) throws Exception {

		JSONArray opcoes = new JSONArray();
		if( idEtapa == null ) return opcoes;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) opcoes.put( linhas.getString( 1 ) ); }
		}
		return opcoes;
	}
}
