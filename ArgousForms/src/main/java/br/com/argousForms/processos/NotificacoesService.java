package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.notificacoes.EventoNegocio;
import br.com.argousForms.model.negocio.notificacoes.NotificacaoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaResponsavelNegocio;
import br.com.argousForms.model.persistencia.notificacoes.Evento;
import br.com.argousForms.model.persistencia.notificacoes.Notificacao;
import br.com.argousForms.model.persistencia.notificacoes.NotificacaoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapa;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavel;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavelLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class NotificacoesService {

	public void etapaDisponivel( Conexao conexao, UUID idProcesso, UUID idEtapa, UUID idProtocoloEtapa, UUID idVersao, UUID ator, String titulo ) throws Exception {

		Set<UUID> destinatarios = new HashSet<>();
		String sql = "select ID_USUARIO_SISTEMA from Cadastro.USUARIOS_SISTEMA where DT_EXCLUSAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ); ResultSet linhas = consulta.executeQuery() ) {
			ProcessosService processos = new ProcessosService();
			while( linhas.next() ) {
				UUID idUsuario = linhas.getObject( 1, UUID.class );
				if( processos.elegivelEtapa( conexao, idEtapa, idUsuario ) ) destinatarios.add( idUsuario );
			}
		}
		boolean encaminhadaAoGestor;
		String fotografia = "select 1 from Processos.PROCESSO_ETAPA_DESTINATARIOS d "
			+ "join Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS m on m.ID_PROCESSO_ETAPA_ENCAMINHAMENTO = d.ID_PROCESSO_ETAPA_ENCAMINHAMENTO "
			+ "where m.ID_PROCESSO_ETAPA = ? limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( fotografia ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) { encaminhadaAoGestor = !linha.next(); }
		}
		Evento evento = evento( conexao, "ETAPA_DISPONIVEL", idProcesso, idEtapa, idVersao, ator, "Etapa disponível: " + titulo,
			encaminhadaAoGestor ? "Nenhuma regra de destinatário foi atendida. A etapa foi encaminhada ao gestor do processo."
				: "Uma etapa está aguardando que alguém a assuma.", "ETAPA_DISPONIVEL:" + idEtapa + ":" + UUID.randomUUID() );
		for( UUID destinatario : destinatarios ) entregar( conexao, evento.getIdEvento(), destinatario, "A" );
	}

	public void processoSuspenso( Conexao conexao, UUID idProcesso, UUID idEtapa, UUID gestor, UUID ator, String motivo ) throws Exception {

		Evento evento = evento( conexao, "PROCESSO_SUSPENSO", idProcesso, idEtapa, null, ator,
			"Processo suspenso", motivo, "PROCESSO_SUSPENSO:" + idProcesso + ":" + UUID.randomUUID() );
		entregar( conexao, evento.getIdEvento(), gestor, "A" );
	}

	public void suspensaoDecidida( Conexao conexao, UUID idProcesso, UUID ator, String desfecho, String motivo ) throws Exception {

		Set<UUID> destinatarios = new HashSet<>();
		String sql = "select distinct e.ID_USUARIO_RESPONSAVEL from Processos.PROCESSO_ETAPAS e "
			+ "where e.ID_PROCESSO = ? and e.ID_USUARIO_RESPONSAVEL is not null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) destinatarios.add( linhas.getObject( 1, UUID.class ) ); }
		}
		Evento evento = evento( conexao, "SUSPENSAO_DECIDIDA", idProcesso, null, null, ator,
			"Suspensão do processo: " + desfecho, motivo, "SUSPENSAO_DECIDIDA:" + idProcesso + ":" + UUID.randomUUID() );
		for( UUID destinatario : destinatarios ) entregar( conexao, evento.getIdEvento(), destinatario, "I" );
	}

	public void assinaturasInvalidadas( Conexao conexao, UUID idProcesso, UUID idDestino, UUID ator, Map<UUID, Set<String>> assinantes ) throws Exception {

		if( assinantes.isEmpty() ) return;
		Retorno retorno = dadosRetorno( conexao, idProcesso, idDestino );
		if( retorno == null ) return;
		String nome = nomeUsuario( conexao, ator );
		for( Map.Entry<UUID, Set<String>> assinante : assinantes.entrySet() ) {
			String documentos = String.join( ", ", assinante.getValue().stream().sorted().toList() );
			Evento evento = evento( conexao, "ASSINATURA_INVALIDADA", idProcesso, null, null, ator, "Assinatura invalidada",
				nome + " retornou o processo " + retorno.numero() + " para a etapa " + retorno.titulo()
					+ ". Sua assinatura em " + documentos + " foi cancelada e será pedida de novo.", "ASSINATURA_INVALIDADA:" + idProcesso + ":" + UUID.randomUUID() );
			entregar( conexao, evento.getIdEvento(), assinante.getKey(), "I" );
		}
	}

	public void etapasReabertas( Conexao conexao, UUID idProcesso, UUID idDestino, Instant corte, UUID ator, Set<UUID> assinantes ) throws Exception {

		Set<UUID> executores = new HashSet<>();
		String sql = "select distinct r.ID_USUARIO_SISTEMA from Processos.PROCESSO_ETAPA_RESPONSAVEIS r "
			+ "join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = r.ID_PROCESSO_ETAPA "
			+ "where e.ID_PROCESSO = ? and e.DT_DISPONIBILIZACAO >= ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setTimestamp( 2, Timestamp.from( corte ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) executores.add( linhas.getObject( 1, UUID.class ) );
			}
		}
		executores.removeAll( assinantes );
		if( executores.isEmpty() ) return;

		Retorno retorno = dadosRetorno( conexao, idProcesso, idDestino );
		if( retorno == null ) return;
		Evento evento = evento( conexao, "ETAPA_REABERTA", idProcesso, null, null, ator, "Etapa precisará ser concluída de novo",
			nomeUsuario( conexao, ator ) + " retornou o processo " + retorno.numero() + " para a etapa " + retorno.titulo()
				+ ". A etapa precisará ser concluída de novo.", "ETAPA_REABERTA:" + idProcesso + ":" + UUID.randomUUID() );
		for( UUID executor : executores ) entregar( conexao, evento.getIdEvento(), executor, "I" );
	}

	private record Retorno( String numero, String titulo ) {}

	private Retorno dadosRetorno( Conexao conexao, UUID idProcesso, UUID idDestino ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
				"select p.CD_NUMERO, e.DS_TITULO from Processos.PROCESSOS p join Processos.PROTOCOLOS_ETAPAS e "
				+ "on e.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO where p.ID_PROCESSO = ? and e.ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idDestino );
			try ( ResultSet linha = consulta.executeQuery() ) {
				return linha.next() ? new Retorno( linha.getString( 1 ), linha.getString( 2 ) ) : null;
			}
		}
	}

	public void processoCancelado( Conexao conexao, UUID idProcesso, UUID ator, String motivo ) throws Exception {

		Set<UUID> destinatarios = new HashSet<>();
		String sql = "select ID_USUARIO_INICIOU from Processos.PROCESSOS where ID_PROCESSO = ? union "
			+ "select ID_USUARIO_GESTOR from Processos.PROCESSOS where ID_PROCESSO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) destinatarios.add( linhas.getObject( 1, UUID.class ) ); }
		}
		Evento evento = evento( conexao, "PROCESSO_CANCELADO", idProcesso, null, null, ator,
			"Processo cancelado", motivo, "PROCESSO_CANCELADO:" + idProcesso );
		for( UUID destinatario : destinatarios ) entregar( conexao, evento.getIdEvento(), destinatario, "I" );
	}

	public void etapaAssumida( Conexao conexao, UUID idEtapa, UUID idProcesso, UUID ator, String titulo ) throws Exception {

		String nomeAtor = nomeUsuario( conexao, ator );
		String sql = "select n.ID_NOTIFICACAO, n.ID_USUARIO_DESTINO from Notificacoes.NOTIFICACOES n "
			+ "join Notificacoes.EVENTOS e on e.ID_EVENTO = n.ID_EVENTO "
			+ "where e.ID_PROCESSO_ETAPA = ? and e.CD_TIPO = 'ETAPA_DISPONIVEL' and n.TP_SITUACAO = 'P' for update of n";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					Notificacao notificacao = NotificacaoLocalizador.buscaNotificacao( conexao, linhas.getObject( 1, UUID.class ) );
					boolean assumiu = ator.equals( linhas.getObject( 2, UUID.class ) );
					notificacao.setTpSituacao( assumiu ? "A" : "E" );
					notificacao.setDtEncerramento( new QtData( Instant.now().toEpochMilli() ) );
					notificacao.setIdUsuarioAtendeu( ator );
					notificacao.setDsResultado( assumiu ? "Etapa assumida por você." : "Etapa assumida por " + nomeAtor + "." );
					new NotificacaoNegocio( conexao, notificacao ).altera();
				}
			}
		}
		Evento evento = evento( conexao, "ETAPA_ASSUMIDA", idProcesso, idEtapa, null, ator, "Etapa assumida: " + titulo,
			"A etapa foi assumida por um participante.", "ETAPA_ASSUMIDA:" + idEtapa );
		entregar( conexao, evento.getIdEvento(), ator, "I" );
	}

	public void aguardaConclusao( Conexao conexao, UUID idProcesso, UUID idEtapa, UUID gestor, UUID ator ) throws Exception {

		Evento evento = evento( conexao, "PROCESSO_AGUARDA_CONCLUSAO", idProcesso, idEtapa, null, ator,
			"Processo aguardando conclusão", "Confira o processo e conclua quando estiver pronto.", "PROCESSO_AGUARDA_CONCLUSAO:" + idProcesso );
		entregar( conexao, evento.getIdEvento(), gestor, "A" );
	}

	public void processoConcluido( Conexao conexao, UUID idProcesso, UUID gestor ) throws Exception {

		String sql = "select n.ID_NOTIFICACAO from Notificacoes.NOTIFICACOES n join Notificacoes.EVENTOS e "
			+ "on e.ID_EVENTO = n.ID_EVENTO where e.ID_PROCESSO = ? and e.CD_TIPO = 'PROCESSO_AGUARDA_CONCLUSAO' "
			+ "and n.TP_SITUACAO = 'P' for update of n";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					Notificacao notificacao = NotificacaoLocalizador.buscaNotificacao( conexao, linhas.getObject( 1, UUID.class ) );
					notificacao.setTpSituacao( "A" );
					notificacao.setDtEncerramento( new QtData( Instant.now().toEpochMilli() ) );
					notificacao.setIdUsuarioAtendeu( gestor );
					notificacao.setDsResultado( "Processo concluído." );
					new NotificacaoNegocio( conexao, notificacao ).altera();
				}
			}
		}
		Set<UUID> participantes = new HashSet<>();
		String envolvidos = "select ID_USUARIO_INICIOU from Processos.PROCESSOS where ID_PROCESSO = ? "
			+ "union select r.ID_USUARIO_SISTEMA from Processos.PROCESSO_ETAPA_RESPONSAVEIS r "
			+ "join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = r.ID_PROCESSO_ETAPA where e.ID_PROCESSO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( envolvidos ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idUsuario = linhas.getObject( 1, UUID.class );
					if( !gestor.equals( idUsuario ) ) participantes.add( idUsuario );
				}
			}
		}
		if( participantes.isEmpty() ) return;
		Evento evento = evento( conexao, "PROCESSO_CONCLUIDO", idProcesso, null, null, gestor,
			"Processo concluído", "Um processo do qual você participou foi concluído.", "PROCESSO_CONCLUIDO:" + idProcesso );
		for( UUID participante : participantes ) entregar( conexao, evento.getIdEvento(), participante, "I" );
	}

	public JSONObject listar( AutenticacaoLocalService.Usuario usuario, int limiteInformado ) throws Exception {

		reconciliarElegibilidade( usuario );
		reconciliarResponsaveis( usuario );
		int limite = Math.max( 1, Math.min( limiteInformado, 100 ) );
		JSONArray itens = new JSONArray();
		int naoLidas;
		String sql = "select n.ID_NOTIFICACAO, n.TP_NATUREZA, n.TP_SITUACAO, n.DT_ENTREGA, n.DT_VISUALIZACAO, "
			+ "n.DT_ENCERRAMENTO, n.DS_RESULTADO, n.ID_USUARIO_ATENDEU, e.CD_TIPO, e.DS_TITULO, e.DS_RESUMO, "
			+ "e.ID_PROCESSO, e.ID_PROCESSO_ETAPA, p.CD_NUMERO from Notificacoes.NOTIFICACOES n join Notificacoes.EVENTOS e "
			+ "on e.ID_EVENTO = n.ID_EVENTO left join Processos.PROCESSOS p on p.ID_PROCESSO = e.ID_PROCESSO "
			+ "where n.ID_USUARIO_DESTINO = ? order by n.DT_ENTREGA desc limit ?";
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			try ( PreparedStatement contador = conexao.getConnection().prepareStatement(
				"select count(*) from Notificacoes.NOTIFICACOES where ID_USUARIO_DESTINO = ? and DT_VISUALIZACAO is null" ) ) {
				contador.setObject( 1, usuario.idUsuario() );
				try ( ResultSet linha = contador.executeQuery() ) { linha.next(); naoLidas = linha.getInt( 1 ); }
			}
			consulta.setObject( 1, usuario.idUsuario() );
			consulta.setInt( 2, limite );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					itens.put( new JSONObject().put( "id", linhas.getString( "ID_NOTIFICACAO" ) )
						.put( "tipo", linhas.getString( "CD_TIPO" ) ).put( "titulo", linhas.getString( "DS_TITULO" ) )
						.put( "resumo", linhas.getString( "DS_RESUMO" ) == null ? "" : linhas.getString( "DS_RESUMO" ) )
						.put( "natureza", linhas.getString( "TP_NATUREZA" ) ).put( "situacao", linhas.getString( "TP_SITUACAO" ) )
						.put( "entrega", linhas.getTimestamp( "DT_ENTREGA" ).toInstant().toString() )
						.put( "visualizacao", instante( linhas, "DT_VISUALIZACAO" ) ).put( "encerramento", instante( linhas, "DT_ENCERRAMENTO" ) )
						.put( "resultado", linhas.getString( "DS_RESULTADO" ) == null ? "" : linhas.getString( "DS_RESULTADO" ) )
						.put( "idUsuarioAtendeu", linhas.getString( "ID_USUARIO_ATENDEU" ) == null ? JSONObject.NULL : linhas.getString( "ID_USUARIO_ATENDEU" ) )
						.put( "idProcesso", linhas.getString( "ID_PROCESSO" ) == null ? JSONObject.NULL : linhas.getString( "ID_PROCESSO" ) )
						.put( "numeroProcesso", linhas.getString( "CD_NUMERO" ) == null ? JSONObject.NULL : linhas.getString( "CD_NUMERO" ) )
						.put( "idEtapa", linhas.getString( "ID_PROCESSO_ETAPA" ) == null ? JSONObject.NULL : linhas.getString( "ID_PROCESSO_ETAPA" ) ) );
				}
			}
		}
		return new JSONObject().put( "notificacoes", itens ).put( "naoLidas", naoLidas );
	}

	private void reconciliarResponsaveis( AutenticacaoLocalService.Usuario gestor ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "select e.ID_PROCESSO_ETAPA, e.ID_PROCESSO, e.ID_PROTOCOLO_ETAPA, e.ID_USUARIO_RESPONSAVEL, "
					+ "r.ID_ETAPA_RESPONSAVEL from Processos.PROCESSO_ETAPAS e "
					+ "join Processos.PROCESSOS p on p.ID_PROCESSO = e.ID_PROCESSO "
					+ "join Processos.PROCESSO_ETAPA_RESPONSAVEIS r on r.ID_PROCESSO_ETAPA = e.ID_PROCESSO_ETAPA and r.DT_FIM is null "
					+ "where p.ID_USUARIO_GESTOR = ? and e.TP_SITUACAO in ('I', 'P', 'S') "
					+ "and e.ID_USUARIO_RESPONSAVEL is not null for update of e";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, gestor.idUsuario() );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						ProcessosService processos = new ProcessosService();
						while( linhas.next() ) {
							UUID responsavel = linhas.getObject( "ID_USUARIO_RESPONSAVEL", UUID.class );
							if( usuarioAtivo( conexao, responsavel ) && processos.elegivelEtapa( conexao,
								linhas.getObject( "ID_PROCESSO_ETAPA", UUID.class ), responsavel ) ) continue;
							String chave = "RESPONSAVEL_VINCULO_PERDIDO:" + linhas.getString( "ID_ETAPA_RESPONSAVEL" ) + ":" + gestor.idUsuario();
							if( eventoExiste( conexao, chave ) ) continue;
							Evento evento = evento( conexao, "RESPONSAVEL_VINCULO_PERDIDO", linhas.getObject( "ID_PROCESSO", UUID.class ),
								linhas.getObject( "ID_PROCESSO_ETAPA", UUID.class ), null, responsavel, "Responsável perdeu o vínculo com a tarefa",
								"Decida se o responsável permanece ou se a etapa volta a ficar disponível.", chave );
							entregar( conexao, evento.getIdEvento(), gestor.idUsuario(), "A" );
						}
					}
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject decidirResponsavel( AutenticacaoLocalService.Usuario gestor, UUID idNotificacao, boolean manter ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "select e.ID_PROCESSO_ETAPA, e.CD_CHAVE_EVENTO, n.ID_USUARIO_DESTINO, n.TP_SITUACAO "
					+ "from Notificacoes.NOTIFICACOES n join Notificacoes.EVENTOS e on e.ID_EVENTO = n.ID_EVENTO "
					+ "where n.ID_NOTIFICACAO = ? and e.CD_TIPO = 'RESPONSAVEL_VINCULO_PERDIDO' for update of n";
				UUID idEtapa;
				UUID idResponsabilidade;
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idNotificacao );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "NOTIFICACAO_NAO_ENCONTRADA", "Decisão não encontrada." );
						if( !gestor.idUsuario().equals( linha.getObject( "ID_USUARIO_DESTINO", UUID.class ) ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Decisão de outro gestor." );
						if( !"P".equals( linha.getString( "TP_SITUACAO" ) ) ) throw new ArgousFormsApiException( 409, "DECISAO_JA_REGISTRADA", "Esta decisão já foi registrada." );
						idEtapa = linha.getObject( "ID_PROCESSO_ETAPA", UUID.class );
						int inicio = "RESPONSAVEL_VINCULO_PERDIDO:".length();
						idResponsabilidade = UUID.fromString( linha.getString( "CD_CHAVE_EVENTO" ).substring( inicio, inicio + 36 ) );
					}
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
					"select e.ID_USUARIO_RESPONSAVEL from Processos.PROCESSO_ETAPAS e join Processos.PROCESSOS p "
						+ "on p.ID_PROCESSO = e.ID_PROCESSO where e.ID_PROCESSO_ETAPA = ? and p.ID_USUARIO_GESTOR = ? "
						+ "and e.TP_SITUACAO in ('I', 'P', 'S') for update of e" ) ) {
					consulta.setObject( 1, idEtapa );
					consulta.setObject( 2, gestor.idUsuario() );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() || linha.getObject( 1 ) == null ) throw new ArgousFormsApiException( 409, "RESPONSABILIDADE_MUDOU", "A responsabilidade da etapa mudou." );
					}
				}
				ProcessoEtapaResponsavel historico = ProcessoEtapaResponsavelLocalizador.buscaProcessoEtapaResponsavel( conexao, idResponsabilidade );
				if( historico.getDtFim() != null || !idEtapa.equals( historico.getIdProcessoEtapa() ) ) throw new ArgousFormsApiException( 409, "RESPONSABILIDADE_MUDOU", "A responsabilidade da etapa mudou." );
				if( manter && !usuarioAtivo( conexao, historico.getIdUsuarioSistema() ) ) {
					throw new ArgousFormsApiException( 409, "CONTA_INATIVA", "A conta do responsável está excluída. Redisponibilize a etapa." );
				}
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				if( !manter ) {
					ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
					if( !historico.getIdUsuarioSistema().equals( etapa.getIdUsuarioResponsavel() ) ) throw new ArgousFormsApiException( 409, "RESPONSABILIDADE_MUDOU", "A responsabilidade da etapa mudou." );
					etapa.setIdUsuarioResponsavel( null );
					etapa.setDtAssumiu( null );
					etapa.setTpSituacao( "D" );
					etapa.setDtDisponibilizacao( agora );
					new ProcessoEtapaNegocio( conexao, etapa ).altera();
					historico.setDtFim( agora );
					historico.setTpFim( "T" );
					historico.setDsObservacoes( "Responsabilidade encerrada por decisão do gestor após perda de vínculo." );
					new ProcessoEtapaResponsavelNegocio( conexao, historico ).altera();
				}
				Notificacao notificacao = NotificacaoLocalizador.buscaNotificacao( conexao, idNotificacao );
				notificacao.setTpSituacao( "A" );
				notificacao.setDtEncerramento( agora );
				notificacao.setIdUsuarioAtendeu( gestor.idUsuario() );
				notificacao.setDsResultado( manter ? "O gestor manteve o responsável." : "O gestor redisponibilizou a etapa." );
				new NotificacaoNegocio( conexao, notificacao ).altera();
				conexao.commit();
				return new JSONObject().put( "idNotificacao", idNotificacao.toString() ).put( "manteve", manter );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private boolean eventoExiste( Conexao conexao, String chave ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Notificacoes.EVENTOS where CD_CHAVE_EVENTO = ?" ) ) {
			consulta.setString( 1, chave );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private boolean usuarioAtivo( Conexao conexao, UUID idUsuario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select 1 from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, idUsuario );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private void reconciliarElegibilidade( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "select e.ID_EVENTO, p.ID_PROCESSO_ETAPA, n.ID_NOTIFICACAO "
					+ "from Notificacoes.EVENTOS e join Processos.PROCESSO_ETAPAS p "
					+ "on p.ID_PROCESSO_ETAPA = e.ID_PROCESSO_ETAPA "
					+ "join Processos.PROCESSOS processo on processo.ID_PROCESSO = p.ID_PROCESSO "
					+ "left join Notificacoes.NOTIFICACOES n on n.ID_EVENTO = e.ID_EVENTO "
					+ "and n.ID_USUARIO_DESTINO = ? and n.TP_SITUACAO = 'P' "
					+ "where e.CD_TIPO = 'ETAPA_DISPONIVEL' and p.TP_SITUACAO = 'D' and processo.TP_SITUACAO = 'E' "
					+ "and e.ID_EVENTO = (select recente.ID_EVENTO from Notificacoes.EVENTOS recente where recente.ID_PROCESSO_ETAPA = e.ID_PROCESSO_ETAPA and recente.CD_TIPO = 'ETAPA_DISPONIVEL' order by recente.DT_EVENTO desc, recente.ID_EVENTO desc limit 1) "
					+ "and p.ID_USUARIO_RESPONSAVEL is null for update of p";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, usuario.idUsuario() );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						ProcessosService processos = new ProcessosService();
						while( linhas.next() ) {
							boolean elegivel = processos.elegivelEtapa( conexao, linhas.getObject( "ID_PROCESSO_ETAPA", UUID.class ), usuario.idUsuario() );
							UUID idNotificacao = linhas.getObject( "ID_NOTIFICACAO", UUID.class );
							if( elegivel && idNotificacao == null ) entregar( conexao, linhas.getObject( "ID_EVENTO", UUID.class ), usuario.idUsuario(), "A" );
							if( !elegivel && idNotificacao != null ) {
								Notificacao notificacao = NotificacaoLocalizador.buscaNotificacao( conexao, idNotificacao );
								notificacao.setTpSituacao( "E" );
								notificacao.setDtEncerramento( new QtData( Instant.now().toEpochMilli() ) );
								notificacao.setDsResultado( "Você deixou de ser elegível para esta etapa." );
								new NotificacaoNegocio( conexao, notificacao ).altera();
							}
						}
					}
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject marcarLida( AutenticacaoLocalService.Usuario usuario, UUID idNotificacao ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String sql = "select ID_USUARIO_DESTINO from Notificacoes.NOTIFICACOES where ID_NOTIFICACAO = ? for update";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idNotificacao );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						if( !linhas.next() ) throw new ArgousFormsApiException( 404, "NOTIFICACAO_NAO_ENCONTRADA", "Notificação não encontrada." );
						if( !usuario.idUsuario().equals( linhas.getObject( 1, UUID.class ) ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Notificação de outro usuário." );
					}
				}
				Notificacao notificacao = NotificacaoLocalizador.buscaNotificacao( conexao, idNotificacao );
				if( notificacao.getDtVisualizacao() == null ) {
					notificacao.setDtVisualizacao( new QtData( Instant.now().toEpochMilli() ) );
					new NotificacaoNegocio( conexao, notificacao ).altera();
				}
				conexao.commit();
				return new JSONObject().put( "id", idNotificacao.toString() ).put( "lida", true );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private Evento evento( Conexao conexao, String tipo, UUID idProcesso, UUID idEtapa, UUID idVersao, UUID ator,
		String titulo, String resumo, String chave ) throws Exception {

		Evento evento = new Evento();
		evento.setIdEvento( UUID.randomUUID() );
		evento.setCdTipo( tipo );
		evento.setIdProcesso( idProcesso );
		evento.setIdProcessoEtapa( idEtapa );
		evento.setIdProtocoloVersao( idVersao );
		evento.setIdUsuarioAtor( ator );
		evento.setDtEvento( new QtData( Instant.now().toEpochMilli() ) );
		evento.setDsTitulo( titulo );
		evento.setDsResumo( resumo );
		evento.setCdChaveEvento( chave );
		new EventoNegocio( conexao, evento ).insere();
		return evento;
	}

	private void entregar( Conexao conexao, UUID idEvento, UUID usuario, String natureza ) throws Exception {

		Notificacao notificacao = new Notificacao();
		notificacao.setIdNotificacao( UUID.randomUUID() );
		notificacao.setIdEvento( idEvento );
		notificacao.setIdUsuarioDestino( usuario );
		notificacao.setTpNatureza( natureza );
		notificacao.setTpSituacao( "A".equals( natureza ) ? "P" : "I" );
		notificacao.setDtEntrega( new QtData( Instant.now().toEpochMilli() ) );
		new NotificacaoNegocio( conexao, notificacao ).insere();
	}

	private Object instante( ResultSet linhas, String campo ) throws Exception {

		return linhas.getTimestamp( campo ) == null ? JSONObject.NULL : linhas.getTimestamp( campo ).toInstant().toString();
	}

	private String nomeUsuario( Conexao conexao, UUID idUsuario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select coalesce(nullif(btrim(pessoa.DS_NOME_SOCIAL), ''), pessoa.DS_NOME_PESSOA) from Cadastro.USUARIOS_SISTEMA u join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA where u.ID_USUARIO_SISTEMA = ?" ) ) {
			consulta.setObject( 1, idUsuario );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next() ? linha.getString( 1 ) : "outro participante"; }
		}
	}
}
