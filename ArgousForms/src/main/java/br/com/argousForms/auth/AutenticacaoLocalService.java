package br.com.argousForms.auth;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.model.negocio.cadastro.HistoricoLoginNegocio;
import br.com.argousForms.model.negocio.cadastro.UsuarioSistemaNegocio;
import br.com.argousForms.model.persistencia.cadastro.HistoricoLogin;
import br.com.argousForms.model.persistencia.cadastro.HistoricoLoginLocalizador;
import br.com.argousForms.model.persistencia.cadastro.UsuarioSistema;
import br.com.argousForms.model.persistencia.cadastro.UsuarioSistemaLocalizador;
import br.com.argousForms.security.PoliticaSenha;
import br.com.argousForms.security.SenhaSegura;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.sql.Query;
import quatro.util.QtData;

public final class AutenticacaoLocalService {

	private static final SecureRandom ALEATORIO = new SecureRandom();
	public record Sessao( String token, UUID idUsuario, String nome, String email, List<String> papeis, List<String> perfis, long segundosCookie ) {}
	public record Usuario( UUID idUsuario, String nome, String email, List<String> papeis, List<String> perfis, long segundosCookie ) {}
	public record ConexaoAtiva( UUID idLogin, Instant inicio, Instant ultimoAcesso, Instant validade, String enderecoIp, String agente, boolean atual ) {}
	private record PoliticaSessao( int diasMoveis, int diasAbsolutos, ZoneId fuso ) {}

	public Sessao entrar( String emailInformado, String senha, String ip, String userAgent ) throws Exception {

		String email = emailInformado.strip().toLowerCase( Locale.ROOT );
		if( email.length() > 120 || senha == null || senha.isEmpty() ) throw credenciaisInvalidas();

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				PoliticaSessao politica = politicaSessao( conexao );

				// Serializa o login com a troca de senha para não criar sessão com a senha antiga após a revogação.
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA from Cadastro.USUARIOS_SISTEMA where lower(trim(DS_EMAIL)) = ? and DT_EXCLUSAO is null for update" ) ) {
					bloqueio.setString( 1, email );
					try ( ResultSet resultado = bloqueio.executeQuery() ) {
						if( !resultado.next() ) throw credenciaisInvalidas();
					}
				}

