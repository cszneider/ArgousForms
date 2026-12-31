package br.com.argousForms.api;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import br.com.argousForms.cadastro.CadastroService;
import br.com.argousForms.cadastro.InstituicaoService;
import br.com.argousForms.cadastro.LimiteCadastro;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.acessos.AcessosService;
import br.com.argousForms.organizacao.OrganizacaoService;
import br.com.argousForms.organizacao.VinculosOrganizacaoService;
import br.com.argousForms.documentos.DocumentosService;
import br.com.argousForms.documentos.MongoArmazenamento;
import br.com.argousForms.documentos.UploadArquivoService;
import br.com.argousForms.pessoas.PessoasUsuariosService;
import br.com.argousForms.pessoas.ManutencaoUsuarioService;
import br.com.argousForms.protocolos.ProtocolosService;
import br.com.argousForms.protocolos.NovaVersaoProtocoloService;
import br.com.argousForms.protocolos.GestoresProtocoloService;
import br.com.argousForms.processos.ForumProcessoService;
import br.com.argousForms.processos.AnexosProcessoService;
import br.com.argousForms.processos.ProcessosService;
import br.com.argousForms.processos.PreenchimentoEtapaService;
import br.com.argousForms.processos.NotificacoesService;
import br.com.argousForms.processos.MovimentoProcessoService;
import br.com.argousForms.protocolos.FluxoProtocolosService;
import br.com.argousForms.protocolos.VariaveisSistema;
import br.com.argousForms.protocolos.VariaveisInstituicaoService;
import br.com.argousForms.recursos.RecursosService;
import br.com.argousForms.integracao.IntegracaoService;
import br.com.argousForms.integracao.HistoricoIntegracaoService;
import br.com.argousForms.integracao.ChavesWebhookService;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.sql.Query;

