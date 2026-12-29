package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.eternitywall.ots.DetachedTimestampFile;
import com.eternitywall.ots.Hash;
import com.eternitywall.ots.OpenTimestamps;

import br.com.argousForms.model.negocio.processos.ProcessoAssinaturaNegocio;
import br.com.argousForms.model.persistencia.processos.ProcessoAssinatura;
import br.com.argousForms.model.persistencia.processos.ProcessoAssinaturaLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class CarimboOpenTimestampsService implements Runnable {

	private static final Logger LOG = Logger.getLogger( CarimboOpenTimestampsService.class.getName() );
	private static final List<String> CALENDARIOS = List.of( "https://alice.btc.calendar.opentimestamps.org",
		"https://bob.btc.calendar.opentimestamps.org", "https://finney.calendar.eternitywall.com" );
	private record Pendente( UUID id, String hash, byte[] prova ) {}

	@Override
	public void run() {

		try {
			for( Pendente pendente : pendentes() ) processar( pendente );
		} catch ( Exception e ) {
			LOG.log( Level.WARNING, "Falha ao consultar assinaturas com carimbo pendente.", e );
		}
	}

	private List<Pendente> pendentes() throws Exception {

		List<Pendente> itens = new ArrayList<>();
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_PROCESSO_ASSINATURA, CD_HASH, BL_CARIMBO from Processos.PROCESSO_ASSINATURAS "
				+ "where TP_NIVEL = 'T' and TP_SITUACAO_CARIMBO = 'P' and DT_INVALIDACAO is null order by DT_ASSINATURA limit 20" ) ) {
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) itens.add( new Pendente( linha.getObject( 1, UUID.class ), linha.getString( 2 ), linha.getBytes( 3 ) ) );
			}
		}
		return itens;
	}

	private void processar( Pendente pendente ) {

		try {
			DetachedTimestampFile prova;
			if( pendente.prova() == null ) {
				prova = DetachedTimestampFile.from( new Hash( HexFormat.of().parseHex( pendente.hash() ), "sha256" ) );
				OpenTimestamps.stamp( prova, CALENDARIOS, 2 );
			} else {
				prova = DetachedTimestampFile.deserialize( pendente.prova() );
				OpenTimestamps.upgrade( prova );
			}
			gravar( pendente, prova.serialize(), prova.getTimestamp().isTimestampComplete() ? "C" : "P" );
		} catch ( Exception e ) {
			LOG.log( Level.WARNING, "Falha temporária ao atualizar carimbo id=" + pendente.id(), e );
		}
	}

	private void gravar( Pendente pendente, byte[] prova, String situacao ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				ProcessoAssinatura assinatura = ProcessoAssinaturaLocalizador.buscaProcessoAssinatura( conexao, pendente.id() );
				if( assinatura == null || assinatura.getDtInvalidacao() != null || !"P".equals( assinatura.getTpSituacaoCarimbo() ) ) {
					conexao.rollback();
					return;
				}
				assinatura.setBlCarimbo( prova );
				assinatura.setTpSituacaoCarimbo( situacao );
				if( "C".equals( situacao ) ) assinatura.setDtConfirmacaoCarimbo( new QtData( Instant.now().toEpochMilli() ) );
				new ProcessoAssinaturaNegocio( conexao, assinatura ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}
}
