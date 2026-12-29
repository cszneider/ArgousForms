package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import quatro.sql.Conexao;

final class OrdemAssinaturasProtocolo {

	void validar( Conexao conexao, UUID idVersao ) throws Exception {

		Map<UUID, UUID> saidas = new HashMap<>();
		Map<UUID, String> geracoes = new HashMap<>();
		Map<UUID, UUID> proximaEtapa = new HashMap<>();
		Map<UUID, UUID> proximoCaminho = new HashMap<>();
		UUID inicio;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_INICIAL from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); inicio = linha.getObject( 1, UUID.class ); }
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA, ID_ENCAMINHAMENTO, JS_GERACAO_DOCUMENTOS::text from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID etapa = linhas.getObject( 1, UUID.class );
					saidas.put( etapa, linhas.getObject( 2, UUID.class ) );
					geracoes.put( etapa, linhas.getString( 3 ) );
				}
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ENCAMINHAMENTO, ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID id = linhas.getObject( 1, UUID.class );
					proximaEtapa.put( id, linhas.getObject( 2, UUID.class ) );
					proximoCaminho.put( id, linhas.getObject( 3, UUID.class ) );
				}
			}
		}
		Map<UUID, Set<UUID>> grafo = new HashMap<>();
		for( Map.Entry<UUID, UUID> saida : saidas.entrySet() ) {
			Set<UUID> proximas = new HashSet<>();
			ArrayDeque<UUID> pendentes = new ArrayDeque<>();
			if( saida.getValue() != null ) pendentes.add( saida.getValue() );
			Set<UUID> visitados = new HashSet<>();
			while( !pendentes.isEmpty() ) {
				UUID caminho = pendentes.removeFirst();
				if( !visitados.add( caminho ) ) continue;
				UUID etapa = proximaEtapa.get( caminho );
				if( etapa != null ) proximas.add( etapa );
				UUID proximo = proximoCaminho.get( caminho );
				if( proximo != null ) pendentes.add( proximo );
			}
			grafo.put( saida.getKey(), proximas );
		}
		String sql = "select a.ID_PROTOCOLO_DOCUMENTO_VERSAO, ea.ID_PROTOCOLO_ETAPA "
			+ "from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a "
			+ "join Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd on vd.ID_PROTOCOLO_DOCUMENTO_VERSAO = a.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "left join Processos.PROTOCOLO_ETAPA_ASSINATURAS ea on ea.ID_ASSINATURA = a.ID_ASSINATURA "
			+ "where vd.ID_PROTOCOLO_VERSAO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID modelo = linhas.getObject( 1, UUID.class );
					UUID assinatura = linhas.getObject( 2, UUID.class );
					if( assinatura == null ) throw new ArgousFormsApiException( 409, "ETAPA_ASSINATURA_OBRIGATORIA", "Vincule cada assinatura do documento a uma etapa antes de publicar." );
					List<UUID> etapasGeradoras = new ArrayList<>();
					for( Map.Entry<UUID, String> item : geracoes.entrySet() ) {
						if( item.getValue() == null ) continue;
						JSONArray documentos = new JSONObject( item.getValue() ).optJSONArray( "aoFinalizar" );
						if( documentos == null ) continue;
						for( int i = 0; i < documentos.length(); i++ ) if( modelo.toString().equals( documentos.optString( i ) ) ) etapasGeradoras.add( item.getKey() );
					}
					if( etapasGeradoras.isEmpty() ) throw new ArgousFormsApiException( 409, "DOCUMENTO_ASSINADO_SEM_GERACAO", "Configure a etapa que gera o documento assinado antes de publicar." );
					for( UUID geradora : etapasGeradoras ) {
						if( assinatura.equals( geradora ) || !alcanca( grafo, assinatura, geradora, null ) || alcanca( grafo, inicio, geradora, assinatura ) ) {
							throw new ArgousFormsApiException( 409, "ASSINATURA_APOS_GERACAO", "A etapa que gera o documento deve vir depois de todas as etapas que o assinam, em todos os caminhos do fluxo." );
						}
					}
				}
			}
		}
	}

	private boolean alcanca( Map<UUID, Set<UUID>> grafo, UUID inicio, UUID destino, UUID bloqueada ) {

		if( inicio == null || inicio.equals( bloqueada ) ) return false;
		ArrayDeque<UUID> pendentes = new ArrayDeque<>();
		Set<UUID> visitados = new HashSet<>();
		pendentes.add( inicio );
		while( !pendentes.isEmpty() ) {
			UUID etapa = pendentes.removeFirst();
			if( !visitados.add( etapa ) || etapa.equals( bloqueada ) ) continue;
			if( etapa.equals( destino ) ) return true;
			pendentes.addAll( grafo.getOrDefault( etapa, Set.of() ) );
		}
		return false;
	}
}
