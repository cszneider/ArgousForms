package br.com.argousForms.processos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.UUID;

import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.cadastro.PessoaAssinaturaNegocio;
import br.com.argousForms.model.persistencia.cadastro.PessoaAssinatura;
import br.com.argousForms.model.persistencia.cadastro.PessoaAssinaturaLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class AssinaturaPerfilService {

	public static final String FONTE_CAVEAT = "CAVEAT_BRUSH";

	public JSONObject consultar( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idPessoa = pessoa( conexao, usuario.idUsuario() );
			PessoaAssinatura perfil = PessoaAssinaturaLocalizador.buscaPessoaAssinatura( conexao, idPessoa );
			return resposta( perfil );
		}
	}

	public JSONObject salvar( AutenticacaoLocalService.Usuario usuario, String extenso, String rubrica, String fonte ) throws Exception {

		String nomeExtenso = extenso == null ? "" : extenso.strip();
		String nomeRubrica = rubrica == null ? "" : rubrica.strip();
		if( nomeExtenso.isEmpty() || nomeExtenso.length() > 120 || nomeRubrica.isEmpty() || nomeRubrica.length() > 12 ) {
			throw new ArgousFormsApiException( 400, "PERFIL_ASSINATURA_INVALIDO", "Informe o nome por extenso (até 120 caracteres) e a rubrica (até 12 caracteres)." );
		}
		FontesAssinatura.exigir( fonte );

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idPessoa = pessoa( conexao, usuario.idUsuario() );
				PessoaAssinatura perfil = PessoaAssinaturaLocalizador.buscaPessoaAssinatura( conexao, idPessoa );
				boolean novo = perfil == null;
				if( novo ) {
					perfil = new PessoaAssinatura();
					perfil.setIdPessoa( idPessoa );
					perfil.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
				}
				perfil.setDsExtenso( nomeExtenso );
				perfil.setDsRubrica( nomeRubrica );
				perfil.setCdFonte( fonte );
				perfil.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				if( novo ) new PessoaAssinaturaNegocio( conexao, perfil ).insere();
				else new PessoaAssinaturaNegocio( conexao, perfil ).altera();
				conexao.commit();
				return resposta( perfil );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject catalogo() throws Exception {

		return new JSONObject().put( "fontes", FontesAssinatura.catalogo() );
	}

	static UUID pessoa( Conexao conexao, UUID idUsuario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PESSOA from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, idUsuario );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 403, "USUARIO_INATIVO", "Usuário indisponível para assinatura." );
				return linha.getObject( 1, UUID.class );
			}
		}
	}

	private JSONObject resposta( PessoaAssinatura perfil ) throws Exception {

		if( perfil == null ) return new JSONObject().put( "cadastrada", false ).put( "fontes", catalogo().getJSONArray( "fontes" ) );
		return new JSONObject().put( "cadastrada", true ).put( "extenso", perfil.getDsExtenso() ).put( "rubrica", perfil.getDsRubrica() )
			.put( "fonte", perfil.getCdFonte() ).put( "fontes", catalogo().getJSONArray( "fontes" ) );
	}
}
