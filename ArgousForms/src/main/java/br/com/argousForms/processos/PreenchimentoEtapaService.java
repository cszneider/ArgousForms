package br.com.argousForms.processos;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.ServletContext;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.MongoArmazenamento;
import br.com.argousForms.integracao.IntegracaoService;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaEncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoEtapaResponsavelNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelAtualNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelOpcaoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoVariavelValorNegocio;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapa;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaEncaminhamento;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavel;
import br.com.argousForms.model.persistencia.processos.ProcessoEtapaResponsavelLocalizador;
import br.com.argousForms.model.persistencia.processos.Processo;
import br.com.argousForms.model.persistencia.processos.ProcessoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelAtual;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelOpcao;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelValor;
import br.com.argousForms.model.persistencia.processos.ProcessoVariavelValorLocalizador;
import br.com.argousForms.protocolos.DefinicaoVariavelTexto;
import br.com.argousForms.protocolos.OpcoesVariavel;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class PreenchimentoEtapaService {

	private static final Logger LOG = Logger.getLogger( PreenchimentoEtapaService.class.getName() );
	private final ProcessosService processos = new ProcessosService();

	private String tituloDestino( Conexao conexao, UUID idEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_TITULO from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next() ? linha.getString( 1 ) : "Etapa"; }
		}
	}

	private int proximaPassagem( Conexao conexao, UUID idProcesso, UUID idProtocoloEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select coalesce(max(NR_PASSAGEM), 0) + 1 from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idProtocoloEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); return linha.getInt( 1 ); }
		}
	}

	public JSONObject consultar( AutenticacaoLocalService.Usuario usuario, UUID idEtapa ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			JSONObject etapa = etapa( conexao, idEtapa );
			boolean responsavel = usuario.idUsuario().toString().equals( etapa.optString( "responsavel" ) );
			boolean disponivel = elegivel( conexao, usuario, etapa );
			if( !responsavel && !disponivel ) throw new ArgousFormsApiException( 403, "ETAPA_SEM_ACESSO", "Esta etapa não está disponível para seu usuário." );
			boolean emExecucao = "E".equals( etapa.getString( "situacaoProcesso" ) );
			etapa.put( "podeAssumir", emExecucao && disponivel ).put( "podeEditar", emExecucao && responsavel && ( "I".equals( etapa.getString( "situacao" ) ) || "P".equals( etapa.getString( "situacao" ) ) || "S".equals( etapa.getString( "situacao" ) ) ) );
			complementarMovimento( conexao, etapa, responsavel && emExecucao );
			JSONArray assinaturas = new JSONArray();
			String sql = "select a.ID_ASSINATURA, a.DS_ROTULO, a.TP_NIVEL, a.TP_CONFIRMACAO from Processos.PROTOCOLO_ETAPA_ASSINATURAS ea "
				+ "join Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a on a.ID_ASSINATURA = ea.ID_ASSINATURA where ea.ID_PROTOCOLO_ETAPA = ? order by a.NR_ORDEM";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setObject( 1, UUID.fromString( etapa.getString( "idProtocoloEtapa" ) ) );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) assinaturas.put( new JSONObject().put( "idAssinatura", linhas.getObject( 1, UUID.class ).toString() )
						.put( "rotulo", linhas.getString( 2 ) ).put( "nivel", linhas.getString( 3 ) ).put( "confirmacao", linhas.getString( 4 ) ) );
				}
			}
			etapa.put( "assinaturas", assinaturas );
			if( assinaturas.length() > 0 ) etapa.put( "avisoAssinatura", AssinaturaProcessoService.AVISO ).put( "versaoAvisoAssinatura", AssinaturaProcessoService.VERSAO_AVISO );
			return etapa;
		}
	}

	private void complementarMovimento( Conexao conexao, JSONObject etapa, boolean responsavel ) throws Exception {

		boolean aberta = !"F".equals( etapa.getString( "situacao" ) ) && !"D".equals( etapa.getString( "situacao" ) );
		String sql = "select m.TP_MOVIMENTO, m.ID_PROCESSO_ETAPA_ORIGEM, origem.DS_TITULO, origem.TP_BLOCO, "
			+ "coalesce(nullif(btrim(pessoa.DS_NOME_SOCIAL), ''), pessoa.DS_NOME_PESSOA), r.DS_OBSERVACOES, r.DT_FIM "
			+ "from Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS m "
			+ "left join Processos.PROCESSO_ETAPAS anterior on anterior.ID_PROCESSO_ETAPA = m.ID_PROCESSO_ETAPA_ORIGEM "
			+ "left join Processos.PROTOCOLOS_ETAPAS origem on origem.ID_PROTOCOLO_ETAPA = anterior.ID_PROTOCOLO_ETAPA "
			+ "left join lateral (select h.ID_USUARIO_SISTEMA, h.DS_OBSERVACOES, h.DT_FIM from Processos.PROCESSO_ETAPA_RESPONSAVEIS h where h.ID_PROCESSO_ETAPA = m.ID_PROCESSO_ETAPA_ORIGEM and h.TP_FIM = 'V' order by h.DT_FIM desc limit 1) r on true "
			+ "left join Cadastro.USUARIOS_SISTEMA u on u.ID_USUARIO_SISTEMA = r.ID_USUARIO_SISTEMA "
			+ "left join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA "
			+ "where m.ID_PROCESSO_ETAPA = ? order by m.DT_INCLUSAO desc limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( etapa.getString( "id" ) ) );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) return;
				boolean primeira = linha.getObject( 2 ) == null;
				boolean concentrador = "J".equals( linha.getString( 4 ) );
				etapa.put( "primeiraEtapa", primeira );
				etapa.put( "podeDevolver", responsavel && aberta && !concentrador );
				etapa.put( "podeLiberar", responsavel && aberta );
				etapa.put( "podeSuspender", responsavel && aberta );
				if( !primeira && !concentrador ) etapa.put( "etapaAnterior", new JSONObject().put( "titulo", linha.getString( 3 ) ) );
				if( "V".equals( linha.getString( 1 ) ) ) etapa.put( "devolucao", new JSONObject()
					.put( "por", linha.getString( 5 ) == null ? JSONObject.NULL : linha.getString( 5 ) )
					.put( "motivo", linha.getString( 6 ) == null ? "" : linha.getString( 6 ) )
					.put( "data", linha.getTimestamp( 7 ) == null ? JSONObject.NULL : linha.getTimestamp( 7 ).toInstant().toString() ) );
			}
		}
		String historico = "select coalesce(nullif(btrim(pessoa.DS_NOME_SOCIAL), ''), pessoa.DS_NOME_PESSOA) from Processos.PROCESSO_ETAPA_RESPONSAVEIS r "
			+ "join Processos.PROCESSO_ETAPAS anterior on anterior.ID_PROCESSO_ETAPA = r.ID_PROCESSO_ETAPA "
			+ "join Cadastro.USUARIOS_SISTEMA u on u.ID_USUARIO_SISTEMA = r.ID_USUARIO_SISTEMA "
			+ "join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA "
			+ "where anterior.ID_PROCESSO = ? and anterior.ID_PROTOCOLO_ETAPA = ? and anterior.ID_PROCESSO_ETAPA <> ? "
			+ "order by r.DT_INICIO desc limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( historico ) ) {
			consulta.setObject( 1, UUID.fromString( etapa.getString( "idProcesso" ) ) );
			consulta.setObject( 2, UUID.fromString( etapa.getString( "idProtocoloEtapa" ) ) );
			consulta.setObject( 3, UUID.fromString( etapa.getString( "id" ) ) );
			try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) etapa.put( "executadaAntesPor", linha.getString( 1 ) ); }
		}
	}

	public JSONObject consultarDadoErp( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idEtapa, String codigo, JSONObject parametros ) throws Exception {

		JSONObject etapa = consultar( usuario, idEtapa );
		if( !etapa.getBoolean( "podeEditar" ) ) throw new ArgousFormsApiException( 403, "ETAPA_SEM_EDICAO", "Esta etapa não está disponível para edição." );
		if( parametros == null || parametros.length() != 1 ) throw new ArgousFormsApiException( 400, "CONSULTA_ERP_INVALIDA", "Informe somente a chave da consulta." );
		String codigoChave = String.valueOf( parametros.keys().next() );
		String chave = parametros.optString( codigoChave, "" ).strip();
		if( chave.isEmpty() || chave.length() > 255 ) throw new ArgousFormsApiException( 400, "CHAVE_ERP_INVALIDA", "Informe uma chave de até 255 caracteres." );
		JSONArray campos = etapa.getJSONArray( "campos" );
		boolean configurada = false;
		for( int i = 0; i < campos.length(); i++ ) {
			JSONObject campo = campos.getJSONObject( i );
			JSONObject erp = campo.getJSONObject( "definicao" ).optJSONObject( "erp" );
			if( erp == null || !codigo.equals( erp.optString( "consulta" ) ) ) continue;
			String idChave = erp.optString( "idVariavelChave" );
			for( int j = 0; j < campos.length(); j++ ) {
				JSONObject origem = campos.getJSONObject( j );
				if( idChave.equals( origem.getString( "id" ) ) && codigoChave.equals( origem.getString( "codigo" ) ) ) configurada = true;
			}
		}
		if( !configurada ) throw new ArgousFormsApiException( 403, "CONSULTA_ERP_NAO_CONFIGURADA", "Esta consulta não está configurada para a etapa." );
		UUID idProtocolo;
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, UUID.fromString( etapa.getString( "idVersao" ) ) );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo não encontrado." );
				idProtocolo = linha.getObject( 1, UUID.class );
			}
		}
		try {
			JSONObject resposta = new IntegracaoService().consultarDadoErp( usuario, contexto, idProtocolo, UUID.fromString( etapa.getString( "idProcesso" ) ), codigo, new JSONObject().put( codigoChave, chave ) );
			persistirDadoErp( usuario, idEtapa, codigo, codigoChave, chave, resposta.optBoolean( "status" ) ? resposta.getJSONObject( "dados" ) : null );
			if( !resposta.optBoolean( "status" ) ) throw new ArgousFormsApiException( 404, "NAO_ENCONTRADO", "Não encontrado no ERP." );
			return resposta;
		} catch ( ArgousFormsApiException e ) {
			if( e.getStatusHttp() >= 500 ) throw new ArgousFormsApiException( 503, "ERP_INDISPONIVEL", "ERP indisponível, tente de novo." );
			throw e;
		}
	}

	private void persistirDadoErp( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, String codigo, String codigoChave, String chave, JSONObject resposta ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				bloquearEtapa( conexao, idEtapa );
				JSONObject etapa = etapa( conexao, idEtapa );
				exigirEmExecucao( etapa );
				if( !usuario.idUsuario().toString().equals( etapa.optString( "responsavel" ) ) || !( "I".equals( etapa.getString( "situacao" ) ) || "P".equals( etapa.getString( "situacao" ) ) || "S".equals( etapa.getString( "situacao" ) ) ) ) {
					throw new ArgousFormsApiException( 403, "ETAPA_SEM_EDICAO", "Esta etapa não está disponível para edição." );
				}
				JSONArray campos = etapa.getJSONArray( "campos" );
				JSONObject campoChave = null;
				for( int i = 0; i < campos.length(); i++ ) {
					JSONObject campo = campos.getJSONObject( i );
					if( codigoChave.equals( campo.getString( "codigo" ) ) ) campoChave = campo;
				}
				if( campoChave == null || !"E".equals( campoChave.getString( "acesso" ) ) ) throw new ArgousFormsApiException( 403, "CHAVE_ERP_INVALIDA", "O campo da chave não está disponível para edição." );
				persistirValorInterno( conexao, usuario, etapa, campoChave, chave );
				for( int i = 0; i < campos.length(); i++ ) {
					JSONObject campo = campos.getJSONObject( i );
					JSONObject erp = campo.getJSONObject( "definicao" ).optJSONObject( "erp" );
					if( erp == null || !codigo.equals( erp.optString( "consulta" ) ) || !campoChave.getString( "id" ).equals( erp.optString( "idVariavelChave" ) ) ) continue;
					Object valor = resposta == null ? null : valorNoCaminho( resposta, erp.optString( "caminho", "" ) );
					persistirValorInterno( conexao, usuario, etapa, campo, valor );
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private Object valorNoCaminho( JSONObject dados, String caminho ) {

		Object atual = dados;
		for( String parte : caminho.split( "\\." ) ) {
			if( parte.isBlank() || !( atual instanceof JSONObject objeto ) ) return null;
			atual = objeto.opt( parte );
		}
		return atual == JSONObject.NULL ? null : atual;
	}

	private void persistirValorInterno( Conexao conexao, AutenticacaoLocalService.Usuario usuario, JSONObject etapa, JSONObject campo, Object informado ) throws Exception {

		UUID idEtapa = UUID.fromString( etapa.getString( "id" ) );
		UUID idProcesso = UUID.fromString( etapa.getString( "idProcesso" ) );
		UUID idVariavel = UUID.fromString( campo.getString( "id" ) );
		ProcessoVariavelValor valor = ProcessoVariavelValorLocalizador.buscaProcessoVariavelValor( conexao, idEtapa, idVariavel );
		boolean novo = valor == null;
		if( novo ) {
			valor = new ProcessoVariavelValor();
			valor.setIdProcessoEtapa( idEtapa );
			valor.setIdVariavel( idVariavel );
		}
		preencher( valor, campo.getString( "tipo" ), informado );
		valor.setDtUltimaGravacao( new QtData( Instant.now().toEpochMilli() ) );
		valor.setIdUsuarioUltimaGravacao( usuario.idUsuario() );
		if( novo ) new ProcessoVariavelValorNegocio( conexao, valor ).insere();
		else new ProcessoVariavelValorNegocio( conexao, valor ).altera();
		ProcessoVariavelAtual atual = new ProcessoVariavelAtual();
		atual.setIdProcesso( idProcesso );
		atual.setIdVariavel( idVariavel );
		atual.setIdProcessoEtapa( idEtapa );
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROCESSO_VARIAVEIS_ATUAIS where ID_PROCESSO = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( linha.next() ) new ProcessoVariavelAtualNegocio( conexao, atual ).altera();
				else new ProcessoVariavelAtualNegocio( conexao, atual ).insere();
			}
		}
	}

	private void persistirDatasDaConclusaoAtual( Conexao conexao, AutenticacaoLocalService.Usuario usuario, JSONObject etapa, Instant conclusao ) throws Exception {

		LocalDate data = conclusao.atZone( ZoneId.of( etapa.getString( "fusoHorario" ) ) ).toLocalDate();
		JSONArray campos = etapa.getJSONArray( "campos" );
		for( int i = 0; i < campos.length(); i++ ) {
			JSONObject campo = campos.getJSONObject( i );
			JSONObject origem = campo.getJSONObject( "definicao" ).optJSONObject( "origem" );
			if( origem == null || !"D".equals( campo.getString( "tipo" ) ) || !"dataAutomatica".equals( origem.optString( "tipo" ) )
				|| !"CONCLUSAO".equals( origem.optString( "base" ) ) || origem.has( "etapa" ) ) continue;
			if( "E".equals( campo.getString( "acesso" ) ) && !campo.isNull( "valor" ) ) continue;
			persistirValorInterno( conexao, usuario, etapa, campo, data.plusDays( origem.optInt( "dias", 0 ) ).toString() );
		}
	}

	public JSONObject assumir( AutenticacaoLocalService.Usuario usuario, UUID idEtapa ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				bloquearEtapa( conexao, idEtapa );
				JSONObject dados = etapa( conexao, idEtapa );
				exigirEmExecucao( dados );
				if( !elegivel( conexao, usuario, dados ) ) throw new ArgousFormsApiException( 409, "ETAPA_INDISPONIVEL", "A etapa já foi assumida ou você não é elegível." );

				QtData agora = new QtData( Instant.now().toEpochMilli() );
				ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
				etapa.setIdUsuarioResponsavel( usuario.idUsuario() );
				etapa.setDtAssumiu( agora );
				etapa.setTpSituacao( "I" );
				new ProcessoEtapaNegocio( conexao, etapa ).altera();

				ProcessoEtapaResponsavel historico = new ProcessoEtapaResponsavel();
				historico.setIdEtapaResponsavel( UUID.randomUUID() );
				historico.setIdProcessoEtapa( idEtapa );
				historico.setIdUsuarioSistema( usuario.idUsuario() );
				historico.setDtInicio( agora );
				new ProcessoEtapaResponsavelNegocio( conexao, historico ).insere();
				ForumProcessoService.registrar( conexao, UUID.fromString( dados.getString( "idProcesso" ) ), usuario.idUsuario(), "A",
					"Etapa assumida: " + dados.getString( "titulo" ) + ".", new JSONObject().put( "idEtapa", idEtapa.toString() ) );
				new NotificacoesService().etapaAssumida( conexao, idEtapa, UUID.fromString( dados.getString( "idProcesso" ) ),
					usuario.idUsuario(), dados.getString( "titulo" ) );
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}
	
	public JSONObject salvarParcial( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, JSONObject valores ) throws Exception {

		return gravar( usuario, idEtapa, valores, false );
	}

	public JSONObject salvarCompleto( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, JSONObject valores ) throws Exception {

		return gravar( usuario, idEtapa, valores, true );
	}

	public JSONObject finalizar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idEtapa ) throws Exception {

		return finalizar( usuario, contexto, idEtapa, false, null, null, null );
	}

	public JSONObject finalizar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idEtapa,
		boolean aceiteAviso, String senha, String ip, String agente ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			MongoArmazenamento mongo = null;
			List<UUID> enviados = new ArrayList<>();
			boolean commitTentado = false;
			try {
				bloquearEtapa( conexao, idEtapa );
				JSONObject dados = etapa( conexao, idEtapa );
				exigirEmExecucao( dados );
				if( !"S".equals( dados.getString( "situacao" ) ) || !usuario.idUsuario().toString().equals( dados.optString( "responsavel" ) ) ) {
					throw new ArgousFormsApiException( 409, "ETAPA_NAO_SALVA", "Salve a etapa completa antes de finalizá-la." );
				}
				UUID idProcesso = UUID.fromString( dados.getString( "idProcesso" ) );
				UUID idDestino = destinoSimples( conexao, dados );
				JSONArray documentos = documentosConfigurados( conexao, UUID.fromString( dados.getString( "idProtocoloEtapa" ) ) );
				Instant instanteConclusao = Instant.now();
				QtData agora = new QtData( instanteConclusao.toEpochMilli() );
				persistirDatasDaConclusaoAtual( conexao, usuario, dados, instanteConclusao );
				new AssinaturaProcessoService().assinar( conexao, usuario, idProcesso, idEtapa,
					UUID.fromString( dados.getString( "idProtocoloEtapa" ) ), UUID.fromString( dados.getString( "idVersao" ) ),
					instanteConclusao, aceiteAviso, senha, ip, agente );
				if( documentos.length() > 0 ) {
					mongo = new MongoArmazenamento( contexto );
					mongo.verificar();
					new DocumentoPdfProcessoService().gerar( conexao, mongo, contexto, usuario.idUsuario(), idProcesso, idEtapa,
						UUID.fromString( dados.getString( "idVersao" ) ), documentos, enviados );
				}
				ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
				etapa.setTpSituacao( "F" );
				etapa.setDtFinalizacao( agora );
				etapa.setIdUsuarioResponsavel( null );
				new ProcessoEtapaNegocio( conexao, etapa ).altera();
				encerrarResponsabilidade( conexao, idEtapa, agora );

				Processo processo = ProcessoLocalizador.buscaProcesso( conexao, idProcesso );
				if( idDestino == null ) {
					if( possuiOutraEtapaAberta( conexao, idProcesso, idEtapa ) ) throw fluxoAindaNaoExecutavel();
					String resultadoPadrao = resultadoPadrao( conexao, UUID.fromString( dados.getString( "idProtocoloEtapa" ) ) );
					if( gestorFinaliza( conexao, UUID.fromString( dados.getString( "idVersao" ) ) ) ) {
						processo.setTpSituacao( "A" );
						processo.setTpResultado( resultadoPadrao );
						new NotificacoesService().aguardaConclusao( conexao, idProcesso, idEtapa, processo.getIdUsuarioGestor(), usuario.idUsuario() );
					} else {
						processo.setTpSituacao( "F" );
						processo.setTpResultado( resultadoPadrao );
						if( "N".equals( resultadoPadrao ) ) processo.setDsResultado( "Resultado negativo definido pelo Protocolo para esta etapa final." );
						processo.setDtEncerramento( agora );
						ForumProcessoService.registrar( conexao, idProcesso, usuario.idUsuario(), "A", "Processo concluído automaticamente após a última etapa.", null );
						new NotificacoesService().processoConcluido( conexao, idProcesso, usuario.idUsuario() );
					}
				} else {
					int numeroPassagem = proximaPassagem( conexao, idProcesso, idDestino );
					ProcessoEtapa proxima = new ProcessoEtapa();
					proxima.setIdProcessoEtapa( UUID.randomUUID() );
					proxima.setIdProcesso( idProcesso );
					proxima.setIdProtocoloEtapa( idDestino );
					proxima.setNrPassagem( numeroPassagem );
					proxima.setTpSituacao( "D" );
					proxima.setDtDisponibilizacao( agora );
					new ProcessoEtapaNegocio( conexao, proxima ).insere();

					ProcessoEtapaEncaminhamento passagem = new ProcessoEtapaEncaminhamento();
					passagem.setIdProcessoEtapaEncaminhamento( UUID.randomUUID() );
					passagem.setIdProcesso( idProcesso );
					passagem.setIdProcessoEtapaOrigem( idEtapa );
					passagem.setIdEncaminhamento( UUID.fromString( dados.getString( "idEncaminhamento" ) ) );
					passagem.setIdProtocoloEtapaDestino( idDestino );
					passagem.setIdProcessoEtapa( proxima.getIdProcessoEtapa() );
					passagem.setNrPassagemDestino( numeroPassagem );
					passagem.setTpMovimento( "E" );
					passagem.setDtInclusao( agora );
					new ProcessoEtapaEncaminhamentoNegocio( conexao, passagem ).insere();
					new DirecionamentoEtapaService().fotografar( conexao, idProcesso, idDestino, passagem.getIdProcessoEtapaEncaminhamento() );
					new NotificacoesService().etapaDisponivel( conexao, idProcesso, proxima.getIdProcessoEtapa(), idDestino,
						UUID.fromString( dados.getString( "idVersao" ) ), usuario.idUsuario(), tituloDestino( conexao, idDestino ) );
					processo.setTpSituacao( "E" );
				}
				new ProcessoNegocio( conexao, processo ).altera();
				ForumProcessoService.registrar( conexao, idProcesso, usuario.idUsuario(), "T", "Etapa finalizada: " + dados.getString( "titulo" ) + ".",
					new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "idEtapaDestino", idDestino == null ? JSONObject.NULL : idDestino.toString() ) );
				commitTentado = true;
				conexao.commit();
				return new JSONObject().put( "idProcesso", idProcesso.toString() ).put( "situacao", processo.getTpSituacao() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) {
					try { conexao.rollback(); }
					catch ( Exception falhaRollback ) { e.addSuppressed( falhaRollback ); }
				}
				if( mongo != null ) {
					for( UUID idVersao : enviados ) {
						Boolean persistido = commitTentado ? metadadoPersistido( idVersao ) : false;
						if( Boolean.FALSE.equals( persistido ) ) {
							try { mongo.excluir( idVersao ); }
							catch ( Exception limpeza ) { LOG.log( Level.SEVERE, "Falha ao compensar PDF idArquivoVersao=" + idVersao, limpeza ); }
						} else if( persistido == null ) LOG.severe( "Resultado da transação desconhecido; reconciliar idArquivoVersao=" + idVersao );
					}
				}
				throw e;
			} finally {
				if( mongo != null ) mongo.close();
			}
		}
	}

	private String resultadoPadrao( Conexao conexao, UUID idProtocoloEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select TP_RESULTADO_PADRAO from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idProtocoloEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() || ( !"P".equals( linha.getString( 1 ) ) && !"N".equals( linha.getString( 1 ) ) ) ) {
					throw new ArgousFormsApiException( 409, "RESULTADO_PADRAO_AUSENTE", "A etapa final não tem um resultado padrão válido." );
				}
				return linha.getString( 1 );
			}
		}
	}

	private JSONArray documentosConfigurados( Conexao conexao, UUID idProtocoloEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select JS_GERACAO_DOCUMENTOS from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, idProtocoloEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "ETAPA_NAO_ENCONTRADA", "Etapa não encontrada." );
				String configuracao = linha.getString( 1 );
				if( configuracao == null || configuracao.isBlank() ) return new JSONArray();
				JSONArray documentos = new JSONObject( configuracao ).optJSONArray( "aoFinalizar" );
				if( documentos == null ) throw new ArgousFormsApiException( 409, "GERACAO_INVALIDA", "A configuração dos documentos desta etapa é inválida." );
				return documentos;
			}
		}
	}

	private Boolean metadadoPersistido( UUID idVersao ) {

		try ( Conexao verificacao = PoolDeConexoes.getConexao() ) {
			try ( PreparedStatement consulta = verificacao.getConnection().prepareStatement(
				"select 1 from Docs.ARQUIVO_VERSOES where ID_ARQUIVO_VERSAO = ?" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
			}
		} catch ( Exception e ) {
			LOG.log( Level.SEVERE, "Falha ao conferir PDF idArquivoVersao=" + idVersao, e );
			return null;
		}
	}

	private UUID destinoSimples( Conexao conexao, JSONObject dados ) throws Exception {

		String sql = "select pe.TX_SCRIPT_INICIALIZACAO, pe.TX_SCRIPT_FINALIZACAO, pe.JS_GERACAO_DOCUMENTOS, pe.ID_ENCAMINHAMENTO, "
			+ "v.TX_SCRIPT_INICIALIZACAO as SCRIPT_PROCESSO from Processos.PROTOCOLOS_ETAPAS pe "
			+ "join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = pe.ID_PROTOCOLO_VERSAO where pe.ID_PROTOCOLO_ETAPA = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( dados.getString( "idProtocoloEtapa" ) ) );
			try ( ResultSet linha = consulta.executeQuery() ) {
				linha.next();
				if( possuiTexto( linha.getString( "TX_SCRIPT_INICIALIZACAO" ) ) || possuiTexto( linha.getString( "TX_SCRIPT_FINALIZACAO" ) ) || possuiTexto( linha.getString( "SCRIPT_PROCESSO" ) ) ) {
					throw fluxoAindaNaoExecutavel();
				}
				UUID idEncaminhamento = linha.getObject( "ID_ENCAMINHAMENTO", UUID.class );
				if( idEncaminhamento == null ) return null;
				dados.put( "idEncaminhamento", idEncaminhamento.toString() );
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select a.TP_ENCAMINHAMENTO, a.ID_PROXIMA_ETAPA, a.ID_PROXIMO_ENCAMINHAMENTO, e.TX_SCRIPT_INICIALIZACAO from Processos.ENCAMINHAMENTOS a join Processos.PROTOCOLOS_ETAPAS e on e.ID_PROTOCOLO_ETAPA = a.ID_PROXIMA_ETAPA where a.ID_ENCAMINHAMENTO = ?" ) ) {
			consulta.setObject( 1, UUID.fromString( dados.getString( "idEncaminhamento" ) ) );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() || !"E".equals( linha.getString( "TP_ENCAMINHAMENTO" ) ) || linha.getObject( "ID_PROXIMO_ENCAMINHAMENTO" ) != null || possuiTexto( linha.getString( "TX_SCRIPT_INICIALIZACAO" ) ) ) throw fluxoAindaNaoExecutavel();
				UUID idDestino = linha.getObject( "ID_PROXIMA_ETAPA", UUID.class );
				try ( PreparedStatement contagem = conexao.getConnection().prepareStatement( "select count(*) from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ? and ID_PROXIMA_ETAPA = ?" ) ) {
					contagem.setObject( 1, UUID.fromString( dados.getString( "idVersao" ) ) );
					contagem.setObject( 2, idDestino );
					try ( ResultSet total = contagem.executeQuery() ) {
						total.next();
						if( total.getInt( 1 ) != 1 ) throw fluxoAindaNaoExecutavel();
					}
				}
				return idDestino;
			}
		}
	}

	private void encerrarResponsabilidade( Conexao conexao, UUID idEtapa, QtData agora ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_RESPONSAVEL from Processos.PROCESSO_ETAPA_RESPONSAVEIS where ID_PROCESSO_ETAPA = ? and DT_FIM is null" ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "RESPONSABILIDADE_AUSENTE", "A etapa não possui responsabilidade vigente." );
				ProcessoEtapaResponsavel historico = ProcessoEtapaResponsavelLocalizador.buscaProcessoEtapaResponsavel( conexao, linha.getObject( 1, UUID.class ) );
				historico.setDtFim( agora );
				historico.setTpFim( "C" );
				new ProcessoEtapaResponsavelNegocio( conexao, historico ).altera();
			}
		}
	}

	private boolean gestorFinaliza( Conexao conexao, UUID idVersao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select SN_GESTOR_FINALIZA from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "VERSAO_NAO_ENCONTRADA", "Versão do Protocolo não encontrada." );
				return linha.getBoolean( 1 );
			}
		}
	}

	private boolean possuiOutraEtapaAberta( Conexao conexao, UUID idProcesso, UUID idEtapa ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROCESSO_ETAPAS where ID_PROCESSO = ? and ID_PROCESSO_ETAPA <> ? and TP_SITUACAO <> 'F'" ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private boolean possuiTexto( String valor ) {

		return valor != null && !valor.isBlank();
	}

	private ArgousFormsApiException fluxoAindaNaoExecutavel() {

		return new ArgousFormsApiException( 409, "FLUXO_AINDA_NAO_EXECUTAVEL", "Esta etapa depende de scripts ou encaminhamentos ainda não disponíveis na execução." );
	}

	private JSONObject gravar( AutenticacaoLocalService.Usuario usuario, UUID idEtapa, JSONObject valores, boolean completo ) throws Exception {

		if( valores == null ) throw new ArgousFormsApiException( 400, "VALORES_INVALIDOS", "Informe os valores do formulário." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				bloquearEtapa( conexao, idEtapa );
				JSONObject dados = etapa( conexao, idEtapa );
				exigirEmExecucao( dados );
				if( !usuario.idUsuario().toString().equals( dados.optString( "responsavel" ) ) || !( "I".equals( dados.getString( "situacao" ) ) || "P".equals( dados.getString( "situacao" ) ) || "S".equals( dados.getString( "situacao" ) ) ) ) {
					throw new ArgousFormsApiException( 403, "ETAPA_SEM_ACESSO", "Assuma a etapa antes de salvar seu formulário." );
				}
				Map<String, JSONObject> campos = new HashMap<>();
				JSONArray formulario = dados.getJSONArray( "campos" );
				for( int i = 0; i < formulario.length(); i++ ) campos.put( formulario.getJSONObject( i ).getString( "id" ), formulario.getJSONObject( i ) );
				JSONObject valoresEfetivos = new JSONObject( valores.toString() );
				for( JSONObject campo : campos.values() ) {
					JSONObject erp = campo.getJSONObject( "definicao" ).optJSONObject( "erp" );
					if( erp == null ) continue;
					JSONObject origem = campos.get( erp.optString( "idVariavelChave" ) );
					if( origem == null ) throw new ArgousFormsApiException( 409, "CHAVE_ERP_AUSENTE", "O campo da chave do ERP não está neste formulário." );
					Object chaveInformada = valores.opt( origem.getString( "id" ) );
					Object chaveGravada = origem.opt( "valor" );
					String informada = chaveInformada == null || JSONObject.NULL.equals( chaveInformada ) ? "" : String.valueOf( chaveInformada ).strip();
					String gravada = chaveGravada == null || JSONObject.NULL.equals( chaveGravada ) ? "" : String.valueOf( chaveGravada ).strip();
					if( !informada.equals( gravada ) ) {
						throw new ArgousFormsApiException( 409, "CONSULTA_ERP_PENDENTE", "Consulte o ERP novamente após alterar a chave." );
					}
					valoresEfetivos.put( campo.getString( "id" ), campo.opt( "valor" ) );
				}
				JSONObject automaticos = new JSONObject();
				JSONObject valoresParaGravar = new JSONObject( valores.toString() );
				for( JSONObject campo : campos.values() ) {
					JSONObject origem = campo.getJSONObject( "definicao" ).optJSONObject( "origem" );
					if( !"D".equals( campo.getString( "tipo" ) ) || origem == null || !"dataAutomatica".equals( origem.optString( "tipo" ) ) ) continue;
					String id = campo.getString( "id" );
					Object atual = campo.opt( "valor" );
					if( atual != null && !JSONObject.NULL.equals( atual ) && !atual.toString().isBlank() ) continue;
					if( "L".equals( campo.getString( "acesso" ) ) && valores.has( id ) ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "A data automática de leitura não pode ser enviada pela tela." );
					if( "L".equals( campo.getString( "acesso" ) ) || !valores.has( id ) || valores.isNull( id ) || valores.optString( id, "" ).isBlank() ) {
						if( !campo.has( "valorSugerido" ) ) continue;
						String data = campo.getString( "valorSugerido" );
						valoresEfetivos.put( id, data );
						valoresParaGravar.put( id, data );
						automaticos.put( id, data );
					}
				}
				Map<String, Object> valoresParaCondicoes = new HashMap<>();
				Map<String, String> tiposParaCondicoes = new HashMap<>();
				for( JSONObject campo : campos.values() ) {
					String id = campo.getString( "id" );
					Object valor = valoresEfetivos.has( id ) ? valoresEfetivos.opt( id ) : campo.opt( "valor" );
					if( !valoresEfetivos.has( id ) && "V".equals( campo.optString( "tipo" ) ) && valor != null && !JSONObject.NULL.equals( valor ) )
						valor = new JSONObject().put( "moeda", campo.optString( "moeda" ) ).put( "valor", valor );
					valoresParaCondicoes.put( id, valor );
					tiposParaCondicoes.put( id, campo.getString( "tipo" ) );
				}
				carregarOutrosValoresDeCondicao( conexao, UUID.fromString( dados.getString( "idProcesso" ) ), campos, valoresParaCondicoes, tiposParaCondicoes );
				Set<String> ocultos = new HashSet<>();
				for( JSONObject campo : campos.values() ) {
					JSONObject condicao = campo.optJSONObject( "condicao" );
					if( condicao == null || CondicaoCampoFormulario.visivel( condicao, valoresParaCondicoes, tiposParaCondicoes, ZoneId.of( dados.getString( "fusoHorario" ) ) ) ) continue;
					String id = campo.getString( "id" );
					Object vazio = "C".equals( campo.getString( "tipo" ) ) ? new JSONArray() : JSONObject.NULL;
					ocultos.add( id );
					valoresParaGravar.put( id, vazio );
					valoresEfetivos.put( id, vazio );
					automaticos.remove( id );
				}

				Iterator<?> chaves = valoresParaGravar.keys();
				while( chaves.hasNext() ) {
					String chave = (String) chaves.next();
					JSONObject campo = campos.get( chave );
					if( campo == null || !"E".equals( campo.getString( "acesso" ) ) && !( automaticos.has( chave ) && "L".equals( campo.getString( "acesso" ) ) ) && !ocultos.contains( chave ) ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "O formulário não permite alterar um dos campos enviados." );
					if( campo.getJSONObject( "definicao" ).optJSONObject( "erp" ) != null && !ocultos.contains( chave ) ) continue;
					UUID idVariavel = UUID.fromString( chave );
					ProcessoVariavelValor valor = ProcessoVariavelValorLocalizador.buscaProcessoVariavelValor( conexao, idEtapa, idVariavel );
					boolean novo = valor == null;
					if( novo ) {
						valor = new ProcessoVariavelValor();
						valor.setIdProcessoEtapa( idEtapa );
						valor.setIdVariavel( idVariavel );
					}
					Object informado = valoresParaGravar.opt( chave );
					if( "O".equals( campo.getString( "tipo" ) ) || "C".equals( campo.getString( "tipo" ) ) ) {
						validarOpcoes( conexao, idEtapa, idVariavel, campo, informado, valor );
					}
					if( completo && "S".equals( campo.getString( "tipo" ) ) && informado instanceof String texto && !texto.isEmpty() ) {
						informado = DefinicaoVariavelTexto.normalizarValor( texto, campo.getJSONObject( "definicao" ) );
					}
					preencher( valor, campo.getString( "tipo" ), informado );
					valor.setDtUltimaGravacao( new QtData( Instant.now().toEpochMilli() ) );
					valor.setIdUsuarioUltimaGravacao( usuario.idUsuario() );
					if( novo ) new ProcessoVariavelValorNegocio( conexao, valor ).insere();
					else new ProcessoVariavelValorNegocio( conexao, valor ).altera();
					if( "C".equals( campo.getString( "tipo" ) ) ) gravarOpcoes( conexao, idEtapa, idVariavel, (JSONArray) informado );

					ProcessoVariavelAtual atual = new ProcessoVariavelAtual();
					atual.setIdProcesso( UUID.fromString( dados.getString( "idProcesso" ) ) );
					atual.setIdVariavel( idVariavel );
					atual.setIdProcessoEtapa( idEtapa );
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROCESSO_VARIAVEIS_ATUAIS where ID_PROCESSO = ? and ID_VARIAVEL = ?" ) ) {
						consulta.setObject( 1, atual.getIdProcesso() );
						consulta.setObject( 2, idVariavel );
						try ( ResultSet linha = consulta.executeQuery() ) {
							if( linha.next() ) new ProcessoVariavelAtualNegocio( conexao, atual ).altera();
							else new ProcessoVariavelAtualNegocio( conexao, atual ).insere();
						}
					}
				}
				if( completo ) validarObrigatorios( formulario, valoresEfetivos, ocultos );
				ProcessoEtapa etapa = ProcessoEtapaLocalizador.buscaProcessoEtapa( conexao, idEtapa );
				etapa.setTpSituacao( completo ? "S" : "P" );
				new ProcessoEtapaNegocio( conexao, etapa ).altera();
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "situacao", completo ? "S" : "P" ).put( "valoresAutomaticos", automaticos );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void validarObrigatorios( JSONArray formulario, JSONObject valores, Set<String> ocultos ) throws Exception {

		for( int i = 0; i < formulario.length(); i++ ) {
			JSONObject campo = formulario.getJSONObject( i );
			if( !campo.getBoolean( "obrigatorio" ) || !"E".equals( campo.getString( "acesso" ) ) || ocultos.contains( campo.getString( "id" ) ) ) continue;
			Object informado = valores.opt( campo.getString( "id" ) );
			if( informado == null || JSONObject.NULL.equals( informado ) || informado instanceof String texto && texto.isBlank()
				|| "C".equals( campo.getString( "tipo" ) ) && informado instanceof JSONArray selecao && selecao.length() == 0
				|| "V".equals( campo.getString( "tipo" ) ) && ( !(informado instanceof JSONObject monetario)
					|| monetario.optString( "moeda", "" ).isBlank() || monetario.optString( "valor", "" ).isBlank() ) ) {
				throw new ArgousFormsApiException( 400, "CAMPO_OBRIGATORIO", "Preencha o campo obrigatório: " + campo.getString( "nome" ) + "." );
			}
		}
	}

	private void carregarOutrosValoresDeCondicao( Conexao conexao, UUID idProcesso, Map<String, JSONObject> campos,
		Map<String, Object> valores, Map<String, String> tipos ) throws Exception {

		Set<UUID> referencias = new HashSet<>();
		for( JSONObject campo : campos.values() ) {
			JSONObject condicao = campo.optJSONObject( "condicao" );
			JSONArray regras = condicao == null ? null : condicao.optJSONArray( "regras" );
			if( regras == null ) continue;
			for( int i = 0; i < regras.length(); i++ ) {
				String id = regras.getJSONObject( i ).getString( "idVariavel" );
				if( !campos.containsKey( id ) ) referencias.add( UUID.fromString( id ) );
			}
		}
		if( referencias.isEmpty() ) return;
		String sql = "select x.TP_DADO, v.VL_BOOLEANO, v.CD_OPCAO, a.ID_PROCESSO_ETAPA, "
			+ "v.VL_TEXTO, v.VL_INTEIRO, v.VL_DECIMAL, v.CD_MOEDA, v.CD_VALOR_MONETARIO, v.VL_DATA, v.VL_HORA, v.VL_DATA_HORA "
			+ "from Processos.PROTOCOLO_VARIAVEIS x "
			+ "left join Processos.PROCESSO_VARIAVEIS_ATUAIS a on a.ID_VARIAVEL = x.ID_VARIAVEL and a.ID_PROCESSO = ? "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES v on v.ID_PROCESSO_ETAPA = a.ID_PROCESSO_ETAPA and v.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "where x.ID_VARIAVEL = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			for( UUID id : referencias ) {
				consulta.setObject( 1, idProcesso );
				consulta.setObject( 2, id );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) continue;
					String tipo = linha.getString( 1 );
					tipos.put( id.toString(), tipo );
					Object valor = switch( tipo ) {
						case "B" -> linha.getObject( 2 );
						case "O" -> linha.getString( 3 );
						case "C" -> opcoesDaVariavel( conexao, linha.getObject( 4, UUID.class ), id );
						case "S" -> linha.getString( 5 );
						case "I" -> linha.getObject( 6 );
						case "R" -> linha.getObject( 7 );
						case "M" -> linha.getString( 8 );
						case "V" -> linha.getObject( 9 ) == null ? null : new JSONObject().put( "moeda", linha.getString( 8 ) ).put( "valor", linha.getObject( 9 ) );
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

	private JSONArray opcoesDaVariavel( Conexao conexao, UUID idEtapa, UUID idVariavel ) throws Exception {

		JSONArray opcoes = new JSONArray();
		if( idEtapa == null ) return opcoes;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) opcoes.put( linhas.getString( 1 ) ); }
		}
		return opcoes;
	}

	private void validarOpcoes( Conexao conexao, UUID idEtapa, UUID idVariavel, JSONObject campo, Object informado, ProcessoVariavelValor anterior ) throws Exception {

		JSONObject definicao = campo.getJSONObject( "definicao" );
		if( "O".equals( campo.getString( "tipo" ) ) ) {
			if( informado == null || JSONObject.NULL.equals( informado ) || "".equals( informado ) ) return;
			if( !(informado instanceof String codigo) || !OpcoesVariavel.ativa( definicao, codigo ) && !codigo.equals( anterior.getCdOpcao() ) ) {
				throw new ArgousFormsApiException( 400, "VALOR_INVALIDO", "A opção selecionada não está disponível." );
			}
			return;
		}
		if( !(informado instanceof JSONArray selecao) ) throw new ArgousFormsApiException( 400, "VALOR_INVALIDO", "Envie a múltipla escolha como lista de códigos." );
		Set<String> anteriores = new HashSet<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) anteriores.add( linhas.getString( 1 ) ); }
		}
		Set<String> codigos = new HashSet<>();
		for( int indice = 0; indice < selecao.length(); indice++ ) {
			Object item = selecao.get( indice );
			if( !(item instanceof String codigo) || !codigos.add( codigo ) || !OpcoesVariavel.ativa( definicao, codigo ) && !anteriores.contains( codigo ) ) {
				throw new ArgousFormsApiException( 400, "VALOR_INVALIDO", "Uma opção da múltipla escolha não está disponível ou foi repetida." );
			}
		}
	}

	private void gravarOpcoes( Conexao conexao, UUID idEtapa, UUID idVariavel, JSONArray selecao ) throws Exception {

		List<String> anteriores = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) anteriores.add( linhas.getString( 1 ) ); }
		}
		for( String codigo : anteriores ) {
			ProcessoVariavelOpcao opcao = new ProcessoVariavelOpcao();
			opcao.setIdProcessoEtapa( idEtapa );
			opcao.setIdVariavel( idVariavel );
			opcao.setCdOpcao( codigo );
			new ProcessoVariavelOpcaoNegocio( conexao, opcao ).exclui();
		}
		for( int indice = 0; indice < selecao.length(); indice++ ) {
			ProcessoVariavelOpcao opcao = new ProcessoVariavelOpcao();
			opcao.setIdProcessoEtapa( idEtapa );
			opcao.setIdVariavel( idVariavel );
			opcao.setCdOpcao( selecao.getString( indice ) );
			new ProcessoVariavelOpcaoNegocio( conexao, opcao ).insere();
		}
	}

	private JSONObject etapa( Conexao conexao, UUID idEtapa ) throws Exception {

		String sql = "select e.ID_PROCESSO, e.ID_PROTOCOLO_ETAPA, e.ID_USUARIO_RESPONSAVEL, e.TP_SITUACAO, pe.DS_TITULO, pe.ID_FORMULARIO, pe.CD_ETAPA, p.ID_PROTOCOLO_VERSAO, p.DT_INICIO, p.TP_SITUACAO as TP_SITUACAO_PROCESSO "
			+ "from Processos.PROCESSO_ETAPAS e join Processos.PROTOCOLOS_ETAPAS pe on pe.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "join Processos.PROCESSOS p on p.ID_PROCESSO = e.ID_PROCESSO where e.ID_PROCESSO_ETAPA = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "ETAPA_NAO_ENCONTRADA", "Etapa não encontrada." );
				JSONObject dados = new JSONObject().put( "id", idEtapa.toString() ).put( "idProcesso", linha.getString( "ID_PROCESSO" ) )
					.put( "idProtocoloEtapa", linha.getString( "ID_PROTOCOLO_ETAPA" ) ).put( "titulo", linha.getString( "DS_TITULO" ) ).put( "codigoEtapa", linha.getString( "CD_ETAPA" ) )
					.put( "responsavel", linha.getString( "ID_USUARIO_RESPONSAVEL" ) == null ? "" : linha.getString( "ID_USUARIO_RESPONSAVEL" ) )
					.put( "situacao", linha.getString( "TP_SITUACAO" ) ).put( "situacaoProcesso", linha.getString( "TP_SITUACAO_PROCESSO" ) ).put( "idVersao", linha.getString( "ID_PROTOCOLO_VERSAO" ) )
					.put( "dataInicioProcesso", linha.getTimestamp( "DT_INICIO" ).toInstant().toString() );
				UUID idFormulario = linha.getObject( "ID_FORMULARIO", UUID.class );
				UUID idVersao = linha.getObject( "ID_PROTOCOLO_VERSAO", UUID.class );
				dados.put( "campos", campos( conexao, idEtapa, UUID.fromString( dados.getString( "idProcesso" ) ), idFormulario, idVersao ) );
				sugerirDatasAutomaticas( conexao, dados );
				dados.put( "itens", itensFormulario( conexao, idFormulario, dados.getJSONArray( "campos" ) ) );
				return dados;
			}
		}
	}

	private void sugerirDatasAutomaticas( Conexao conexao, JSONObject dados ) throws Exception {

		JSONArray campos = dados.getJSONArray( "campos" );
		ZoneId fuso;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_FUSO_HORARIO, TP_FORMATO_DATA from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
			if( !linha.next() ) throw new ArgousFormsApiException( 409, "INSTITUICAO_AUSENTE", "A instituição não está configurada." );
			fuso = ZoneId.of( linha.getString( 1 ) );
			dados.put( "fusoHorario", fuso.getId() );
			dados.put( "formatoData", linha.getString( 2 ) );
		}
		for( int i = 0; i < campos.length(); i++ ) {
			JSONObject campo = campos.getJSONObject( i );
			JSONObject origem = campo.getJSONObject( "definicao" ).optJSONObject( "origem" );
			if( origem == null || !"D".equals( campo.getString( "tipo" ) ) || !"dataAutomatica".equals( origem.optString( "tipo" ) )
				|| !campo.isNull( "valor" ) && !campo.optString( "valor", "" ).isBlank() ) continue;
			try {
				String tipoBase = origem.optString( "base" );
				LocalDate base;
				if( "CONCLUSAO".equals( tipoBase ) ) {
					String codigo = origem.optString( "etapa", dados.getString( "codigoEtapa" ) );
					Instant conclusao = ultimaConclusao( conexao, UUID.fromString( dados.getString( "idProcesso" ) ), codigo );
					if( conclusao == null ) continue;
					base = conclusao.atZone( fuso ).toLocalDate();
				} else if( "ABERTURA".equals( tipoBase ) ) base = Instant.parse( dados.getString( "dataInicioProcesso" ) ).atZone( fuso ).toLocalDate();
				else base = LocalDate.now( fuso );
				campo.put( "valorSugerido", base.plusDays( origem.optInt( "dias", 0 ) ).toString() );
			} catch ( DateTimeException e ) {
				throw new ArgousFormsApiException( 409, "DATA_AUTOMATICA_INVALIDA", "A data automática ficou fora do intervalo permitido." );
			}
		}
	}

	private Instant ultimaConclusao( Conexao conexao, UUID idProcesso, String codigoEtapa ) throws Exception {

		String sql = "select max(e.DT_FINALIZACAO) from Processos.PROCESSO_ETAPAS e "
			+ "join Processos.PROTOCOLOS_ETAPAS pe on pe.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "where e.ID_PROCESSO = ? and pe.CD_ETAPA = ? and e.TP_SITUACAO = 'F'";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setString( 2, codigoEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				java.sql.Timestamp data = linha.next() ? linha.getTimestamp( 1 ) : null;
				return data == null ? null : data.toInstant();
			}
		}
	}

	private JSONArray campos( Conexao conexao, UUID idEtapa, UUID idProcesso, UUID idFormulario, UUID idVersao ) throws Exception {

		JSONArray campos = new JSONArray();
		Map<String, JSONArray> opcoes = opcoesDoFormulario( conexao, idEtapa, idProcesso, idFormulario );
		String sql = "select fv.ID_VARIAVEL, fv.TP_ACESSO, fv.SN_OBRIGATORIA, fv.DS_NOME_ALTERNATIVO, fv.DS_TEXTO_AJUDA, x.CD_VARIAVEL, x.TP_DADO, vv.DS_NOME, vv.JS_DEFINICAO, fv.NR_ORDEM, fv.ID_ELEMENTO_PAI, fv.TP_LADO, fv.JS_CONDICAO, origemEtapa.DS_TITULO as ETAPA_ANTERIOR, atual.ID_PROCESSO_ETAPA as ID_ETAPA_ANTERIOR, "
			+ "v.VL_TEXTO, v.VL_INTEIRO, v.VL_DECIMAL, v.CD_MOEDA, v.CD_VALOR_MONETARIO, v.VL_BOOLEANO, v.CD_OPCAO, v.VL_DATA, v.VL_HORA, v.VL_DATA_HORA "
			+ "from Processos.FORMULARIO_VARIAVEIS fv join Processos.PROTOCOLO_VARIAVEIS x on x.ID_VARIAVEL = fv.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VERSAO_VARIAVEIS pv on pv.ID_PROTOCOLO_VERSAO = ? and pv.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = x.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES localv on localv.ID_PROCESSO_ETAPA = ? and localv.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "left join Processos.PROCESSO_VARIAVEIS_ATUAIS atual on atual.ID_PROCESSO = ? and atual.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "left join Processos.PROCESSO_ETAPAS origemExec on origemExec.ID_PROCESSO_ETAPA = atual.ID_PROCESSO_ETAPA "
			+ "left join Processos.PROTOCOLOS_ETAPAS origemEtapa on origemEtapa.ID_PROTOCOLO_ETAPA = origemExec.ID_PROTOCOLO_ETAPA "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES v on v.ID_PROCESSO_ETAPA = coalesce(localv.ID_PROCESSO_ETAPA, atual.ID_PROCESSO_ETAPA) and v.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "where fv.ID_FORMULARIO = ? order by fv.NR_ORDEM nulls last";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idEtapa );
			consulta.setObject( 3, idProcesso );
			consulta.setObject( 4, idFormulario );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					String tipo = linha.getString( "TP_DADO" );
					Object valor = switch( tipo ) {
						case "S" -> linha.getString( "VL_TEXTO" );
						case "I" -> linha.getObject( "VL_INTEIRO" );
						case "R" -> linha.getObject( "VL_DECIMAL" );
						case "M" -> linha.getString( "CD_MOEDA" );
						case "V" -> linha.getObject( "CD_VALOR_MONETARIO" );
						case "B" -> linha.getObject( "VL_BOOLEANO" );
						case "O" -> linha.getString( "CD_OPCAO" );
						case "C" -> opcoes.getOrDefault( linha.getString( "ID_VARIAVEL" ), new JSONArray() );
						case "D" -> linha.getString( "VL_DATA" );
						case "H" -> linha.getString( "VL_HORA" );
						case "T" -> linha.getTimestamp( "VL_DATA_HORA" ) == null ? null : linha.getTimestamp( "VL_DATA_HORA" ).toInstant().toString();
						default -> null;
					};
					int ordem = linha.getInt( "NR_ORDEM" );
					boolean semOrdem = linha.wasNull();
					String idElemento = linha.getString( "ID_ELEMENTO_PAI" );
					campos.put( new JSONObject().put( "id", linha.getString( "ID_VARIAVEL" ) ).put( "codigo", linha.getString( "CD_VARIAVEL" ) )
						.put( "ordem", semOrdem ? JSONObject.NULL : ordem )
						.put( "idElemento", idElemento == null ? "" : idElemento )
						.put( "lado", linha.getString( "TP_LADO" ) == null ? "" : linha.getString( "TP_LADO" ) )
						.put( "preenchidoEm", linha.getString( "ID_ETAPA_ANTERIOR" ) != null && !idEtapa.toString().equals( linha.getString( "ID_ETAPA_ANTERIOR" ) )
							? linha.getString( "ETAPA_ANTERIOR" ) : "" )
						.put( "nome", linha.getString( "DS_NOME_ALTERNATIVO" ) == null ? linha.getString( "DS_NOME" ) : linha.getString( "DS_NOME_ALTERNATIVO" ) )
						.put( "textoAjuda", linha.getString( "DS_TEXTO_AJUDA" ) == null ? "" : linha.getString( "DS_TEXTO_AJUDA" ) )
						.put( "tipo", tipo ).put( "acesso", linha.getString( "TP_ACESSO" ) )
						.put( "obrigatorio", linha.getBoolean( "SN_OBRIGATORIA" ) )
						.put( "definicao", new JSONObject( linha.getString( "JS_DEFINICAO" ) ) ).put( "valor", valor == null ? JSONObject.NULL : valor )
						.put( "condicao", linha.getString( "JS_CONDICAO" ) == null ? JSONObject.NULL : new JSONObject( linha.getString( "JS_CONDICAO" ) ) )
						.put( "moeda", linha.getString( "CD_MOEDA" ) == null ? "" : linha.getString( "CD_MOEDA" ) ) );
				}
			}
		}
		return campos;
	}

	private JSONArray itensFormulario( Conexao conexao, UUID idFormulario, JSONArray campos ) throws Exception {

		List<JSONObject> itens = new ArrayList<>();
		for( int i = 0; i < campos.length(); i++ ) {
			JSONObject campo = campos.getJSONObject( i );
			if( !campo.optString( "idElemento" ).isEmpty() ) continue;
			itens.add( new JSONObject().put( "tipo", "campo" ).put( "idVariavel", campo.getString( "id" ) ).put( "ordem", campo.getInt( "ordem" ) ) );
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TX_CONTEUDO, TP_DIVISAO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while ( linhas.next() ) {
					JSONObject item = new JSONObject().put( "tipo", linhas.getString( 2 ) ).put( "ordem", linhas.getInt( 3 ) )
						.put( "titulo", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
						.put( "conteudo", linhas.getString( 5 ) == null ? "" : linhas.getString( 5 ) );
					if( "C".equals( linhas.getString( 2 ) ) ) {
						item.put( "divisao", linhas.getString( 6 ) );
						for( int i = 0; i < campos.length(); i++ ) {
							JSONObject campo = campos.getJSONObject( i );
							if( !linhas.getString( 1 ).equals( campo.optString( "idElemento" ) ) ) continue;
							item.put( "E".equals( campo.optString( "lado" ) ) ? "esquerda" : "direita", new JSONObject().put( "tipo", "campo" ).put( "idVariavel", campo.getString( "id" ) ) );
						}
					}
					itens.add( item );
				}
			}
		}
		itens.sort( ( a, b ) -> Integer.compare( a.optInt( "ordem" ), b.optInt( "ordem" ) ) );
		JSONArray resultado = new JSONArray();
		for( JSONObject item : itens ) resultado.put( item );
		return resultado;
	}

	private Map<String, JSONArray> opcoesDoFormulario( Conexao conexao, UUID idEtapa, UUID idProcesso, UUID idFormulario ) throws Exception {

		Map<String, JSONArray> resultado = new HashMap<>();
		String sql = "select o.ID_VARIAVEL, o.CD_OPCAO from Processos.FORMULARIO_VARIAVEIS fv "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES localv on localv.ID_PROCESSO_ETAPA = ? and localv.ID_VARIAVEL = fv.ID_VARIAVEL "
			+ "left join Processos.PROCESSO_VARIAVEIS_ATUAIS atual on atual.ID_PROCESSO = ? and atual.ID_VARIAVEL = fv.ID_VARIAVEL "
			+ "join Processos.PROCESSO_VARIAVEL_OPCOES o on o.ID_PROCESSO_ETAPA = coalesce(localv.ID_PROCESSO_ETAPA, atual.ID_PROCESSO_ETAPA) and o.ID_VARIAVEL = fv.ID_VARIAVEL "
			+ "where fv.ID_FORMULARIO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idProcesso );
			consulta.setObject( 3, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) resultado.computeIfAbsent( linhas.getString( 1 ), chave -> new JSONArray() ).put( linhas.getString( 2 ) );
			}
		}
		return resultado;
	}

	private void preencher( ProcessoVariavelValor valor, String tipo, Object informado ) throws Exception {

		if( "V".equals( tipo ) && informado instanceof JSONObject monetario
			&& monetario.optString( "moeda", "" ).isBlank() && monetario.optString( "valor", "" ).isBlank() ) informado = null;
		if( informado == null || JSONObject.NULL.equals( informado ) || "".equals( informado ) ) {
			valor.setVlTexto( null );
			valor.setVlInteiro( null );
			valor.setVlDecimal( null );
			valor.setCdMoeda( null );
			valor.setCdValorMonetario( null );
			valor.setVlBooleano( null );
			valor.setCdOpcao( null );
			valor.setVlData( null );
			valor.setVlHora( null );
			valor.setVlDataHora( null );
			return;
		}
		try {
			switch( tipo ) {
				case "S" -> valor.setVlTexto( informado.toString() );
				case "I" -> valor.setVlInteiro( Long.valueOf( informado.toString() ) );
				case "R" -> valor.setVlDecimal( new BigDecimal( informado.toString() ) );
				case "M" -> valor.setCdMoeda( moeda( informado.toString() ) );
				case "V" -> {
					JSONObject monetario = (JSONObject) informado;
					valor.setCdMoeda( moeda( monetario.getString( "moeda" ) ) );
					valor.setCdValorMonetario( new BigDecimal( monetario.get( "valor" ).toString() ) );
				}
				case "B" -> valor.setVlBooleano( (Boolean) informado );
				case "O" -> valor.setCdOpcao( informado.toString() );
				case "C" -> valor.setCdOpcao( null );
				case "D" -> valor.setVlData( new QtData( LocalDate.parse( informado.toString() ).atStartOfDay( ZoneOffset.UTC ).toInstant().toEpochMilli() ) );
				case "H" -> valor.setVlHora( OffsetTime.parse( informado.toString() ) );
				case "T" -> valor.setVlDataHora( new QtData( OffsetDateTime.parse( informado.toString() ).toInstant().toEpochMilli() ) );
				default -> throw new IllegalArgumentException();
			}
		} catch ( RuntimeException e ) {
			throw new ArgousFormsApiException( 400, "VALOR_INVALIDO", "Um dos valores não corresponde ao tipo da variável." );
		}
	}

	private String moeda( String codigo ) {

		if( !codigo.matches( "[A-Z]{3}" ) ) throw new IllegalArgumentException();
		return codigo;
	}

	private void bloquearEtapa( Conexao conexao, UUID idEtapa ) throws Exception {

		UUID idProcesso;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROCESSO from Processos.PROCESSO_ETAPAS where ID_PROCESSO_ETAPA = ? for update" ) ) {
			consulta.setObject( 1, idEtapa );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "ETAPA_NAO_ENCONTRADA", "Etapa não encontrada." );
				idProcesso = linha.getObject( 1, UUID.class );
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROCESSOS where ID_PROCESSO = ? for update" ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); }
		}
	}

	private void exigirEmExecucao( JSONObject etapa ) throws Exception {

		if( "S".equals( etapa.getString( "situacaoProcesso" ) ) ) throw new ArgousFormsApiException( 409, "PROCESSO_SUSPENSO", "O processo está suspenso. Aguarde a decisão do gestor." );
		if( !"E".equals( etapa.getString( "situacaoProcesso" ) ) ) throw new ArgousFormsApiException( 409, "PROCESSO_ENCERRADO", "O processo não está em execução." );
	}

	private boolean elegivel( Conexao conexao, AutenticacaoLocalService.Usuario usuario, JSONObject etapa ) throws Exception {

		if( !"D".equals( etapa.getString( "situacao" ) ) || !etapa.getString( "responsavel" ).isEmpty() ) return false;
		return processos.elegivelEtapa( conexao, UUID.fromString( etapa.getString( "id" ) ), usuario.idUsuario() );
	}
}
