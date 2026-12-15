package br.com.argousForms.integracao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.model.negocio.cadastro.IntegracaoCacheNegocio;
import br.com.argousForms.model.persistencia.cadastro.IntegracaoCache;
import br.com.argousForms.model.persistencia.cadastro.IntegracaoCacheLocalizador;
import quatro.sql.Conexao;
import quatro.util.QtData;

/** Cache do GET_DATA no PostgreSQL, compartilhado pelos processos do mesmo Protocolo. */
final class CacheIntegracaoService {

	JSONObject buscar( Conexao conexao, String idCache ) throws Exception {

		String sql = "select JS_RESPOSTA from Cadastro.INTEGRACAO_CACHE where ID_CACHE = ? and DT_VALIDADE > now()";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setString( 1, idCache );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next() ? new JSONObject( linha.getString( 1 ) ) : null; }
		}
	}

	void guardar( Conexao conexao, String idCache, UUID idProtocolo, String codigo, String chave, JSONObject resposta, Instant validade ) throws Exception {

		conexao.beginTransaction();
		try {
			try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select pg_advisory_xact_lock(hashtextextended(?, 0))" ) ) {
				bloqueio.setString( 1, idCache );
				bloqueio.executeQuery().close();
			}
			IntegracaoCache entrada = IntegracaoCacheLocalizador.buscaIntegracaoCache( conexao, idCache );
			boolean nova = entrada == null;
			if( nova ) { entrada = new IntegracaoCache(); entrada.setIdCache( idCache ); }
			entrada.setIdProtocolo( idProtocolo );
			entrada.setCdConsulta( codigo );
			entrada.setDsChave( chave );
			entrada.setJsResposta( resposta.toString() );
			entrada.setDtConsulta( new QtData( Instant.now().toEpochMilli() ) );
			entrada.setDtValidade( new QtData( validade.toEpochMilli() ) );
			if( nova ) new IntegracaoCacheNegocio( conexao, entrada ).insere();
			else new IntegracaoCacheNegocio( conexao, entrada ).altera();
			conexao.commit();
		} catch ( Exception e ) {
			if( conexao.inTransaction() ) conexao.rollback();
			throw e;
		}
	}

	JSONObject listar( Conexao conexao, UUID idProtocolo ) throws Exception {

		JSONArray itens = new JSONArray();
		String sql = "select ID_CACHE, CD_CONSULTA, DT_VALIDADE, JS_RESPOSTA from Cadastro.INTEGRACAO_CACHE where ID_PROTOCOLO = ? and DT_VALIDADE > now() order by DT_VALIDADE limit 100";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProtocolo );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) itens.put( new JSONObject().put( "idCache", linhas.getString( 1 ) ).put( "codigo", linhas.getString( 2 ) )
					.put( "validadeCacheEm", linhas.getTimestamp( 3 ).toInstant().toString() ).put( "resposta", new JSONObject( linhas.getString( 4 ) ) ) );
			}
		}
		return new JSONObject().put( "itens", itens ).put( "limite", 100 );
	}

	boolean invalidar( Conexao conexao, UUID idProtocolo, String idCache ) throws Exception {

		conexao.beginTransaction();
		try {
			boolean pertence;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Cadastro.INTEGRACAO_CACHE where ID_CACHE = ? and ID_PROTOCOLO = ? for update" ) ) {
				consulta.setString( 1, idCache );
				consulta.setObject( 2, idProtocolo );
				try ( ResultSet linha = consulta.executeQuery() ) { pertence = linha.next(); }
			}
			if( pertence ) new IntegracaoCacheNegocio( conexao, IntegracaoCacheLocalizador.buscaIntegracaoCache( conexao, idCache ) ).exclui();
			conexao.commit();
			return pertence;
		} catch ( Exception e ) {
			if( conexao.inTransaction() ) conexao.rollback();
			throw e;
		}
	}
}
