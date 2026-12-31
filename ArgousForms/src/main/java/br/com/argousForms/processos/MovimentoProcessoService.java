package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaEncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaResponsavelNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoAssinaturaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoDocumentoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoSuspensaoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelAtualNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelOpcaoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelValorNegocio;
import br.com.argousForms.model.persistencia.processos.Processo;
import br.com.argousForms.model.persistencia.processos.ProcessoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoAssinatura;
import br.com.argousForms.model.persistencia.processos.ProcessoAssinaturaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoDocumento;
import br.com.argousForms.model.persistencia.processos.ProcessoDocumentoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapa;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaEncaminhamento;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavel;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavelLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoSuspensao;
import br.com.argousForms.model.persistencia.processos.ProcessoSuspensaoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelAtual;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelAtualLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelOpcao;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelValor;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelValorLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

/** Mudanças de responsabilidade e suspensão das etapas de um Processo. */
public final class MovimentoProcessoService {

	public JSONObject devolver( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, String motivo ) throws Exception {

		String descricao = motivoObrigatorio( motivo );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				Contexto contexto = contexto( conexao, idEtapa );
				exigirResponsavel( usuario, contexto );
				Destino anterior = etapaAnterior( conexao, idEtapa );
				if( anterior != null && anterior.concentrador() ) throw new ArgousFormsApiException( 409, "DEVOLUCAO_PARALELO", "A devolução após um concentrador ainda não está disponível." );
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				encerrarResponsabilidade( conexao, idEtapa, agora, "V", descricao );
				fecharEtapa( conexao, idEtapa, agora );
				if( anterior == null ) {
					Processo processo = ProcessoLocalizador.buscaProcesso( conexao, contexto.idProcesso() );
					processo.setTpSituacao( "C" );
					processo.setTpResultado( "C" );
					processo.setDsResultado( descricao );
					processo.setDtEncerramento( agora );
					new ProcessoNegocio( conexao, processo ).altera();
					ForumProcessoService.registrar( conexao, contexto.idProcesso(), usuario.idUsuario(), "A", usuario.nome() + " devolveu a primeira etapa; processo cancelado: " + descricao, null );
					new NotificacoesService().processoCancelado( conexao, contexto.idProcesso(), usuario.idUsuario(), descricao );
					conexao.commit();
					return new JSONObject().put( "idProcesso", contexto.idProcesso().toString() ).put( "situacao", "C" );
				}
				invalidarDesde( conexao, contexto.idProcesso(), anterior.idProtocoloEtapa(), anterior.disponibilizacao(), agora, usuario.idUsuario() );
				UUID nova = criarPassagem( conexao, contexto.idProcesso(), idEtapa, anterior.idProtocoloEtapa(), "V", usuario.idUsuario(), contexto.idVersao() );
				ForumProcessoService.registrar( conexao, contexto.idProcesso(), usuario.idUsuario(), "A", usuario.nome() + " devolveu à etapa " + anterior.titulo() + ": " + descricao, null );
				conexao.commit();
				return new JSONObject().put( "idProcesso", contexto.idProcesso().toString() ).put( "idEtapa", nova.toString() ).put( "situacao", "E" );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject liberar( AutenticacaoLocalService.Usuario usuario, UUID idEtapa ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				Contexto contexto = contexto( conexao, idEtapa );
				exigirResponsavel( usuario, contexto );
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				encerrarResponsabilidade( conexao, idEtapa, agora, "D", null );
				ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
				etapa.setIdUsuarioResponsavel( null );
				etapa.setTpSituacao( "D" );
				new ProcessoEtapaNegocio( conexao, etapa ).altera();
				ForumProcessoService.registrar( conexao, contexto.idProcesso(), usuario.idUsuario(), "A", "Etapa liberada para a fila: " + contexto.titulo() + ".", null );
				new NotificacoesService().etapaDisponivel( conexao, contexto.idProcesso(), idEtapa, contexto.idProtocoloEtapa(), contexto.idVersao(), usuario.idUsuario(), contexto.titulo() );
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "situacao", "D" );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject suspender( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, String motivo ) throws Exception {

		String descricao = motivoObrigatorio( motivo );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				Contexto contexto = contexto( conexao, idEtapa );
				exigirResponsavel( usuario, contexto );
				ProcessoSuspensao suspensao = new ProcessoSuspensao();
				suspensao.setIdSuspensao( UUID.randomUUID() );
				suspensao.setIdProcesso( contexto.idProcesso() );
				suspensao.setIdProcessoEtapa( idEtapa );
				suspensao.setIdUsuarioSuspendeu( usuario.idUsuario() );
				suspensao.setDsMotivo( descricao );
				suspensao.setDtSuspensao( new QtData( Instant.now().toEpochMilli() ) );
				new ProcessoSuspensaoNegocio( conexao, suspensao ).insere();
				ForumProcessoService.registrar( conexao, contexto.idProcesso(), usuario.idUsuario(), "A", usuario.nome() + " suspendeu o processo: " + descricao, null );
				new NotificacoesService().processoSuspenso( conexao, contexto.idProcesso(), idEtapa, contexto.idGestor(), usuario.idUsuario(), descricao );
				conexao.commit();
				return new JSONObject().put( "idProcesso", contexto.idProcesso().toString() ).put( "situacao", "S" );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject decidirSuspensao( AutenticacaoLocalService.Usuario usuario, UUID idProcesso, String desfecho,
		String motivo, UUID idEtapaRetorno ) throws Exception {

		String descricao = motivoObrigatorio( motivo );
		if( !( "R".equals( desfecho ) || "V".equals( desfecho ) || "C".equals( desfecho ) ) ) throw new ArgousFormsApiException( 400, "DESFECHO_INVALIDO", "Escolha retomar, retornar ou cancelar." );
		if( "V".equals( desfecho ) != ( idEtapaRetorno != null ) ) throw new ArgousFormsApiException( 400, "ETAPA_RETORNO_INVALIDA", "Informe uma etapa de retorno somente ao retornar." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idSuspensao;
				UUID idEtapaOrigem;
				Instant inicio;
				UUID idVersao;
				String sql = "select s.ID_SUSPENSAO, s.ID_PROCESSO_ETAPA, s.DT_SUSPENSAO, p.ID_PROTOCOLO_VERSAO "
					+ "from Processos.PROCESSO_SUSPENSOES s join Processos.PROCESSOS p on p.ID_PROCESSO = s.ID_PROCESSO "
					+ "where s.ID_PROCESSO = ? and s.DT_DESFECHO is null and p.ID_USUARIO_GESTOR = ? and p.TP_SITUACAO = 'S' for update of s, p";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idProcesso );
					consulta.setObject( 2, usuario.idUsuario() );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 403, "SUSPENSAO_SEM_ACESSO", "Somente o gestor atual pode decidir uma suspensão aberta." );
						idSuspensao = linha.getObject( 1, UUID.class );
						idEtapaOrigem = linha.getObject( 2, UUID.class );
						inicio = linha.getTimestamp( 3 ).toInstant();
						idVersao = linha.getObject( 4, UUID.class );
					}
				}
				Instant instante = Instant.now();
				if( "V".equals( desfecho ) ) {
					String percorrida = "select 1 from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and ID_PROTOCOLO_ETAPA = ? and DT_FINALIZACAO is not null";
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( percorrida ) ) {
						consulta.setObject( 1, idProcesso );
						consulta.setObject( 2, idEtapaRetorno );
						try ( ResultSet linha = consulta.executeQuery() ) {
							if( !linha.next() ) throw new ArgousFormsApiException( 409, "ETAPA_NAO_PERCORRIDA", "O retorno exige uma etapa já percorrida." );
						}
					}
				}
				ProcessoSuspensao suspensao = ProcessoSuspensaoLocalizador.buscaProcessoSuspensao( conexao, idSuspensao );
				suspensao.setTpDesfecho( desfecho );
				suspensao.setIdUsuarioGestor( usuario.idUsuario() );
				suspensao.setDsMotivoDesfecho( descricao );
				suspensao.setIdProtocoloEtapaRetorno( idEtapaRetorno );
				suspensao.setDtDesfecho( new QtData( instante.toEpochMilli() ) );
				new ProcessoSuspensaoNegocio( conexao, suspensao ).altera();
				new NotificacoesService().suspensaoDecidida( conexao, idProcesso, usuario.idUsuario(), desfecho, descricao );
				if( "R".equals( desfecho ) ) estenderPrazos( conexao, idProcesso, Duration.between( inicio, instante ).toMillis() );
				if( "V".equals( desfecho ) ) {
					Instant corte = ultimaDisponibilizacao( conexao, idProcesso, idEtapaRetorno );
					invalidarDesde( conexao, idProcesso, idEtapaRetorno, corte, new QtData( instante.toEpochMilli() ), usuario.idUsuario() );
					encerrarEtapasAbertas( conexao, idProcesso, descricao, new QtData( instante.toEpochMilli() ) );
					criarPassagem( conexao, idProcesso, idEtapaOrigem, idEtapaRetorno, "R", usuario.idUsuario(), idVersao );
				}
				ForumProcessoService.registrar( conexao, idProcesso, usuario.idUsuario(), "A", "Gestor decidiu a suspensão (" + desfecho + "): " + descricao, null );
				if( "C".equals( desfecho ) ) new NotificacoesService().processoCancelado( conexao, idProcesso, usuario.idUsuario(), descricao );
				conexao.commit();
				return new JSONObject().put( "idProcesso", idProcesso.toString() ).put( "desfecho", desfecho ).put( "situacao", "C".equals( desfecho ) ? "C" : "E" );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private Destino etapaAnterior( Conexao conexao, UUID idEtapa ) throws Exception {

		String sql = "select e.ID_PROTOCOLO_ETAPA, p.DS_TITULO, p.TP_BLOCO, e.DT_DISPONIBILIZACAO "
			+ "from Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS m "
			+ "join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = m.ID_PROCESSO_ETAPA_ORIGEM "
			+ "join Processos.PROTOCOLOS_ETAPAS p on p.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "where m.ID_PROCESSO_ETAPA = ? order by m.DT_INCLUSAO desc limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				return linha.next() ? new Destino( linha.getObject( 1, UUID.class ), linha.getString( 2 ), "J".equals( linha.getString( 3 ) ), linha.getTimestamp( 4 ).toInstant() ) : null;
			}
		}
	}

	private Instant ultimaDisponibilizacao( Conexao conexao, UUID idProcesso, UUID idProtocoloEtapa ) throws Exception {

		String sql = "select max(DT_DISPONIBILIZACAO) from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and ID_PROTOCOLO_ETAPA = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idProtocoloEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() || linha.getTimestamp( 1 ) == null ) throw new ArgousFormsApiException( 409, "ETAPA_NAO_PERCORRIDA", "A etapa de retorno não foi percorrida." );
				return linha.getTimestamp( 1 ).toInstant();
			}
		}
	}

	private UUID criarPassagem( Conexao conexao, UUID idProcesso, UUID idOrigem, UUID idDestino,
		String movimento, UUID ator, UUID idVersao ) throws Exception {

		int numero;
		String titulo;
		String sql = "select coalesce(max(e.NR_PASSAGEM), 0) + 1, max(p.DS_TITULO) from Processos.PROTOCOLOS_ETAPAS p "
			+ "left join Processos.PROCESSO_ETAPAS e on e.ID_PROTOCOLO_ETAPA = p.ID_PROTOCOLO_ETAPA and e.ID_PROCESSO = ? where p.ID_PROTOCOLO_ETAPA = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idDestino );
			try ( ResultSet linha = consulta.executeQuery() ) {
				linha.next();
				numero = linha.getInt( 1 );
				titulo = linha.getString( 2 );
			}
		}
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProcessoEtapa etapa = new ProcessoEtapa();
		etapa.setIdProcessoEtapa( UUID.randomUUID() );
		etapa.setIdProcesso( idProcesso );
		etapa.setIdProtocoloEtapa( idDestino );
		etapa.setNrPassagem( numero );
		etapa.setTpSituacao( "D" );
		etapa.setDtDisponibilizacao( agora );
		new ProcessoEtapaNegocio( conexao, etapa ).insere();
		copiarValoresAnteriores( conexao, idProcesso, idDestino, etapa.getIdProcessoEtapa() );
		ProcessoEtapaEncaminhamento passagem = new ProcessoEtapaEncaminhamento();
		passagem.setIdProcessoEtapaEncaminhamento( UUID.randomUUID() );
		passagem.setIdProcesso( idProcesso );
		passagem.setIdProcessoEtapaOrigem( idOrigem );
		passagem.setIdProtocoloEtapaDestino( idDestino );
		passagem.setIdProcessoEtapa( etapa.getIdProcessoEtapa() );
		passagem.setNrPassagemDestino( numero );
		passagem.setTpMovimento( movimento );
		passagem.setDtInclusao( agora );
		new ProcessoEtapaEncaminhamentoNegocio( conexao, passagem ).insere();
		new DirecionamentoEtapaService().fotografar( conexao, idProcesso, idDestino, passagem.getIdProcessoEtapaEncaminhamento() );
		new NotificacoesService().etapaDisponivel( conexao, idProcesso, etapa.getIdProcessoEtapa(), idDestino, idVersao, ator, titulo );
		return etapa.getIdProcessoEtapa();
	}

	private void fecharEtapa( Conexao conexao, UUID idEtapa, QtData agora ) throws Exception {

		ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
		etapa.setIdUsuarioResponsavel( null );
		etapa.setTpSituacao( "F" );
		etapa.setDtFinalizacao( agora );
		new ProcessoEtapaNegocio( conexao, etapa ).altera();
	}

	private void copiarValoresAnteriores( Conexao conexao, UUID idProcesso, UUID idProtocoloEtapa, UUID novaEtapa ) throws Exception {

		UUID anterior = null;
		String ultima = "select ID_PROCESSO_ETAPA from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and ID_PROTOCOLO_ETAPA = ? "
			+ "and ID_PROCESSO_ETAPA <> ? order by NR_PASSAGEM desc limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( ultima ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idProtocoloEtapa );
			consulta.setObject( 3, novaEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) anterior = linha.getObject( 1, UUID.class ); }
		}
		if( anterior == null ) return;
		String campos = "select fv.ID_VARIAVEL from Processos.PROTOCOLOS_ETAPAS e "
			+ "join Processos.FORMULARIO_VARIAVEIS fv on fv.ID_FORMULARIO = e.ID_FORMULARIO "
			+ "where e.ID_PROTOCOLO_ETAPA = ? and fv.TP_ACESSO = 'E'";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( campos ) ) {
			consulta.setObject( 1, idProtocoloEtapa );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idVariavel = linhas.getObject( 1, UUID.class );
					ProcessoVariavelAtual atual = ProcessoVariavelAtualLocalizador.buscaProcessoVariavelAtual( conexao, idProcesso, idVariavel );
					ProcessoVariavelValor origem = ProcessoVariavelValorLocalizador.buscaProcessoVariavelValor( conexao, anterior, idVariavel );
					if( origem == null ) {
						if( atual != null ) new ProcessoVariavelAtualNegocio( conexao, atual ).exclui();
						continue;
					}
					ProcessoVariavelValor copia = new ProcessoVariavelValor();
					copia.setIdProcessoEtapa( novaEtapa );
					copia.setIdVariavel( idVariavel );
					copia.setVlTexto( origem.getVlTexto() );
					copia.setVlInteiro( origem.getVlInteiro() );
					copia.setVlDecimal( origem.getVlDecimal() );
					copia.setCdMoeda( origem.getCdMoeda() );
					copia.setCdValorMonetario( origem.getCdValorMonetario() );
					copia.setVlBooleano( origem.getVlBooleano() );
					copia.setCdOpcao( origem.getCdOpcao() );
					copia.setVlData( origem.getVlData() );
					copia.setVlHora( origem.getVlHora() );
					copia.setVlDataHora( origem.getVlDataHora() );
					copia.setDtUltimaGravacao( origem.getDtUltimaGravacao() );
					copia.setIdUsuarioUltimaGravacao( origem.getIdUsuarioUltimaGravacao() );
					new ProcessoVariavelValorNegocio( conexao, copia ).insere();
					copiarOpcoes( conexao, anterior, novaEtapa, idVariavel );
					if( atual == null ) {
						atual = new ProcessoVariavelAtual();
						atual.setIdProcesso( idProcesso );
						atual.setIdVariavel( idVariavel );
						atual.setIdProcessoEtapa( novaEtapa );
						new ProcessoVariavelAtualNegocio( conexao, atual ).insere();
					} else {
						atual.setIdProcessoEtapa( novaEtapa );
						new ProcessoVariavelAtualNegocio( conexao, atual ).altera();
					}
				}
			}
		}
	}

	private void copiarOpcoes( Conexao conexao, UUID anterior, UUID novaEtapa, UUID idVariavel ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, anterior );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProcessoVariavelOpcao copia = new ProcessoVariavelOpcao();
					copia.setIdProcessoEtapa( novaEtapa );
					copia.setIdVariavel( idVariavel );
					copia.setCdOpcao( linhas.getString( 1 ) );
					new ProcessoVariavelOpcaoNegocio( conexao, copia ).insere();
				}
			}
		}
	}

	private void encerrarEtapasAbertas( Conexao conexao, UUID idProcesso, String motivo, QtData agora ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROCESSO_ETAPA, ID_USUARIO_RESPONSAVEL from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and TP_SITUACAO <> 'F'" ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idEtapa = linhas.getObject( 1, UUID.class );
					if( linhas.getObject( 2 ) != null ) encerrarResponsabilidade( conexao, idEtapa, agora, "V", motivo );
					fecharEtapa( conexao, idEtapa, agora );
				}
			}
		}
	}

	private void invalidarDesde( Conexao conexao, UUID idProcesso, UUID idDestino, Instant corte, QtData agora, UUID ator ) throws Exception {

		Map<UUID, Set<String>> assinantes = new HashMap<>();
		String assinaturas = "select a.ID_PROCESSO_ASSINATURA, a.ID_USUARIO_SISTEMA, d.DS_TITULO from Processos.PROCESSO_ASSINATURAS a "
			+ "join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = a.ID_PROCESSO_ETAPA "
			+ "join Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS s on s.ID_ASSINATURA = a.ID_ASSINATURA "
			+ "join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = s.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = v.ID_PROTOCOLO_DOCUMENTO "
			+ "where a.ID_PROCESSO = ? and e.DT_DISPONIBILIZACAO >= ? and a.DT_INVALIDACAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( assinaturas ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setTimestamp( 2, Timestamp.from( corte ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					if( linhas.getObject( 2 ) != null ) assinantes.computeIfAbsent( linhas.getObject( 2, UUID.class ), chave -> new HashSet<>() ).add( linhas.getString( 3 ) );
					ProcessoAssinatura assinatura = ProcessoAssinaturaLocalizador.buscaProcessoAssinatura( conexao, linhas.getObject( 1, UUID.class ) );
					assinatura.setDtInvalidacao( agora );
					new ProcessoAssinaturaNegocio( conexao, assinatura ).altera();
				}
			}
		}
		new NotificacoesService().assinaturasInvalidadas( conexao, idProcesso, idDestino, ator, assinantes );
		new NotificacoesService().etapasReabertas( conexao, idProcesso, idDestino, corte, ator, assinantes.keySet() );
		String documentos = "select d.ID_PROCESSO_DOCUMENTO from Processos.PROCESSO_DOCUMENTO d "
			+ "join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = d.ID_PROCESSO_ETAPA "
			+ "where d.ID_PROCESSO = ? and e.DT_DISPONIBILIZACAO >= ? and d.DT_INVALIDACAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( documentos ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setTimestamp( 2, Timestamp.from( corte ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProcessoDocumento documento = ProcessoDocumentoLocalizador.buscaProcessoDocumento( conexao, linhas.getObject( 1, UUID.class ) );
					documento.setDtInvalidacao( agora );
					documento.setTpSituacao( "I" );
					new ProcessoDocumentoNegocio( conexao, documento ).altera();
				}
			}
		}
	}

	private void estenderPrazos( Conexao conexao, UUID idProcesso, long milissegundos ) throws Exception {

		String sql = "select ID_PROCESSO_ETAPA, DT_LIMITE, DT_LIMITE_SUBSTITUTO from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and TP_SITUACAO <> 'F' and DT_LIMITE is not null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, linhas.getObject( 1, UUID.class ) );
					etapa.setDtLimite( new QtData( linhas.getTimestamp( 2 ).toInstant().plusMillis( milissegundos ).toEpochMilli() ) );
				if( linhas.getTimestamp( 3 ) != null ) etapa.setDtLimiteSubstituto( new QtData( linhas.getTimestamp( 3 ).toInstant().plusMillis( milissegundos ).toEpochMilli() ) );

					new ProcessoEtapaNegocio( conexao, etapa ).altera();
				}
			}
		}
	}

	private Contexto contexto( Conexao conexao, UUID idEtapa ) throws Exception {

		String sql = "select e.ID_PROCESSO, e.ID_PROTOCOLO_ETAPA, e.ID_USUARIO_RESPONSAVEL, e.TP_SITUACAO, "
			+ "p.TP_SITUACAO as PROCESSO_SITUACAO, p.ID_USUARIO_GESTOR, p.ID_PROTOCOLO_VERSAO, pe.DS_TITULO "
			+ "from Processos.PROCESSO_ETAPAS e join Processos.PROCESSOS p on p.ID_PROCESSO = e.ID_PROCESSO "
			+ "join Processos.PROTOCOLOS_ETAPAS pe on pe.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "where e.ID_PROCESSO_ETAPA = ? for update of e, p";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "ETAPA_NAO_ENCONTRADA", "Etapa não encontrada." );
				return new Contexto( linha.getObject( 1, UUID.class ), linha.getObject( 2, UUID.class ), linha.getObject( 3, UUID.class ), linha.getString( 4 ),
					linha.getString( 5 ), linha.getObject( 6, UUID.class ), linha.getObject( 7, UUID.class ), linha.getString( 8 ) );
			}
		}
	}

	private void exigirResponsavel( AutenticacaoLocalService.Usuario usuario, Contexto contexto ) throws ArgousFormsApiException {

		if( "S".equals( contexto.situacaoProcesso() ) ) throw new ArgousFormsApiException( 409, "PROCESSO_SUSPENSO", "O processo está suspenso. Aguarde a decisão do gestor." );
		if( !"E".equals( contexto.situacaoProcesso() ) || "D".equals( contexto.situacaoEtapa() ) || "F".equals( contexto.situacaoEtapa() )
			|| !usuario.idUsuario().equals( contexto.idResponsavel() ) ) {
			throw new ArgousFormsApiException( 403, "ETAPA_SEM_ACESSO", "Somente o responsável atual pode executar esta ação." );
		}
	}

	private void encerrarResponsabilidade( Conexao conexao, UUID idEtapa, QtData agora, String tipo, String observacao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_RESPONSAVEL from Processos.PROCESSO_ETAPA_RESPONSAVEIS where ID_PROCESSO_ETAPA = ? and DT_FIM is null" ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "RESPONSABILIDADE_AUSENTE", "A etapa não possui responsabilidade vigente." );
				ProcessoEtapaResponsavel responsavel = ProcessoEtapaResponsavelLocalizador.buscaProcessoEtapaResponsavel( conexao, linha.getObject( 1, UUID.class ) );
				responsavel.setDtFim( agora );
				responsavel.setTpFim( tipo );
				responsavel.setDsObservacoes( observacao );
				new ProcessoEtapaResponsavelNegocio( conexao, responsavel ).altera();
			}
		}
	}

	private String motivoObrigatorio( String motivo ) throws ArgousFormsApiException {

		String descricao = motivo == null ? "" : motivo.strip();
		if( descricao.isEmpty() ) throw new ArgousFormsApiException( 400, "MOTIVO_OBRIGATORIO", "Informe o motivo." );
		return descricao;
	}

	private record Contexto( UUID idProcesso, UUID idProtocoloEtapa, UUID idResponsavel, String situacaoEtapa,
		String situacaoProcesso, UUID idGestor, UUID idVersao, String titulo ) {}

	private record Destino( UUID idProtocoloEtapa, String titulo, boolean concentrador, Instant disponibilizacao ) {}
}