				UUID idUsuario;
				UUID idVinculo;
				String nome;
				boolean confirmado;
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select u.ID_USUARIO_SISTEMA, " + br.com.argousForms.pessoas.NomePessoa.sql( "pessoa" ) + " as DS_NOME, u.CD_HASH_SENHA, v.ID_USUARIO_ORIGEM_LOGIN, v.SN_EMAIL_VERIFICADO "
						+ "from Cadastro.USUARIOS_SISTEMA u join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA "
						+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_SISTEMA = u.ID_USUARIO_SISTEMA "
						+ "join Cadastro.ORIGENS_LOGIN o on o.ID_ORIGEM_LOGIN = v.ID_ORIGEM_LOGIN "
						+ "where lower(trim(u.DS_EMAIL)) = :email and u.DT_EXCLUSAO is null "
						+ "and v.DT_REVOGACAO is null and o.CD_ORIGEM = 1 and o.TP_AUTENTICACAO = 'L' "
						+ "and o.SN_ATIVA = true and o.DT_EXCLUSAO is null" );
					query.setParameter( "email", email );
					query.executeQuery();
					if( query.isEmpty() || !SenhaSegura.confere( senha, query.getString( "CD_HASH_SENHA" ) ) ) throw credenciaisInvalidas();
					idUsuario = UUID.fromString( query.getString( "ID_USUARIO_SISTEMA" ) );
					idVinculo = UUID.fromString( query.getString( "ID_USUARIO_ORIGEM_LOGIN" ) );
					nome = query.getString( "DS_NOME" );
					confirmado = query.getBoolean( "SN_EMAIL_VERIFICADO" );
					if( query.next() ) throw new IllegalStateException( "Mais de um vínculo local para o e-mail informado." );
				}

				if( !confirmado ) throw new ArgousFormsApiException( 403, "EMAIL_NAO_CONFIRMADO", "Confirme seu e-mail antes de entrar." );
				List<String> papeis = papeisAtivos( conexao, idUsuario );
				List<String> perfis = perfisAtivos( conexao, idUsuario );

				byte[] segredo = new byte[ 32 ];
				ALEATORIO.nextBytes( segredo );
				String token = Base64.getUrlEncoder().withoutPadding().encodeToString( segredo );
				Instant agora = Instant.now();
				Instant limiteAbsoluto = agora.plusSeconds( politica.diasAbsolutos() * 86400L );
				Instant validade = menor( agora.plusSeconds( politica.diasMoveis() * 86400L ), limiteAbsoluto );
				HistoricoLogin historico = new HistoricoLogin();
				historico.setIdLogin( UUID.randomUUID() );
				historico.setIdUsuarioOrigemLogin( idVinculo );
				historico.setCdBearerSha256( hash( token ) );
				historico.setDtLogin( new QtData( agora.toEpochMilli() ) );
				historico.setDtValidade( new QtData( validade.toEpochMilli() ) );
				historico.setDtUltimoAcesso( new QtData( agora.toEpochMilli() ) );
				historico.setDsEnderecoIp( ip == null || ip.isBlank() ? "desconhecido" : ip );
				historico.setDsUserAgent( userAgent == null || userAgent.isBlank() ? "desconhecido" : userAgent );
				new HistoricoLoginNegocio( conexao, historico ).insere();
				conexao.commit();
				return new Sessao( token, idUsuario, nome, email, papeis, perfis, segundosRestantes( limiteAbsoluto, agora ) );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public Usuario consultar( String token ) throws Exception {

		if( token == null || token.isBlank() ) throw sessaoInvalida();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			PoliticaSessao politica = politicaSessao( conexao );
			UUID idUsuario;
			UUID idLogin;
			String nome;
			String email;
			Instant inicio;
			Instant ultimoAcesso;
			Instant validade;
			String sql = "select h.ID_LOGIN, h.DT_LOGIN, h.DT_ULTIMO_ACESSO, h.DT_VALIDADE, "
				+ "u.ID_USUARIO_SISTEMA, " + br.com.argousForms.pessoas.NomePessoa.sql( "pessoa" ) + " as DS_NOME, u.DS_EMAIL from Cadastro.HISTORICO_LOGINS h "
				+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
				+ "join Cadastro.USUARIOS_SISTEMA u on u.ID_USUARIO_SISTEMA = v.ID_USUARIO_SISTEMA join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA "
				+ "join Cadastro.ORIGENS_LOGIN o on o.ID_ORIGEM_LOGIN = v.ID_ORIGEM_LOGIN "
				+ "where h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP "
				+ "and h.DT_REVOGACAO is null and v.SN_EMAIL_VERIFICADO = true "
				+ "and v.DT_REVOGACAO is null and u.DT_EXCLUSAO is null "
				+ "and o.CD_ORIGEM = 1 and o.SN_ATIVA = true and o.DT_EXCLUSAO is null";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setString( 1, hash( token ) );
				try ( ResultSet resultado = consulta.executeQuery() ) {
					if( !resultado.next() ) throw sessaoInvalida();
					idLogin = resultado.getObject( "ID_LOGIN", UUID.class );
					idUsuario = resultado.getObject( "ID_USUARIO_SISTEMA", UUID.class );
					nome = resultado.getString( "DS_NOME" );
					email = resultado.getString( "DS_EMAIL" );
					inicio = instante( resultado, "DT_LOGIN" );
					ultimoAcesso = instante( resultado, "DT_ULTIMO_ACESSO" );
					validade = instante( resultado, "DT_VALIDADE" );
				}
			}

			Instant agora = Instant.now();
			Instant limiteAbsoluto = inicio.plusSeconds( politica.diasAbsolutos() * 86400L );
			Instant referenciaMovel = ultimoAcesso == null ? inicio : ultimoAcesso;
			if( !agora.isBefore( menor( validade, menor( limiteAbsoluto,
				referenciaMovel.plusSeconds( politica.diasMoveis() * 86400L ) ) ) ) ) throw sessaoInvalida();
			if( agora.atZone( politica.fuso() ).toLocalDate().isAfter( referenciaMovel.atZone( politica.fuso() ).toLocalDate() ) ) {
				validade = renovarSessao( conexao, idLogin, token, politica );
			}

			return new Usuario( idUsuario, nome, email, papeisAtivos( conexao, idUsuario ), perfisAtivos( conexao, idUsuario ),
				segundosRestantes( limiteAbsoluto, agora ) );
		}
	}

	public String hashSessaoParaGravacao( String token ) throws Exception {

		if( token == null || token.isBlank() ) throw sessaoInvalida();
		return hash( token );
	}

	private PoliticaSessao politicaSessao( Conexao conexao ) throws Exception {

		String sql = "select NR_DIAS_SESSAO_MOVEL, NR_DIAS_SESSAO_ABSOLUTA, CD_FUSO_HORARIO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ); ResultSet resultado = consulta.executeQuery() ) {
			if( !resultado.next() || resultado.getObject( 1 ) == null || resultado.getObject( 2 ) == null || resultado.getString( 3 ) == null ) {
				throw new ArgousFormsApiException( 503, "INSTITUICAO_NAO_CONFIGURADA", "A política de sessões da instituição não está configurada." );
			}
			return new PoliticaSessao( resultado.getInt( 1 ), resultado.getInt( 2 ), ZoneId.of( resultado.getString( 3 ) ) );
		}
	}

	private Instant renovarSessao( Conexao conexao, UUID idLogin, String token, PoliticaSessao politica ) throws Exception {

		conexao.beginTransaction();
		try {
			Instant inicio;
			Instant ultimoAcesso;
			Instant validade;
			String sql = "select DT_LOGIN, DT_ULTIMO_ACESSO, DT_VALIDADE from Cadastro.HISTORICO_LOGINS "
				+ "where ID_LOGIN = ? and CD_BEARER_SHA256 = ? and DT_REVOGACAO is null for update";
			try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( sql ) ) {
				bloqueio.setObject( 1, idLogin );
				bloqueio.setString( 2, hash( token ) );
				try ( ResultSet resultado = bloqueio.executeQuery() ) {
					if( !resultado.next() ) throw sessaoInvalida();
					inicio = instante( resultado, "DT_LOGIN" );
					ultimoAcesso = instante( resultado, "DT_ULTIMO_ACESSO" );
					validade = instante( resultado, "DT_VALIDADE" );
				}
			}

			Instant agora = Instant.now();
			Instant referencia = ultimoAcesso == null ? inicio : ultimoAcesso;
			Instant limiteAbsoluto = inicio.plusSeconds( politica.diasAbsolutos() * 86400L );
			if( !agora.isBefore( menor( validade, menor( limiteAbsoluto,
				referencia.plusSeconds( politica.diasMoveis() * 86400L ) ) ) ) ) throw sessaoInvalida();
			if( !agora.atZone( politica.fuso() ).toLocalDate().isAfter( referencia.atZone( politica.fuso() ).toLocalDate() ) ) {
				conexao.commit();
				return validade;
			}

			HistoricoLogin historico;
			try ( Query query = new Query( conexao ) ) {
				query.setSQL( "select * from Cadastro.HISTORICO_LOGINS where ID_LOGIN = :id" );
				query.setParameter( "id", idLogin.toString() );
				query.executeQuery();
				if( query.isEmpty() ) throw sessaoInvalida();
				historico = new HistoricoLogin();
				HistoricoLoginLocalizador.buscaCampos( historico, query );
			}

			validade = menor( agora.plusSeconds( politica.diasMoveis() * 86400L ), limiteAbsoluto );
			historico.setDtValidade( new QtData( validade.toEpochMilli() ) );
			historico.setDtUltimoAcesso( new QtData( agora.toEpochMilli() ) );
			new HistoricoLoginNegocio( conexao, historico ).altera();
			conexao.commit();
			return validade;
		} catch ( Exception e ) {
			if( conexao.inTransaction() ) conexao.rollback();
			throw e;
		}
	}

	private static Instant menor( Instant primeiro, Instant segundo ) {
		return primeiro.isBefore( segundo ) ? primeiro : segundo;
	}

	private static long segundosRestantes( Instant limite, Instant agora ) {
		return Math.max( 1, limite.getEpochSecond() - agora.getEpochSecond() );
	}

	public List<ConexaoAtiva> listarConexoes( String token ) throws Exception {

		Usuario usuario = consultar( token );
		if( !usuario.papeis().contains( "AUTOGESTAO" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode consultar as próprias conexões." );
		}

		List<ConexaoAtiva> conexoes = new ArrayList<>();
		boolean atualEncontrada = false;
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			PoliticaSessao politica = politicaSessao( conexao );
			Instant agora = Instant.now();
			String sql = "select h.ID_LOGIN, h.DT_LOGIN, h.DT_ULTIMO_ACESSO, h.DT_VALIDADE, h.DS_ENDERECO_IP, h.DS_USER_AGENT, "
				+ "(h.CD_BEARER_SHA256 = ?) as ATUAL from Cadastro.HISTORICO_LOGINS h "
				+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
				+ "join Cadastro.ORIGENS_LOGIN o on o.ID_ORIGEM_LOGIN = v.ID_ORIGEM_LOGIN "
				+ "where v.ID_USUARIO_SISTEMA = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
				+ "and v.DT_REVOGACAO is null and v.SN_EMAIL_VERIFICADO = true "
				+ "and o.SN_ATIVA = true and o.DT_EXCLUSAO is null order by h.DT_LOGIN desc";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setString( 1, hash( token ) );
				consulta.setObject( 2, usuario.idUsuario() );
				try ( ResultSet resultado = consulta.executeQuery() ) {
					while( resultado.next() ) {
						Instant inicio = instante( resultado, "DT_LOGIN" );
						Instant ultimoAcesso = instante( resultado, "DT_ULTIMO_ACESSO" );
						Instant referencia = ultimoAcesso == null ? inicio : ultimoAcesso;
						Instant validade = menor( instante( resultado, "DT_VALIDADE" ), menor(
							inicio.plusSeconds( politica.diasAbsolutos() * 86400L ),
							referencia.plusSeconds( politica.diasMoveis() * 86400L ) ) );
						if( !agora.isBefore( validade ) ) continue;
						boolean atual = resultado.getBoolean( "ATUAL" );
						atualEncontrada |= atual;
						conexoes.add( new ConexaoAtiva( resultado.getObject( "ID_LOGIN", UUID.class ), inicio,
							ultimoAcesso, validade,
							resultado.getString( "DS_ENDERECO_IP" ), resultado.getString( "DS_USER_AGENT" ), atual ) );
					}
				}
			}
		}
		if( !atualEncontrada ) throw sessaoInvalida();
		return conexoes;
	}

	public boolean encerrarConexao( String token, UUID idLogin ) throws Exception {

		Usuario usuario = consultar( token );
		if( !usuario.papeis().contains( "AUTOGESTAO" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode encerrar as próprias conexões." );
		}

		String hashAtual = hash( token );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				// Serializa revogações e trocas de senha da mesma conta.
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null for update" ) ) {
					bloqueio.setObject( 1, usuario.idUsuario() );
					try ( ResultSet resultado = bloqueio.executeQuery() ) {
						if( !resultado.next() ) throw sessaoInvalida();
					}
				}

				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select 1 from Cadastro.HISTORICO_LOGINS h "
						+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
						+ "where h.CD_BEARER_SHA256 = :hash and v.ID_USUARIO_SISTEMA = :usuario "
						+ "and h.DT_REVOGACAO is null and h.DT_VALIDADE > CURRENT_TIMESTAMP "
						+ "and v.DT_REVOGACAO is null and v.SN_EMAIL_VERIFICADO = true" );
					query.setParameter( "hash", hashAtual );
					query.setParameter( "usuario", usuario.idUsuario().toString() );
					query.executeQuery();
					if( query.isEmpty() ) throw sessaoInvalida();
				}

				HistoricoLogin historico;
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select h.* from Cadastro.HISTORICO_LOGINS h "
						+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
						+ "where h.ID_LOGIN = :login and v.ID_USUARIO_SISTEMA = :usuario "
						+ "and h.DT_REVOGACAO is null and h.DT_VALIDADE > CURRENT_TIMESTAMP" );
					query.setParameter( "login", idLogin.toString() );
					query.setParameter( "usuario", usuario.idUsuario().toString() );
					query.executeQuery();
					if( query.isEmpty() ) {
						throw new ArgousFormsApiException( 404, "CONEXAO_NAO_ENCONTRADA", "Esta conexão não está mais ativa." );
					}
					historico = new HistoricoLogin();
					HistoricoLoginLocalizador.buscaCampos( historico, query );
				}

				boolean atual = hashAtual.equals( historico.getCdBearerSha256() );
				historico.setDtRevogacao( new QtData( Instant.now().toEpochMilli() ) );
				new HistoricoLoginNegocio( conexao, historico ).altera();
				conexao.commit();
				return atual;
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private static Instant instante( ResultSet resultado, String campo ) throws Exception {

		Timestamp valor = resultado.getTimestamp( campo );
		return valor == null ? null : valor.toInstant();
	}

	private List<String> papeisAtivos( Conexao conexao, UUID idUsuario ) throws Exception {

		List<String> papeis = new ArrayList<>();
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select distinct papel.CD_PAPEL from Cadastro.USUARIO_PERFIS up "
				+ "join Cadastro.PERFIS perfil on perfil.ID_PERFIL = up.ID_PERFIL "
				+ "join Cadastro.PERFIL_PAPEIS vinculo on vinculo.ID_PERFIL = perfil.ID_PERFIL "
				+ "join Cadastro.PAPEIS papel on papel.ID_PAPEL = vinculo.ID_PAPEL "
				+ "where up.ID_USUARIO_SISTEMA = :usuario "
				+ "and perfil.SN_ATIVO = true and perfil.DT_EXCLUSAO is null "
				+ "and vinculo.DT_EXCLUSAO is null and papel.SN_ATIVO = true and papel.DT_EXCLUSAO is null "
				+ "and up.DT_REVOGACAO is null "
				+ "and (up.DT_INICIO_VIGENCIA is null or up.DT_INICIO_VIGENCIA <= CURRENT_TIMESTAMP) "
				+ "and (up.DT_FIM_VIGENCIA is null or up.DT_FIM_VIGENCIA > CURRENT_TIMESTAMP)" );
			query.setParameter( "usuario", idUsuario.toString() );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					papeis.add( query.getString( "CD_PAPEL" ) );
				} while ( query.next() );
			}
		}
		return papeis;
	}

	private List<String> perfisAtivos( Conexao conexao, UUID idUsuario ) throws Exception {

		List<String> perfis = new ArrayList<>();
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select distinct perfil.CD_PERFIL from Cadastro.USUARIO_PERFIS up "
				+ "join Cadastro.PERFIS perfil on perfil.ID_PERFIL = up.ID_PERFIL "
				+ "where up.ID_USUARIO_SISTEMA = :usuario "
				+ "and perfil.SN_ATIVO = true and perfil.DT_EXCLUSAO is null "
				+ "and up.DT_REVOGACAO is null "
				+ "and (up.DT_INICIO_VIGENCIA is null or up.DT_INICIO_VIGENCIA <= CURRENT_TIMESTAMP) "
				+ "and (up.DT_FIM_VIGENCIA is null or up.DT_FIM_VIGENCIA > CURRENT_TIMESTAMP)" );
			query.setParameter( "usuario", idUsuario.toString() );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					perfis.add( query.getString( "CD_PERFIL" ) );
				} while ( query.next() );
			}
		}
		return perfis;
	}

	public void sair( String token ) throws Exception {

		if( token == null || token.isBlank() ) return;
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try ( Query query = new Query( conexao ) ) {
				query.setSQL( "select * from Cadastro.HISTORICO_LOGINS where CD_BEARER_SHA256 = :hash and DT_REVOGACAO is null" );
				query.setParameter( "hash", hash( token ) );
				query.executeQuery();
				if( !query.isEmpty() ) {
					HistoricoLogin historico = new HistoricoLogin();
					HistoricoLoginLocalizador.buscaCampos( historico, query );
					historico.setDtRevogacao( new QtData( Instant.now().toEpochMilli() ) );
					new HistoricoLoginNegocio( conexao, historico ).altera();
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public void alterarSenha( String token, String senhaAtual, String senhaNova ) throws Exception {

		Usuario usuarioAutenticado = consultar( token );
		if( !usuarioAutenticado.papeis().contains( "AUTOGESTAO" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode alterar a própria senha." );
		}
		if( !PoliticaSenha.atende( senhaNova ) ) {
			throw new ArgousFormsApiException( 400, "SENHA_FRACA", "A nova senha deve ter pelo menos 8 caracteres e atender a 3 destas 4 condições: maiúscula, minúscula, numeral e símbolo." );
		}

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				bloquearUsuarioEValidarSessao( conexao, usuarioAutenticado.idUsuario(), token );

				UsuarioSistema usuario;
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select * from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = :id and DT_EXCLUSAO is null" );
					query.setParameter( "id", usuarioAutenticado.idUsuario().toString() );
					query.executeQuery();
					if( query.isEmpty() ) throw sessaoInvalida();
					usuario = new UsuarioSistema();
					UsuarioSistemaLocalizador.buscaCampos( usuario, query );
				}

				if( !SenhaSegura.confere( senhaAtual, usuario.getCdHashSenha() ) ) {
					throw new ArgousFormsApiException( 401, "SENHA_ATUAL_INCORRETA", "A senha atual está incorreta." );
				}

				usuario.setCdHashSenha( SenhaSegura.gerarHash( senhaNova ) );
				new UsuarioSistemaNegocio( conexao, usuario ).altera();
				revogarOutrasConexoes( conexao, usuarioAutenticado.idUsuario(), token );
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public int encerrarOutrasConexoes( String token ) throws Exception {

		Usuario usuario = consultar( token );
		if( !usuario.papeis().contains( "AUTOGESTAO" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode encerrar as próprias conexões." );
		}

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				bloquearUsuarioEValidarSessao( conexao, usuario.idUsuario(), token );
				int quantidade = revogarOutrasConexoes( conexao, usuario.idUsuario(), token );
				conexao.commit();
				return quantidade;
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void bloquearUsuarioEValidarSessao( Conexao conexao, UUID idUsuario, String token ) throws Exception {

		try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null for update" ) ) {
			bloqueio.setObject( 1, idUsuario );
			try ( ResultSet resultado = bloqueio.executeQuery() ) {
				if( !resultado.next() ) throw sessaoInvalida();
			}
		}
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select 1 from Cadastro.HISTORICO_LOGINS where CD_BEARER_SHA256 = :hash and DT_REVOGACAO is null and DT_VALIDADE > CURRENT_TIMESTAMP" );
			query.setParameter( "hash", hash( token ) );
			query.executeQuery();
			if( query.isEmpty() ) throw sessaoInvalida();
		}
	}

	private int revogarOutrasConexoes( Conexao conexao, UUID idUsuario, String token ) throws Exception {

		List<HistoricoLogin> outrasSessoes = new ArrayList<>();
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select h.* from Cadastro.HISTORICO_LOGINS h "
				+ "join Cadastro.USUARIO_ORIGENS_LOGIN v on v.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
				+ "where v.ID_USUARIO_SISTEMA = :id and h.CD_BEARER_SHA256 <> :hash and h.DT_REVOGACAO is null" );
			query.setParameter( "id", idUsuario.toString() );
			query.setParameter( "hash", hash( token ) );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					HistoricoLogin historico = new HistoricoLogin();
					HistoricoLoginLocalizador.buscaCampos( historico, query );
					outrasSessoes.add( historico );
				} while ( query.next() );
			}
		}
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		for( HistoricoLogin historico : outrasSessoes ) {
			historico.setDtRevogacao( agora );
			new HistoricoLoginNegocio( conexao, historico ).altera();
		}
		return outrasSessoes.size();
	}

	private static String hash( String token ) throws Exception {

		return HexFormat.of().formatHex( MessageDigest.getInstance( "SHA-256" ).digest( token.getBytes( java.nio.charset.StandardCharsets.US_ASCII ) ) );
	}

	private static ArgousFormsApiException credenciaisInvalidas() {
		return new ArgousFormsApiException( 401, "CREDENCIAIS_INVALIDAS", "E-mail ou senha incorretos." );
	}

	private static ArgousFormsApiException sessaoInvalida() {
		return new ArgousFormsApiException( 401, "SESSAO_INVALIDA", "Sessão inválida ou expirada. Entre novamente." );
	}
}