@WebServlet( name = "ArgousFormsResolver", urlPatterns = "/argousforms.iarslvr" )
public final class ArgousFormsResolver extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final int TAMANHO_MAXIMO_REQUEST = 512 * 1024;
	private static final Logger LOG = Logger.getLogger( ArgousFormsResolver.class.getName() );
	private final LimiteCadastro limiteCadastro = new LimiteCadastro();
	private final LimiteCadastro limiteLogin = new LimiteCadastro();
	private final AutenticacaoLocalService autenticacao = new AutenticacaoLocalService();
	private final AcessosService acessos = new AcessosService();
	private final OrganizacaoService organizacao = new OrganizacaoService();
	private final VinculosOrganizacaoService vinculosOrganizacao = new VinculosOrganizacaoService();
	private final DocumentosService documentos = new DocumentosService();
	private final UploadArquivoService uploadArquivo = new UploadArquivoService();
	private final PessoasUsuariosService pessoasUsuarios = new PessoasUsuariosService();
	private final ManutencaoUsuarioService manutencaoUsuarios = new ManutencaoUsuarioService();
	private final ProtocolosService protocolos = new ProtocolosService();
	private final NovaVersaoProtocoloService novaVersaoProtocolo = new NovaVersaoProtocoloService();
	private final GestoresProtocoloService gestoresProtocolo = new GestoresProtocoloService();
	private final ProcessosService processos = new ProcessosService();
	private final NotificacoesService notificacoes = new NotificacoesService();
	private final FluxoProtocolosService fluxoProtocolos = new FluxoProtocolosService();
	private final VariaveisInstituicaoService variaveisInstituicao = new VariaveisInstituicaoService();
	private final RecursosService recursos = new RecursosService();
	private final InstituicaoService instituicao = new InstituicaoService();
	private final IntegracaoService integracao = new IntegracaoService();
	private final HistoricoIntegracaoService historicoIntegracao = new HistoricoIntegracaoService();
	private final ChavesWebhookService chavesWebhook = new ChavesWebhookService();

	@Override
	protected void service( HttpServletRequest request, HttpServletResponse response ) throws ServletException, IOException {

		if( !"POST".equals( request.getMethod() ) ) {
			response.setHeader( "Allow", "POST" );
			ArgousFormsJson.enviarErro( response, 405, "METODO_NAO_PERMITIDO", "Utilize POST para acessar o resolver." );
			return;
		}

		super.service( request, response );
	}

	@Override
	protected void doPost( HttpServletRequest request, HttpServletResponse response ) throws IOException {

		request.setCharacterEncoding( "UTF-8" );
		String operacao = "REQUISICAO";

		try {
			JSONObject requisicao = lerRequisicao( request );
			operacao = ArgousFormsJson.getStringObrigatoria( requisicao, "operacao", true );
			if( !( requisicao.opt( "dados" ) instanceof JSONObject dados ) ) {
				throw new ArgousFormsApiException( 400, "REQUISICAO_INVALIDA", "O campo dados deve ser um objeto JSON." );
			}

			executarOperacao( operacao, dados, request, response );
		} catch ( ArgousFormsApiException e ) {
			ArgousFormsJson.enviarErro( response, e.getStatusHttp(), e.getCodigoErro(), e.getMessage() );
		} catch ( Exception e ) {
			String recusa = mensagemRegraOrganizacao( operacao, e );
			if( recusa != null ) {
				ArgousFormsJson.enviarErro( response, 409, "REGRA_ORGANIZACAO", recusa );
				return;
			}

			LOG.log( Level.SEVERE, "Falha inesperada na operação " + operacao, e );
			ArgousFormsJson.enviarErro( response, 500, "ERRO_INTERNO", "Não foi possível processar a requisição." );
		}
	}

	private static String mensagemRegraOrganizacao( String operacao, Exception falha ) {

		switch( operacao ) {
			case "SALVAR_GRUPO", "REMOVER_GRUPO", "CRIAR_TAG", "ALTERAR_TAG", "REMOVER_TAG",
				"SALVAR_VINCULO_GRUPO", "SALVAR_TAG_USUARIO", "SALVAR_TAG_VINCULO", "ATRIBUIR_TAG_NO_GRUPO" -> { }
			default -> { return null; }
		}

		for( Throwable causa = falha; causa != null; causa = causa.getCause() ) {
			if( !( causa instanceof PSQLException erro ) || !"P0001".equals( erro.getSQLState() ) ) continue;
			ServerErrorMessage servidor = erro.getServerErrorMessage();
			if( servidor == null || servidor.getWhere() == null ) continue;

			// O primeiro contexto do PostgreSQL identifica a função que emitiu o RAISE.
			String origem = servidor.getWhere().lines().findFirst().orElse( "" );
			if( origem.contains( " cadastro.validar_organizacao_grupo(integer) " )
				|| origem.contains( " cadastro.validar_alteracao_tag() " )
				|| origem.contains( " cadastro.impedir_exclusao_tag_sistema() " )
				|| origem.contains( " cadastro.validar_vinculo_grupo_tag() " )
				|| origem.contains( " cadastro.validar_usuario_grupo() " )
				|| origem.contains( " cadastro.validar_usuario_tag() " )
				|| origem.contains( " cadastro.validar_vinculo_tag() " ) ) {
				return servidor.getMessage();
			}
		}

		return null;
	}

	private void executarOperacao( String operacao, JSONObject dados, HttpServletRequest request, HttpServletResponse response ) throws Exception {

		if( "DOCUMENTACAO_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, integracao.documentacao( usuario ) );
			return;
		}

		if( "LISTAR_PROTOCOLOS_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, integracao.listarProtocolos( usuario ) );
			return;
		}

		if( "TESTAR_GET_DATA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idProtocolo = dados.has( "idProtocolo" ) && !dados.isNull( "idProtocolo" ) && !dados.optString( "idProtocolo", "" ).isBlank()
				? uuidObrigatorio( dados, "idProtocolo" ) : null;
			ArgousFormsJson.enviarSucesso( response, 200, integracao.testar( usuario, getServletContext(), idProtocolo, dados.optString( "codigo", "" ), dados.optJSONObject( "parametros" ) ) );
			return;
		}

		if( "LISTAR_CACHE_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, integracao.listarCache( usuario, getServletContext(), uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "INVALIDAR_CACHE_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, integracao.invalidarCache( usuario, getServletContext(), uuidObrigatorio( dados, "idProtocolo" ), dados.optString( "idCache", "" ) ) );
			return;
		}

		if( "LISTAR_CONSULTAS_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idRequisicao = dados.optString( "idRequisicao", "" ).isBlank() ? null : uuidObrigatorio( dados, "idRequisicao" );
			ArgousFormsJson.enviarSucesso( response, 200, historicoIntegracao.listar( usuario, dados.optString( "codigo", "" ), idRequisicao, dados.optInt( "pagina", 0 ) ) );
			return;
		}

		if( "LISTAR_TENTATIVAS_INTEGRACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, historicoIntegracao.tentativas( usuario, uuidObrigatorio( dados, "idRequisicao" ) ) );
			return;
		}

		if( "LISTAR_CHAVES_WEBHOOK".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, chavesWebhook.listar( usuario ) );
			return;
		}

		if( "PING".equals( operacao ) ) {
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "dataHoraSistema", ZonedDateTime.now().toString() ) ) );
			return;
		}

		if( "VERIFICAR_BANCO".equals( operacao ) ) {
			verificarBanco();
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "bancoDisponivel", true ) ) );
			return;
		}

		if( "VERIFICAR_ORIGEM_LOCAL".equals( operacao ) ) {
			verificarOrigemLocal();
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "origemLocalPresente", true ) ) );
			return;
		}

		if( "ENTRAR_LOCAL".equals( operacao ) ) {
			limiteLogin.verificar( request.getRemoteAddr() );
			String emailLogin = ArgousFormsJson.getStringObrigatoria( dados, "email", true );
			String senhaLogin = ArgousFormsJson.getStringObrigatoria( dados, "senha", false );
			AutenticacaoLocalService.Sessao sessao = autenticacao.entrar( emailLogin, senhaLogin, request.getRemoteAddr(), request.getHeader( "User-Agent" ) );
			definirCookieSessao( request, response, sessao.token(), sessao.segundosCookie() );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "idUsuario", sessao.idUsuario().toString(), "nome", sessao.nome(), "email", sessao.email(), "papeis", sessao.papeis(), "perfis", sessao.perfis() ) ) );
			return;
		}

		if( "SESSAO_ATUAL".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "idUsuario", usuario.idUsuario().toString(), "nome", usuario.nome(), "email", usuario.email(), "papeis", usuario.papeis(), "perfis", usuario.perfis() ) ) );
			return;
		}

		if( "LISTAR_PROTOCOLOS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.listar( usuario ) );
			return;
		}

		if( "CRIAR_NOVA_VERSAO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 201, novaVersaoProtocolo.criar( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "LISTAR_PROTOCOLOS_INICIAVEIS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.disponiveisParaIniciar( usuario ) );
			return;
		}

		if( "LISTAR_GESTORES_ELEGIVEIS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.gestoresElegiveis( usuario, uuidObrigatorio( dados, "idVersao" ) ) );
			return;
		}

		if( "INICIAR_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idGestor = dados.isNull( "idGestor" ) || !dados.has( "idGestor" ) ? null : uuidObrigatorio( dados, "idGestor" );
			ArgousFormsJson.enviarSucesso( response, 201, processos.iniciar( usuario, uuidObrigatorio( dados, "idVersao" ), idGestor ) );
			return;
		}

		if( "LISTAR_MEUS_PROCESSOS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.meusProcessos( usuario ) );
			return;
		}

		if( "CONSULTAR_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.consultar( usuario, uuidObrigatorio( dados, "idProcesso" ) ) );
			return;
		}

		if( "COMENTAR_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 201, new ForumProcessoService().comentar( usuario, uuidObrigatorio( dados, "idProcesso" ), dados.optString( "conteudo", "" ) ) );
			return;
		}

		if( "CONFIGURAR_ANEXOS_DOCUMENTO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new AnexosProcessoService().configurar( usuario,
				uuidObrigatorio( dados, "idProcesso" ), uuidObrigatorio( dados, "idDocumento" ), dados.getJSONArray( "anexos" ) ) );
			return;
		}

		if( "LISTAR_ANEXOS_DOCUMENTO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "anexos",
				new AnexosProcessoService().listarVinculos( usuario, uuidObrigatorio( dados, "idProcesso" ) ) ) );
			return;
		}

		if( "CONCLUIR_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.concluir( usuario, uuidObrigatorio( dados, "idProcesso" ), dados.optString( "resultado", "" ), dados.optString( "motivo", "" ) ) );
			return;
		}

		if( "CONSULTAR_MINHA_ASSINATURA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.processos.AssinaturaPerfilService().consultar( usuario ) );
			return;
		}

		if( "SALVAR_MINHA_ASSINATURA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.processos.AssinaturaPerfilService().salvar( usuario,
				dados.optString( "extenso", "" ), dados.optString( "rubrica", "" ), dados.optString( "fonte", "" ) ) );
			return;
		}

		if( "LISTAR_ASSINATURAS_MODELO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.protocolos.AssinaturaModeloService().listar( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ) ) );
			return;
		}

		if( "SALVAR_ASSINATURA_MODELO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idAssinatura = dados.has( "idAssinatura" ) && !dados.isNull( "idAssinatura" ) ? uuidObrigatorio( dados, "idAssinatura" ) : null;
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.protocolos.AssinaturaModeloService().salvar( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), idAssinatura,
				dados.optString( "rotulo", "" ), dados.optInt( "ordem" ), dados.optString( "nivel", "" ), dados.optString( "confirmacao", "" ) ) );
			return;
		}

		if( "VINCULAR_ASSINATURA_ETAPA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idEtapa = dados.has( "idEtapa" ) && !dados.isNull( "idEtapa" ) ? uuidObrigatorio( dados, "idEtapa" ) : null;
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.protocolos.AssinaturaModeloService().vincularEtapa( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), uuidObrigatorio( dados, "idAssinatura" ), idEtapa ) );
			return;
		}

		if( "REMOVER_ASSINATURA_MODELO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new br.com.argousForms.protocolos.AssinaturaModeloService().remover( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), uuidObrigatorio( dados, "idAssinatura" ) ) );
			return;
		}

		if( "LISTAR_MINHAS_TAREFAS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, processos.minhasTarefas( usuario ) );
			return;
		}

		if( "LISTAR_NOTIFICACOES".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, notificacoes.listar( usuario, dados.optInt( "limite", 100 ) ) );
			return;
		}

		if( "MARCAR_NOTIFICACAO_LIDA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, notificacoes.marcarLida( usuario, uuidObrigatorio( dados, "idNotificacao" ) ) );
			return;
		}

		if( "DECIDIR_RESPONSAVEL_NOTIFICACAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, notificacoes.decidirResponsavel( usuario,
				uuidObrigatorio( dados, "idNotificacao" ), dados.optBoolean( "manter", false ) ) );
			return;
		}

		if( "CONSULTAR_ETAPA_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().consultar( usuario, uuidObrigatorio( dados, "idEtapa" ) ) );
			return;
		}

		if( "CONSULTAR_DADO_ERP".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().consultarDadoErp( usuario, getServletContext(), uuidObrigatorio( dados, "idEtapa" ), dados.optString( "codigo", "" ), dados.optJSONObject( "parametros" ) ) );
			return;
		}

		if( "ASSUMIR_ETAPA_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().assumir( usuario, uuidObrigatorio( dados, "idEtapa" ) ) );
			return;
		}

		if( "DEVOLVER_ETAPA_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new MovimentoProcessoService().devolver( usuario, uuidObrigatorio( dados, "idEtapa" ), dados.optString( "motivo", "" ) ) );
			return;
		}

		if( "LIBERAR_ETAPA_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new MovimentoProcessoService().liberar( usuario, uuidObrigatorio( dados, "idEtapa" ) ) );
			return;
		}

		if( "SUSPENDER_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new MovimentoProcessoService().suspender( usuario, uuidObrigatorio( dados, "idEtapa" ), dados.optString( "motivo", "" ) ) );
			return;
		}

		if( "DECIDIR_SUSPENSAO_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idRetorno = dados.has( "idEtapaRetorno" ) && !dados.isNull( "idEtapaRetorno" ) ? uuidObrigatorio( dados, "idEtapaRetorno" ) : null;
			ArgousFormsJson.enviarSucesso( response, 200, new MovimentoProcessoService().decidirSuspensao( usuario,
				uuidObrigatorio( dados, "idProcesso" ), dados.optString( "desfecho", "" ), dados.optString( "motivo", "" ), idRetorno ) );
			return;
		}

		if( "SALVAR_ETAPA_PARCIAL".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().salvarParcial( usuario, uuidObrigatorio( dados, "idEtapa" ), dados.optJSONObject( "valores" ) ) );
			return;
		}

		if( "SALVAR_ETAPA_COMPLETA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().salvarCompleto( usuario, uuidObrigatorio( dados, "idEtapa" ), dados.optJSONObject( "valores" ) ) );
			return;
		}

		if( "FINALIZAR_ETAPA_PROCESSO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new PreenchimentoEtapaService().finalizar( usuario, getServletContext(), uuidObrigatorio( dados, "idEtapa" ),
				dados.optBoolean( "aceiteAviso", false ), dados.optString( "senha", "" ), request.getRemoteAddr(), request.getHeader( "User-Agent" ) ) );
			return;
		}

		if( "CONSULTAR_PROTOCOLO".equals( operacao ) ) {
			long inicio = System.nanoTime();
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			long sessaoConcluida = System.nanoTime();
			JSONObject resultado = protocolos.consultar( usuario, uuidObrigatorio( dados, "idProtocolo" ) );
			long consultaConcluida = System.nanoTime();
			ArgousFormsJson.enviarSucesso( response, 200, resultado );
			LOG.info( "CONSULTAR_PROTOCOLO resolver: sessao=" + ( sessaoConcluida - inicio ) / 1_000_000
				+ " ms, consulta=" + ( consultaConcluida - sessaoConcluida ) / 1_000_000
				+ " ms, resposta=" + ( System.nanoTime() - consultaConcluida ) / 1_000_000 + " ms" );
			return;
		}

		if( "CONSULTAR_PROTOCOLO_PUBLICADO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			int numeroVersao = dados.getInt( "numeroVersao" );
			UUID idProtocolo = uuidObrigatorio( dados, "idProtocolo" );
			JSONObject publicado = protocolos.consultarPublicado( usuario, idProtocolo, numeroVersao );
			publicado.put( "fluxo", fluxoProtocolos.consultarPublicado( usuario, idProtocolo, numeroVersao ) );
			ArgousFormsJson.enviarSucesso( response, 200, publicado );
			return;
		}

		if( "CRIAR_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 201, protocolos.criar( usuario, dados.optString( "titulo", "" ), dados.optString( "descricao", "" ) ) );
			return;
		}

		if( "EXCLUIR_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.excluir( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "DESCARTAR_RASCUNHO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.descartarRascunho( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "SALVAR_DADOS_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.salvarDados( usuario, uuidObrigatorio( dados, "idProtocolo" ),
				dados.has( "titulo" ) ? dados.optString( "titulo", "" ) : null,
				dados.has( "descricao" ) ? dados.optString( "descricao", "" ) : null,
				dados.has( "gestorFinaliza" ) ? dados.getBoolean( "gestorFinaliza" ) : null,
				dados.has( "prefixo" ) ? dados.optString( "prefixo", "" ) : null,
				dados.has( "sequencia" ) ? dados.optString( "sequencia", "" ) : null,
				dados.has( "permiteConvidados" ) ? dados.getBoolean( "permiteConvidados" ) : null ) );
			return;
		}

		if( "DEFINIR_ATIVACAO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !dados.has( "ativo" ) ) throw new ArgousFormsApiException( 400, "ATIVACAO_OBRIGATORIA", "Informe se o Protocolo ficará ativo." );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.definirAtivacao( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados.getBoolean( "ativo" ) ) );
			return;
		}

		if( "ASSOCIAR_PASTA_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.associarPasta( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidOpcional( dados, "idPasta" ) ) );
			return;
		}

		if( "SALVAR_FORMULARIO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !( dados.opt( "campos" ) instanceof JSONArray campos ) ) {
				throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "Informe a lista de campos do formulário." );
			}
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.salvarFormulario( usuario, uuidObrigatorio( dados, "idProtocolo" ),
				uuidOpcional( dados, "idFormulario" ), dados.optString( "titulo", "" ), dados.optString( "descricao", "" ), campos, dados.optJSONArray( "itens" ) ) );
			return;
		}

		if( "EXCLUIR_FORMULARIOS_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.excluirFormularios( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidOpcional( dados, "idFormulario" ) ) );
			return;
		}

		if( "CATALOGO_DESTINATARIOS_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.catalogo( usuario ) );
			return;
		}

		if( "SALVAR_GESTORES_ELEGIVEIS_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !( dados.opt( "regras" ) instanceof JSONArray regras ) ) throw new ArgousFormsApiException( 400, "REGRAS_INVALIDAS", "Informe a lista de gestores elegíveis." );
			ArgousFormsJson.enviarSucesso( response, 200, gestoresProtocolo.salvar( usuario, uuidObrigatorio( dados, "idProtocolo" ), regras ) );
			return;
		}

		if( "CATALOGO_VARIAVEIS_SISTEMA".equals( operacao ) ) {
			consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "variaveis", VariaveisSistema.catalogo() ) );
			return;
		}

		if( "LISTAR_RECURSOS_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.listarInstituicao( usuario ) );
			return;
		}

		if( "CONSULTAR_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, instituicao.consultar( usuario ) );
			return;
		}

		if( "SALVAR_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, instituicao.salvar( usuario, dados ) );
			return;
		}

		if( "ASSOCIAR_PASTA_RECURSOS_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.associarPastaInstituicao( usuario, uuidObrigatorio( dados, "idPasta" ) ) );
			return;
		}

		if( "REMOVER_RECURSO_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.removerInstituicao( usuario, uuidObrigatorio( dados, "idArquivoVersao" ) ) );
			return;
		}

		if( "ALTERAR_CODIGO_RECURSO_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.alterarCodigoInstituicao( usuario,
				uuidObrigatorio( dados, "idArquivoVersao" ), dados.optString( "codigo", "" ) ) );
			return;
		}

		if( "LISTAR_RECURSOS_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.listarProtocolo( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "REMOVER_RECURSO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.removerProtocolo( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idProtocoloRecurso" ) ) );
			return;
		}

		if( "ALTERAR_CODIGO_RECURSO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, recursos.alterarCodigoProtocolo( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idProtocoloRecurso" ), dados.optString( "codigo", "" ) ) );
			return;
		}

		if( "LISTAR_VARIAVEIS_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, variaveisInstituicao.listar( usuario ) );
			return;
		}

		if( "SALVAR_VARIAVEL_INSTITUICAO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			Integer id = idAtributo( dados, "idAtributo", false );
			Integer idPai = idAtributo( dados, "idAtributoPai", false );
			ArgousFormsJson.enviarSucesso( response, 200, variaveisInstituicao.salvar( usuario, id, idPai,
				dados.optString( "codigo", "" ), dados.optString( "tipo", "" ), dados.optString( "valor", "" ) ) );
			return;
		}

		if( "DEFINIR_VARIAVEL_INSTITUICAO_ATIVA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !( dados.opt( "ativa" ) instanceof Boolean ) ) {
				throw new ArgousFormsApiException( 400, "SITUACAO_INVALIDA", "Informe se a variável deve ficar ativa." );
			}
			ArgousFormsJson.enviarSucesso( response, 200, variaveisInstituicao.definirAtiva( usuario,
				idAtributo( dados, "idAtributo", true ), dados.optBoolean( "ativa" ) ) );
			return;
		}

		if( "CONSULTAR_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.consultar( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "PUBLICAR_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.publicar( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "SALVAR_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvar( usuario, uuidObrigatorio( dados, "idProtocolo" ),
				dados.optJSONArray( "etapas" ), dados.optJSONArray( "ligacoes" ), dados.optString( "inicio", null ) ) );
			return;
		}

		if( "INCLUIR_ETAPA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.incluirEtapa( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados ) );
			return;
		}

		if( "INCLUIR_DECISAO_SOLTA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.incluirDecisaoSolta( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados ) );
			return;
		}

		if( "EXCLUIR_DECISAO_SOLTA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.excluirDecisaoSolta( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idDecisao" ) ) );
			return;
		}

		if( "LIGAR_ENTRADA_DECISAO_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.ligarEntradaDecisao( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados.getString( "tipoOrigem" ), uuidObrigatorio( dados, "idOrigem" ), uuidObrigatorio( dados, "idDecisao" ) ) );
			return;
		}

		if( "SALVAR_LADOS_DECISAO_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvarLadosDecisao( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idDecisao" ), dados ) );
			return;
		}

		if( "SALVAR_LADOS_ETAPA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			String hashSessao = autenticacao.hashSessaoParaGravacao( tokenSessao( request ) );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvarLadosEtapa( hashSessao, uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idVersao" ), uuidObrigatorio( dados, "idEtapa" ), dados ) );
			return;
		}

		if( "SALVAR_VISAO_FLUXO_PROTOCOLO".equals( operacao ) ) {
			String hashSessao = autenticacao.hashSessaoParaGravacao( tokenSessao( request ) );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvarVisao( hashSessao, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idVersao" ), dados ) );
			return;
		}

		if( "SALVAR_TIPO_LIGACAO_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvarTipoLigacao( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados.getString( "tipoLigacao" ) ) );
			return;
		}

		if( "ALTERAR_ETAPA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.alterarEtapa( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idEtapa" ), dados ) );
			return;
		}

		if( "EXCLUIR_ETAPA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.excluirEtapa( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idEtapa" ) ) );
			return;
		}

		if( "EXCLUIR_LIGACAO_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.excluirLigacao( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idLigacao" ) ) );
			return;
		}

		if( "DEFINIR_ETAPA_INICIAL_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.definirInicio( usuario, uuidObrigatorio( dados, "idProtocolo" ), dados.isNull( "idEtapa" ) ? null : uuidObrigatorio( dados, "idEtapa" ) ) );
			return;
		}

		if( "DEFINIR_SAIDAS_ETAPA_FLUXO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.definirSaidas( usuario, uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idOrigem" ), dados.optJSONArray( "saidas" ) ) );
			return;
		}

		if( "VERIFICAR_RASCUNHO_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.verificarRascunho( usuario, uuidObrigatorio( dados, "idProtocolo" ) ) );
			return;
		}

		if( "SALVAR_POSICOES_FLUXO_PROTOCOLO".equals( operacao ) ) {
			long inicioOperacao = System.nanoTime();
			String hashSessao = autenticacao.hashSessaoParaGravacao( tokenSessao( request ) );
			long hashCalculado = System.nanoTime();
			JSONObject resultado = fluxoProtocolos.salvarPosicoes( hashSessao, uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idVersao" ), dados.optJSONArray( "posicoes" ) );
			long servicoConcluido = System.nanoTime();
			ArgousFormsJson.enviarSucesso( response, 200, resultado );
			LOG.info( "SALVAR_POSICOES_FLUXO_PROTOCOLO resolver: hash=" + ( hashCalculado - inicioOperacao ) / 1_000_000
				+ " ms, servico=" + ( servicoConcluido - hashCalculado ) / 1_000_000
				+ " ms, resposta=" + ( System.nanoTime() - servicoConcluido ) / 1_000_000 + " ms" );
			return;
		}
		if( "SALVAR_DESTINATARIOS_ETAPA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, fluxoProtocolos.salvarDestinatarios( usuario, uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idEtapa" ), dados.optJSONArray( "destinatarios" ) ) );
			return;
		}

		if( "SALVAR_VARIAVEL_PROTOCOLO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.salvarVariavel( usuario, uuidObrigatorio( dados, "idProtocolo" ),
				uuidOpcional( dados, "idVariavel" ), dados.optString( "codigo", "" ), dados.optString( "nome", "" ),
				dados.optString( "tipo", "" ), dados.optString( "descricao", "" ), dados.optJSONObject( "definicao" ) ) );
			return;
		}

		if( "SALVAR_CAMPOS_MODELO_PDF".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.salvarCamposPdf( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), dados.optJSONArray( "campos" ) ) );
			return;
		}

		if( "SALVAR_GEOMETRIA_ESPACOS_PDF".equals( operacao ) ) {
			long inicio = System.nanoTime();
			String hashSessao = autenticacao.hashSessaoParaGravacao( tokenSessao( request ) );
			long hashCalculado = System.nanoTime();
			JSONObject resultado = protocolos.atualizarGeometriaEspacosPdf( hashSessao, uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idVersao" ), uuidObrigatorio( dados, "idModelo" ),
				uuidObrigatorio( dados, "idModeloVersao" ), dados.optJSONArray( "campos" ) );
			long servicoConcluido = System.nanoTime();
			ArgousFormsJson.enviarSucesso( response, 200, resultado );
			LOG.info( "SALVAR_GEOMETRIA_ESPACOS_PDF resolver: hash=" + ( hashCalculado - inicio ) / 1_000_000
				+ " ms, servico=" + ( servicoConcluido - hashCalculado ) / 1_000_000
				+ " ms, resposta=" + ( System.nanoTime() - servicoConcluido ) / 1_000_000 + " ms" );
			return;
		}

		if( "INCLUIR_ESPACO_PDF".equals( operacao ) ) {
			ArgousFormsJson.enviarSucesso( response, 201, protocolos.incluirEspacoPdf(
				autenticacao.hashSessaoParaGravacao( tokenSessao( request ) ), uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idVersao" ), uuidObrigatorio( dados, "idModelo" ),
				uuidObrigatorio( dados, "idModeloVersao" ), dados.optJSONObject( "campo" ) ) );
			return;
		}

		if( "EXCLUIR_ESPACO_PDF".equals( operacao ) ) {
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.excluirEspacoPdf(
				autenticacao.hashSessaoParaGravacao( tokenSessao( request ) ), uuidObrigatorio( dados, "idProtocolo" ),
				uuidObrigatorio( dados, "idVersao" ), uuidObrigatorio( dados, "idModelo" ),
				uuidObrigatorio( dados, "idModeloVersao" ), uuidObrigatorio( dados, "idCampo" ) ) );
			return;
		}

		if( "ATUALIZAR_ESPACOS_MODELO_PDF".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.atualizarEspacosPdf( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), dados.optJSONArray( "campos" ) ) );
			return;
		}

		if( "MAPEAR_CAMPOS_MODELO_PDF".equals( operacao ) ) {
			long inicio = System.nanoTime();
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			long sessaoConcluida = System.nanoTime();
			JSONObject resultado = protocolos.mapearCamposPdf( usuario,
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ),
				dados.optJSONArray( "campos" ), dados.optBoolean( "criarTodos" ) );
			long gravacaoConcluida = System.nanoTime();
			ArgousFormsJson.enviarSucesso( response, 200, resultado );
			LOG.info( "MAPEAR_CAMPOS_MODELO_PDF resolver: sessao=" + ( sessaoConcluida - inicio ) / 1_000_000
				+ " ms, gravacao=" + ( gravacaoConcluida - sessaoConcluida ) / 1_000_000
				+ " ms, resposta=" + ( System.nanoTime() - gravacaoConcluida ) / 1_000_000 + " ms" );
			return;
		}

		if( "MAPEAR_MARCAS_MODELO_WORD".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.mapearMarcasWord( usuario, getServletContext(),
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ), dados.optJSONArray( "campos" ), dados.optBoolean( "criarTodos" ) ) );
			return;
		}

		if( "CONSULTAR_MARCAS_MODELO_WORD".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.consultarMarcasWord( usuario, getServletContext(),
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ) ) );
			return;
		}

		if( "GERAR_FORMULARIO_DO_MODELO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, protocolos.gerarFormularioDoModelo( usuario, getServletContext(),
				uuidObrigatorio( dados, "idProtocolo" ), uuidObrigatorio( dados, "idModelo" ),
				dados.has( "idEtapa" ) && !dados.isNull( "idEtapa" ) ? uuidObrigatorio( dados, "idEtapa" ) : null,
				dados.optJSONObject( "novaEtapa" ) ) );
			return;
		}

		if( "LISTAR_PASTA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, documentos.listarPasta( usuario, uuidOpcional( dados, "idPasta" ) ) );
			return;
		}

		if( "CONSULTAR_ARQUIVO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, documentos.consultarArquivo( usuario, uuidObrigatorio( dados, "idArquivo" ) ) );
			return;
		}

		if( "SALVAR_ARQUIVO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			String vencimento = dados.has( "vencimento" ) ? dados.optString( "vencimento", "" ) : null;
			ArgousFormsJson.enviarSucesso( response, 200, documentos.salvarArquivo( usuario, uuidObrigatorio( dados, "idArquivo" ),
				dados.optString( "titulo", "" ), dados.optString( "descricao", "" ), dados.optString( "classificacao", "" ), vencimento ) );
			return;
		}

		if( "CRIAR_PASTA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			UUID idPai = uuidObrigatorio( dados, "idPastaPai" );
			String nome = ArgousFormsJson.getStringObrigatoria( dados, "nome", true );
			String descricao = dados.optString( "descricao", "" );
			ArgousFormsJson.enviarSucesso( response, 201, documentos.criarPasta( usuario, idPai, nome, descricao ) );
			return;
		}

		if( "ENVIAR_ARQUIVO_LIXEIRA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, documentos.enviarArquivoLixeira( usuario, uuidObrigatorio( dados, "idArquivo" ) ) );
			return;
		}

		if( "CONTAR_PASTA_LIXEIRA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, documentos.contarPastaLixeira( usuario, uuidObrigatorio( dados, "idPasta" ) ) );
			return;
		}

		if( "ENVIAR_PASTA_LIXEIRA".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			ArgousFormsJson.enviarSucesso( response, 200, documentos.enviarPastaLixeira( usuario, uuidObrigatorio( dados, "idPasta" ), dados.optInt( "quantidade", -1 ) ) );
			return;
		}

		if( "VERIFICAR_MONGODB".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !usuario.papeis().contains( "CONSULTA_DOCUMENTOS" ) ) {
				throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode consultar documentos." );
			}
			JSONObject estado = new JSONObject().put( "limiteBytes", uploadArquivo.limiteBytes() );
			try ( MongoArmazenamento mongo = new MongoArmazenamento( getServletContext() ) ) {
				mongo.verificar();
				estado.put( "disponivel", true );
			} catch ( Exception e ) {
				estado.put( "disponivel", false );
				estado.put( "mensagem", e instanceof ArgousFormsApiException ? e.getMessage() : "O armazenamento de arquivos não está respondendo." );
			}
			ArgousFormsJson.enviarSucesso( response, 200, estado );
			return;
		}

		if( "LISTAR_CONEXOES_ATIVAS".equals( operacao ) ) {
			JSONArray conexoes = new JSONArray();
			for( AutenticacaoLocalService.ConexaoAtiva conexao : autenticacao.listarConexoes( tokenSessao( request ) ) ) {
				JSONObject item = new JSONObject();
				item.put( "idLogin", conexao.idLogin().toString() );
				item.put( "inicio", conexao.inicio().toString() );
				item.put( "ultimoAcesso", conexao.ultimoAcesso() == null ? JSONObject.NULL : conexao.ultimoAcesso().toString() );
				item.put( "validade", conexao.validade().toString() );
				item.put( "enderecoIp", conexao.enderecoIp() );
				item.put( "agente", conexao.agente() );
				item.put( "atual", conexao.atual() );
				conexoes.put( item );
			}
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "conexoes", conexoes ) );
			return;
		}

		if( "ENCERRAR_CONEXAO".equals( operacao ) ) {
			UUID idLogin = uuidObrigatorio( dados, "idLogin" );
			boolean atual = autenticacao.encerrarConexao( tokenSessao( request ), idLogin );
			if( atual ) definirCookieSessao( request, response, "", 0 );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "conexaoEncerrada", true, "atual", atual ) ) );
			return;
		}

		if( "ENCERRAR_OUTRAS_CONEXOES".equals( operacao ) ) {
			int quantidade = autenticacao.encerrarOutrasConexoes( tokenSessao( request ) );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "conexoesEncerradas", quantidade ) );
			return;
		}

		if( "SAIR".equals( operacao ) ) {
			autenticacao.sair( tokenSessao( request ) );
			definirCookieSessao( request, response, "", 0 );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "sessaoEncerrada", true ) ) );
			return;
		}

		if( "ALTERAR_SENHA".equals( operacao ) ) {
			limiteLogin.verificar( request.getRemoteAddr() );
			String senhaAtual = ArgousFormsJson.getStringObrigatoria( dados, "senhaAtual", false );
			String senhaNova = ArgousFormsJson.getStringObrigatoria( dados, "senhaNova", false );
			autenticacao.alterarSenha( tokenSessao( request ), senhaAtual, senhaNova );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "senhaAlterada", true ) ) );
			return;
		}

		if( "LISTAR_PESSOAS_USUARIOS".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario usuario = consultarUsuario( request, response );
			if( !usuario.papeis().contains( "ADMINISTRADOR_USUARIOS" ) ) {
				throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode consultar pessoas e usuários." );
			}
			ArgousFormsJson.enviarSucesso( response, 200, pessoasUsuarios.listar() );
			return;
		}

		if( "ACEITAR_CONVITE".equals( operacao ) ) {
			limiteCadastro.verificar( request.getRemoteAddr() );
			manutencaoUsuarios.confirmarConvite( ArgousFormsJson.getStringObrigatoria( dados, "email", true ),
				ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ), ArgousFormsJson.getStringObrigatoria( dados, "senha", false ), getServletContext() );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "conviteAceito", true ) );
			return;
		}

		if( "CATALOGO_CADASTRAL".equals( operacao ) || "CONSULTAR_CADASTRO".equals( operacao ) || "MEU_CONTEXTO_ORGANIZACAO".equals( operacao )
			|| "LOCALIZAR_PESSOA".equals( operacao ) || "SALVAR_PESSOA".equals( operacao ) || "SALVAR_USUARIO".equals( operacao )
			|| "SALVAR_MEUS_DADOS".equals( operacao ) || "CONFIRMAR_TROCA_EMAIL".equals( operacao )
			|| "ATUALIZAR_MEUS_DADOS_PESSOAIS".equals( operacao ) || "ATUALIZAR_MEUS_DOCUMENTOS".equals( operacao ) || "SOLICITAR_TROCA_MEU_EMAIL".equals( operacao )
			|| "SOLICITAR_TROCA_MEU_CELULAR".equals( operacao ) || "CONFIRMAR_TROCA_MEU_CELULAR".equals( operacao )
			|| "REMOVER_USUARIO".equals( operacao ) || "REMOVER_PESSOA".equals( operacao ) || "REENVIAR_CONVITE_USUARIO".equals( operacao ) ) {
			AutenticacaoLocalService.Usuario autenticado = consultarUsuario( request, response );
			boolean administrador = autenticado.papeis().contains( "ADMINISTRADOR_USUARIOS" );
			boolean autogestao = autenticado.papeis().contains( "AUTOGESTAO" );
			if( !administrador && !( autogestao && ( "CATALOGO_CADASTRAL".equals( operacao ) || "CONSULTAR_CADASTRO".equals( operacao ) || "MEU_CONTEXTO_ORGANIZACAO".equals( operacao )
				|| "SALVAR_MEUS_DADOS".equals( operacao ) || "CONFIRMAR_TROCA_EMAIL".equals( operacao )
				|| "ATUALIZAR_MEUS_DADOS_PESSOAIS".equals( operacao ) || "ATUALIZAR_MEUS_DOCUMENTOS".equals( operacao ) || "SOLICITAR_TROCA_MEU_EMAIL".equals( operacao )
				|| "SOLICITAR_TROCA_MEU_CELULAR".equals( operacao ) || "CONFIRMAR_TROCA_MEU_CELULAR".equals( operacao ) ) ) ) {
				throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode executar esta operação." );
			}
			if( "CATALOGO_CADASTRAL".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, pessoasUsuarios.catalogo() );
				return;
			}
			if( "MEU_CONTEXTO_ORGANIZACAO".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, pessoasUsuarios.contextoOrganizacao( autenticado.idUsuario() ) );
				return;
			}
			if( "CONSULTAR_CADASTRO".equals( operacao ) ) {
				UUID idUsuario = administrador ? uuidOpcional( dados, "idUsuario" ) : autenticado.idUsuario();
				UUID idPessoa = administrador && idUsuario == null ? uuidOpcional( dados, "idPessoa" ) : null;
				if( idUsuario == null && idPessoa == null ) idUsuario = autenticado.idUsuario();
				JSONObject cadastro = pessoasUsuarios.consultar( idPessoa, idUsuario );
				if( cadastro == null ) throw new ArgousFormsApiException( 404, "CADASTRO_NAO_ENCONTRADO", "Cadastro não encontrado." );
				ArgousFormsJson.enviarSucesso( response, 200, cadastro );
				return;
			}
			if( "LOCALIZAR_PESSOA".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, manutencaoUsuarios.localizar( dados.optInt( "idPais", -1 ), dados.optString( "numero", "" ) ) );
				return;
			}
			if( "SALVAR_PESSOA".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "idPessoa", manutencaoUsuarios.salvarPessoa( dados ).toString() ) );
				return;
			}
			if( "ATUALIZAR_MEUS_DADOS_PESSOAIS".equals( operacao ) || "ATUALIZAR_MEUS_DOCUMENTOS".equals( operacao ) ) {
				if( "ATUALIZAR_MEUS_DADOS_PESSOAIS".equals( operacao ) ) manutencaoUsuarios.atualizarDadosPessoais( autenticado.idUsuario(), dados );
				else manutencaoUsuarios.atualizarDocumentos( autenticado.idUsuario(), dados );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "salvo", true ) );
				return;
			}
			if( "SOLICITAR_TROCA_MEU_EMAIL".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "emailEnviado", manutencaoUsuarios.solicitarTrocaEmail( autenticado.idUsuario(), ArgousFormsJson.getStringObrigatoria( dados, "email", true ), getServletContext() ) ) );
				return;
			}
			if( "SOLICITAR_TROCA_MEU_CELULAR".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "emailEnviado", manutencaoUsuarios.solicitarTrocaCelular( autenticado.idUsuario(), ArgousFormsJson.getStringObrigatoria( dados, "celular", true ), getServletContext() ) ) );
				return;
			}
			if( "CONFIRMAR_TROCA_MEU_CELULAR".equals( operacao ) ) {
				manutencaoUsuarios.confirmarTrocaCelular( autenticado.idUsuario(), ArgousFormsJson.getStringObrigatoria( dados, "celular", true ), ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ), getServletContext() );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "celularConfirmado", true ) );
				return;
			}
			if( "REMOVER_USUARIO".equals( operacao ) ) {
				manutencaoUsuarios.excluirUsuario( uuidObrigatorio( dados, "idUsuario" ), autenticado.idUsuario() );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "removido", true ) );
				return;
			}
			if( "REENVIAR_CONVITE_USUARIO".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "emailEnviado", manutencaoUsuarios.reenviarConvite( uuidObrigatorio( dados, "idUsuario" ), getServletContext() ) ) );
				return;
			}
			if( "REMOVER_PESSOA".equals( operacao ) ) {
				manutencaoUsuarios.excluirPessoa( uuidObrigatorio( dados, "idPessoa" ) );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "removido", true ) );
				return;
			}
			if( "SALVAR_USUARIO".equals( operacao ) || "SALVAR_MEUS_DADOS".equals( operacao ) ) {
				ManutencaoUsuarioService.Resultado resultado = manutencaoUsuarios.salvar( dados, autenticado.idUsuario(), "SALVAR_MEUS_DADOS".equals( operacao ), getServletContext() );
				JSONObject resposta = new JSONObject().put( "idUsuario", resultado.idUsuario().toString() )
					.put( "emailEnviado", resultado.emailEnviado() ).put( "confirmacaoPendente", resultado.confirmacaoPendente() );
				if( resultado.idConfirmacao() != null ) resposta.put( "idConfirmacao", resultado.idConfirmacao().toString() );
				ArgousFormsJson.enviarSucesso( response, 200, resposta );
				return;
			}
			manutencaoUsuarios.confirmarTrocaEmail( ArgousFormsJson.getStringObrigatoria( dados, "email", true ),
				ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ), autenticado.idUsuario(), getServletContext() );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "emailConfirmado", true ) );
			return;
		}

		if( "LISTAR_ACESSOS".equals( operacao ) || "SALVAR_PAPEL".equals( operacao ) || "SALVAR_PERFIL".equals( operacao ) || "REMOVER_PAPEL".equals( operacao ) || "REMOVER_PERFIL".equals( operacao ) ) {
			exigirGestorAcessos( request );
			if( "LISTAR_ACESSOS".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, acessos.listar() );
				return;
			}
			if( "REMOVER_PAPEL".equals( operacao ) || "REMOVER_PERFIL".equals( operacao ) ) {
				UUID id = uuidObrigatorio( dados, "id" );
				String acao = "REMOVER_PAPEL".equals( operacao ) ? acessos.removerPapel( id ) : acessos.removerPerfil( id );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "acao", acao ) ) );
				return;
			}
			UUID id = uuidOpcional( dados, "id" );
			String codigo = ArgousFormsJson.getStringObrigatoria( dados, "codigo", true );
			String nome = ArgousFormsJson.getStringObrigatoria( dados, "nome", true );
			String descricao = ArgousFormsJson.getStringObrigatoria( dados, "descricao", true );
			Object ativo = dados.opt( "ativo" );
			if( !( ativo instanceof Boolean ) ) throw new ArgousFormsApiException( 400, "ESTADO_INVALIDO", "Informe se o registro está ativo." );
			if( "SALVAR_PAPEL".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "idPapel", acessos.salvarPapel( id, codigo, nome, descricao, (Boolean) ativo ).toString() ) ) );
				return;
			}
			if( !( dados.opt( "papeis" ) instanceof JSONArray papeis ) ) throw new ArgousFormsApiException( 400, "PAPEIS_INVALIDOS", "Informe a lista de papéis do perfil." );
			List<UUID> idsPapeis = new ArrayList<>();
			for( int indice = 0; indice < papeis.length(); indice++ ) {
				if( !( papeis.get( indice ) instanceof String texto ) ) throw new ArgousFormsApiException( 400, "PAPEIS_INVALIDOS", "Informe identificadores válidos para os papéis." );
				try {
					idsPapeis.add( UUID.fromString( texto ) );
				} catch ( IllegalArgumentException e ) {
					throw new ArgousFormsApiException( 400, "PAPEIS_INVALIDOS", "Informe identificadores válidos para os papéis." );
				}
			}
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "idPerfil", acessos.salvarPerfil( id, codigo, nome, descricao, (Boolean) ativo, idsPapeis ).toString() ) ) );
			return;
		}

		if( "LISTAR_ORGANIZACAO".equals( operacao ) || "LISTAR_PENDENCIAS_ORGANIZACAO".equals( operacao ) || "SALVAR_GRUPO".equals( operacao ) || "CRIAR_TAG".equals( operacao ) || "ALTERAR_TAG".equals( operacao )
			|| "REMOVER_GRUPO".equals( operacao ) || "REMOVER_TAG".equals( operacao )
			|| "LISTAR_VINCULOS_ORGANIZACAO".equals( operacao ) || "SALVAR_VINCULO_GRUPO".equals( operacao )
			|| "SALVAR_TAG_USUARIO".equals( operacao ) || "SALVAR_TAG_VINCULO".equals( operacao ) || "ATRIBUIR_TAG_NO_GRUPO".equals( operacao ) ) {
			exigirGestorGruposTags( request );
			if( "LISTAR_PENDENCIAS_ORGANIZACAO".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, organizacao.pendencias() );
				return;
			}
			if( "LISTAR_VINCULOS_ORGANIZACAO".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, vinculosOrganizacao.listar() );
				return;
			}
			if( "REMOVER_GRUPO".equals( operacao ) ) {
				int idGrupo = dados.optInt( "idGrupo", -1 );
				if( idGrupo <= 0 ) throw new ArgousFormsApiException( 400, "GRUPO_INVALIDO", "Informe um grupo válido." );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "acao", organizacao.removerGrupo( idGrupo ) ) );
				return;
			}
			if( "REMOVER_TAG".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "acao", organizacao.removerTag( ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ) ) ) );
				return;
			}
			if( "ATRIBUIR_TAG_NO_GRUPO".equals( operacao ) ) {
				int idGrupo = dados.optInt( "idGrupo", -1 );
				if( idGrupo <= 0 ) throw new ArgousFormsApiException( 400, "GRUPO_INVALIDO", "Informe um grupo válido." );
				vinculosOrganizacao.atribuirTagNoGrupo( uuidObrigatorio( dados, "idUsuario" ), idGrupo, ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ) );
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "salvo", true ) );
				return;
			}
			if( "SALVAR_VINCULO_GRUPO".equals( operacao ) || "SALVAR_TAG_USUARIO".equals( operacao ) || "SALVAR_TAG_VINCULO".equals( operacao ) ) {
				UUID idUsuario = uuidObrigatorio( dados, "idUsuario" );
				Object valorAtivo = dados.opt( "ativo" );
				if( !( valorAtivo instanceof Boolean ativo ) ) throw new ArgousFormsApiException( 400, "ESTADO_INVALIDO", "Informe se o vínculo está ativo." );
				if( "SALVAR_TAG_USUARIO".equals( operacao ) ) vinculosOrganizacao.salvarTagUsuario( idUsuario, ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ), ativo );
				else {
					int idGrupo = dados.optInt( "idGrupo", -1 );
					if( idGrupo <= 0 ) throw new ArgousFormsApiException( 400, "GRUPO_INVALIDO", "Informe um grupo válido." );
					if( "SALVAR_TAG_VINCULO".equals( operacao ) ) vinculosOrganizacao.salvarTagVinculo( idUsuario, idGrupo, ArgousFormsJson.getStringObrigatoria( dados, "codigo", true ), ativo );
					else vinculosOrganizacao.salvarVinculo( idUsuario, idGrupo, ativo );
				}
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject().put( "salvo", true ) );
				return;
			}
			if( "LISTAR_ORGANIZACAO".equals( operacao ) ) {
				ArgousFormsJson.enviarSucesso( response, 200, organizacao.listar() );
				return;
			}
			if( "SALVAR_GRUPO".equals( operacao ) ) {
				Integer idGrupo = null;
				if( dados.has( "idGrupo" ) && !dados.isNull( "idGrupo" ) ) {
					Object valor = dados.get( "idGrupo" );
					if( !( valor instanceof Integer id ) || id <= 0 ) throw new ArgousFormsApiException( 400, "GRUPO_INVALIDO", "Identificador do grupo inválido." );
					idGrupo = id;
				}
				String nome = ArgousFormsJson.getStringObrigatoria( dados, "nome", true );
				Object ativo = dados.opt( "ativo" );
				if( !( ativo instanceof Boolean ) ) throw new ArgousFormsApiException( 400, "GRUPO_INVALIDO", "Informe se o grupo está ativo." );
				if( !( dados.opt( "tags" ) instanceof JSONArray tags ) ) throw new ArgousFormsApiException( 400, "TAGS_GRUPO_INVALIDAS", "Informe a lista de tags do grupo." );
				List<String> codigosTags = new ArrayList<>();
				for( int indice = 0; indice < tags.length(); indice++ ) {
					if( !( tags.get( indice ) instanceof String codigoTag ) ) throw new ArgousFormsApiException( 400, "TAGS_GRUPO_INVALIDAS", "Informe códigos válidos para as tags do grupo." );
					codigosTags.add( codigoTag );
				}
				Integer idGrupoSuperior = null;
				if( dados.has( "idGrupoSuperior" ) && !dados.isNull( "idGrupoSuperior" ) ) {
					Object valorSuperior = dados.get( "idGrupoSuperior" );
					if( !( valorSuperior instanceof Integer superior ) || superior <= 0 ) throw new ArgousFormsApiException( 400, "GRUPO_SUPERIOR_INVALIDO", "Informe um departamento superior válido." );
					idGrupoSuperior = superior;
				}
				ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "idGrupo", organizacao.salvarGrupo( idGrupo, nome, (Boolean) ativo, codigosTags, idGrupoSuperior ) ) ) );
				return;
			}
			String codigo = ArgousFormsJson.getStringObrigatoria( dados, "codigo", true );
			Object grupo = dados.opt( "grupo" );
			Object usuario = dados.opt( "usuario" );
			Object vinculo = dados.opt( "vinculo" );
			if( !( grupo instanceof Boolean ) || !( usuario instanceof Boolean ) || !( vinculo instanceof Boolean ) ) {
				throw new ArgousFormsApiException( 400, "TIPO_TAG_INVALIDO", "Informe as três aplicações da tag como verdadeiro ou falso." );
			}
			String descricao = dados.optString( "descricao", "" );
			String nomeExibicao = dados.optString( "nomeExibicao", "" );
			Object valorRestrita = dados.opt( "restrita" );
			boolean restrita = valorRestrita instanceof Boolean valor && valor;
			String codigoSalvo;
			if( "ALTERAR_TAG".equals( operacao ) ) {
				Object ativa = dados.opt( "ativa" );
				if( !( ativa instanceof Boolean ) ) throw new ArgousFormsApiException( 400, "TAG_INVALIDA", "Informe se a tag está ativa." );
				codigoSalvo = organizacao.alterarTag( codigo, descricao, (Boolean) grupo, (Boolean) usuario, (Boolean) vinculo, (Boolean) ativa, nomeExibicao, restrita );
			} else {
				codigoSalvo = organizacao.criarTag( codigo, descricao, (Boolean) grupo, (Boolean) usuario, (Boolean) vinculo, nomeExibicao, restrita );
			}
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "codigo", codigoSalvo ) ) );
			return;
		}

		if( !"CADASTRAR_USUARIO".equals( operacao ) && !"CONFIRMAR_EMAIL".equals( operacao ) && !"REENVIAR_CONFIRMACAO".equals( operacao ) ) {
			throw new ArgousFormsApiException( 404, "OPERACAO_NAO_ENCONTRADA", "Operação não encontrada." );
		}

		// Não confiar em X-Forwarded-For fornecido diretamente pelo cliente.
		limiteCadastro.verificar( request.getRemoteAddr() );
		String email = ArgousFormsJson.getStringObrigatoria( dados, "email", true );
		if( "CONFIRMAR_EMAIL".equals( operacao ) ) {
			String codigo = ArgousFormsJson.getStringObrigatoria( dados, "codigo", false );
			String identificador = ArgousFormsJson.getStringObrigatoria( dados, "idConfirmacao", true );
			UUID id;
			try {
				id = UUID.fromString( identificador );
			} catch ( IllegalArgumentException e ) {
				throw new ArgousFormsApiException( 400, "CONFIRMACAO_INVALIDA", "Identificador de confirmação inválido." );
			}

			CadastroService.daInstalacao( getServletContext() ).confirmar( email, id, codigo );
			ArgousFormsJson.enviarSucesso( response, 200, new JSONObject( Map.of( "emailConfirmado", true, "autenticada", false ) ) );
			return;
		}

		String senha = ArgousFormsJson.getStringObrigatoria( dados, "senha", false );
		CadastroService.Resultado resultado;
		if( "CADASTRAR_USUARIO".equals( operacao ) ) {
			String nome = ArgousFormsJson.getStringObrigatoria( dados, "nome", true );
			resultado = CadastroService.daInstalacao( getServletContext() ).cadastrar( nome, email, senha );
		} else {
			resultado = CadastroService.daInstalacao( getServletContext() ).reenviar( email, senha );
		}

		ArgousFormsJson.enviarSucesso( response, 202, new JSONObject( Map.of(
			"idConfirmacao", resultado.idConfirmacao().toString(), "confirmacaoPendente", true,
			"emailEnviado", resultado.emailEnviado(), "mensagem", resultado.emailEnviado()
				? "Digite o código enviado ao seu e-mail."
				: "O cadastro permanece pendente, mas o envio não foi confirmado. Aguarde um minuto e solicite outro código." ) ) );
	}

	private void verificarBanco() throws ArgousFormsApiException {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			if( conexao == null ) throw new IllegalStateException( "O pool não retornou uma conexão." );
		} catch ( Exception e ) {
			throw new ArgousFormsApiException( 503, "BANCO_INDISPONIVEL", "Não foi possível conectar ao banco de dados." );
		}
	}

	private void exigirGestorGruposTags( HttpServletRequest request ) throws Exception {

		AutenticacaoLocalService.Usuario usuario = autenticacao.consultar( tokenSessao( request ) );
		if( !usuario.papeis().contains( "GESTOR_GRUPOS_TAGS" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode administrar grupos e tags." );
		}
	}

	private void exigirGestorAcessos( HttpServletRequest request ) throws Exception {

		AutenticacaoLocalService.Usuario usuario = autenticacao.consultar( tokenSessao( request ) );
		if( !usuario.papeis().contains( "GESTOR_ACESSOS" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode administrar papéis e perfis." );
		}
	}

	private UUID uuidObrigatorio( JSONObject dados, String campo ) throws ArgousFormsApiException {

		UUID id = uuidOpcional( dados, campo );
		if( id == null ) throw new ArgousFormsApiException( 400, "IDENTIFICADOR_INVALIDO", "Informe um identificador válido." );
		return id;
	}

	private Integer idAtributo( JSONObject dados, String campo, boolean obrigatorio ) throws ArgousFormsApiException {

		Object valor = dados.opt( campo );
		if( ( valor == null || JSONObject.NULL.equals( valor ) ) && !obrigatorio ) return null;
		if( !( valor instanceof Integer numero ) || numero <= 0 ) {
			throw new ArgousFormsApiException( 400, "IDENTIFICADOR_INVALIDO", "Informe um identificador de atributo válido." );
		}
		return numero;
	}

	private Integer diasVencimento( JSONObject dados ) throws ArgousFormsApiException {

		Object valor = dados.opt( "diasVencimento" );
		if( valor == null || JSONObject.NULL.equals( valor ) ) return null;
		if( !( valor instanceof Integer dias ) || dias < 1 || dias > Short.MAX_VALUE ) {
			throw new ArgousFormsApiException( 400, "VENCIMENTO_INVALIDO", "Informe um prazo de 1 a 32767 dias ou deixe sem vencimento." );
		}
		return dias;
	}

	private UUID uuidOpcional( JSONObject dados, String campo ) throws ArgousFormsApiException {

		Object valor = dados.opt( campo );
		if( valor == null || JSONObject.NULL.equals( valor ) ) return null;
		if( !( valor instanceof String texto ) ) throw new ArgousFormsApiException( 400, "IDENTIFICADOR_INVALIDO", "Informe um identificador válido." );
		try {
			return UUID.fromString( texto );
		} catch ( IllegalArgumentException e ) {
			throw new ArgousFormsApiException( 400, "IDENTIFICADOR_INVALIDO", "Informe um identificador válido." );
		}
	}

	private void verificarOrigemLocal() throws ArgousFormsApiException {

		boolean encontrada;
		
		try ( Conexao conexao = PoolDeConexoes.getConexao(); Query query = new Query( conexao ) ) {
			query.setSQL( "select ID_ORIGEM_LOGIN from Cadastro.ORIGENS_LOGIN where CD_ORIGEM = :codigo" );
			query.setParameter( "codigo", 1 );
			query.executeQuery();
			encontrada = !query.isEmpty();
		} catch ( Exception e ) {
			throw new ArgousFormsApiException( 503, "ORIGEM_LOCAL_CONSULTA_FALHOU", "Não foi possível consultar a origem de login local." );
		}

		if( !encontrada ) {
			throw new ArgousFormsApiException( 503, "ORIGEM_LOCAL_AUSENTE", "A origem de login local (CD_ORIGEM = 1) não foi cadastrada." );
		}
	}

	private JSONObject lerRequisicao( HttpServletRequest request ) throws IOException, ArgousFormsApiException {

		String contentType = request.getContentType();
		if( contentType == null || !"application/json".equalsIgnoreCase( contentType.split( ";", 2 )[ 0 ].strip() ) ) {
			throw new ArgousFormsApiException( 415, "CONTENT_TYPE_INVALIDO", "Utilize Content-Type application/json." );
		}

		if( request.getContentLengthLong() > TAMANHO_MAXIMO_REQUEST ) {
			throw payloadMuitoGrande();
		}

		byte[] corpo = request.getInputStream().readNBytes( TAMANHO_MAXIMO_REQUEST + 1 );
		if( corpo.length > TAMANHO_MAXIMO_REQUEST ) {
			throw payloadMuitoGrande();
		}

		try {
			String texto = StandardCharsets.UTF_8.newDecoder().onMalformedInput( CodingErrorAction.REPORT ).decode( ByteBuffer.wrap( corpo ) ).toString();
			JSONTokener tokener = new JSONTokener( texto );
			Object valor = tokener.nextValue();
			if( !( valor instanceof JSONObject json ) || tokener.nextClean() != 0 ) {
				throw new JSONException( "Objeto JSON esperado." );
			}

			return json;
		} catch ( JSONException | CharacterCodingException e ) {
			throw new ArgousFormsApiException( 400, "JSON_INVALIDO", "Informe um objeto JSON válido em UTF-8." );
		}
	}

	private ArgousFormsApiException payloadMuitoGrande() {
		return new ArgousFormsApiException( 413, "PAYLOAD_MUITO_GRANDE", "A requisição excede o limite de 512 KiB." );
	}

	private String tokenSessao( HttpServletRequest request ) {

		Cookie[] cookies = request.getCookies();
		if( cookies == null ) return null;
		for( Cookie cookie : cookies ) {
			if( "AF_SESSAO".equals( cookie.getName() ) ) return cookie.getValue();
		}
		return null;
	}

	private AutenticacaoLocalService.Usuario consultarUsuario( HttpServletRequest request, HttpServletResponse response ) throws Exception {

		String token = tokenSessao( request );
		AutenticacaoLocalService.Usuario usuario = autenticacao.consultar( token );
		definirCookieSessao( request, response, token, usuario.segundosCookie() );
		return usuario;
	}

	private void definirCookieSessao( HttpServletRequest request, HttpServletResponse response, String token, long validade ) {

		String seguro = request.isSecure() ? "; Secure" : "";
		response.addHeader( "Set-Cookie", "AF_SESSAO=" + token + "; Path=" + request.getContextPath() + "; Max-Age=" + validade + "; HttpOnly; SameSite=Strict" + seguro );
	}
}
