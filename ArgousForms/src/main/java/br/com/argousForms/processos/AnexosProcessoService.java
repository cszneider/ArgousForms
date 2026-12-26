package br.com.argousForms.processos;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.ServletContext;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.MongoArmazenamento;
import br.com.argousForms.model.negocio.docs.ArquivoNegocio;
import br.com.argousForms.model.negocio.docs.ArquivoVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoAnexoNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoDocumentoAnexoNegocio;
import br.com.argousForms.model.persistencia.docs.Arquivo;
import br.com.argousForms.model.persistencia.docs.ArquivoVersao;
import br.com.argousForms.model.persistencia.processos.ProcessoAnexo;
import br.com.argousForms.model.persistencia.processos.ProcessoDocumentoAnexo;
import br.com.argousForms.model.persistencia.processos.ProcessoDocumentoAnexoLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

/** Arquivos do fórum e sua seleção para juntar a documentos emitidos. */
public final class AnexosProcessoService {

	public JSONArray listarVinculos( AutenticacaoLocalService.Usuario usuario, UUID idProcesso ) throws Exception {

		new ProcessosService().exigirParticipante( usuario, idProcesso );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			JSONArray resultado = new JSONArray();
			String sql = "select da.ID_PROTOCOLO_DOCUMENTO, da.ID_PROCESSO_ANEXO, da.NR_ORDEM "
				+ "from Processos.PROCESSO_DOCUMENTO_ANEXOS da join Processos.PROCESSO_ANEXOS pa on pa.ID_PROCESSO_ANEXO = da.ID_PROCESSO_ANEXO "
				+ "join Processos.PROCESSO_FORUM m on m.ID_MENSAGEM = pa.ID_MENSAGEM where m.ID_PROCESSO = ? order by da.ID_PROTOCOLO_DOCUMENTO, da.NR_ORDEM";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setObject( 1, idProcesso );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) resultado.put( new JSONObject().put( "idDocumento", linhas.getString( 1 ) )
						.put( "idAnexo", linhas.getString( 2 ) ).put( "ordem", linhas.getInt( 3 ) ) );
				}
			}
			return resultado;
		}
	}

	public JSONObject enviar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProcesso, Path temporario,
		String nome, String tipo, String mensagem, int tamanho, String hash ) throws Exception {

		if( nome == null || nome.isBlank() || nome.length() > 255 || nome.chars().anyMatch( c -> c < 32 || c == 127 ) ) throw new ArgousFormsApiException( 400, "NOME_INVALIDO", "Nome de anexo inválido." );
		if( tipo == null || tipo.isBlank() || tipo.length() > 255 ) tipo = "application/octet-stream";
		String texto = mensagem == null || mensagem.isBlank() ? "Anexo: " + nome : mensagem.strip();
		if( texto.length() > 10000 ) throw new ArgousFormsApiException( 400, "COMENTARIO_INVALIDO", "A mensagem do fórum excede 10.000 caracteres." );
		try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ); Conexao conexao = PoolDeConexoes.getConexao() ) {
			mongo.verificar();
			conexao.beginTransaction();
			UUID idArquivoVersao = null;
			boolean enviado = false;
			try {
				if( !new ForumProcessoService().podeComentar( conexao, idProcesso, usuario.idUsuario() ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode anexar arquivos a este Processo." );
				UUID idVersaoProtocolo = versaoProtocolo( conexao, idProcesso );
				DocumentoPdfProcessoService documentos = new DocumentoPdfProcessoService();
				UUID pastaProcesso = documentos.pastaProcesso( conexao, idProcesso, idVersaoProtocolo, usuario.idUsuario() );
				UUID pasta = documentos.subpasta( conexao, pastaProcesso, "Anexos", usuario.idUsuario() );
				Arquivo arquivo = new Arquivo();
				arquivo.setIdPasta( pasta );
				arquivo.setDsNomeArquivo( nomeDisponivel( conexao, pasta, nome ) );
				arquivo.setDsTitulo( nome );
				arquivo.setTpClassificacao( "L" );
				arquivo.setCdContentType( tipo );
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				arquivo.setDtInclusao( agora );
				arquivo.setDtAlteracao( agora );
				new ArquivoNegocio( conexao, arquivo ).insere();
				ArquivoVersao versao = new ArquivoVersao();
				versao.setIdArquivo( arquivo.getIdArquivo() );
				versao.setIdUsuarioIncluiu( usuario.idUsuario() );
				versao.setNrVersao( 1 );
				versao.setNrTamanhoBytes( (long) tamanho );
				versao.setCdHashSha256( hash );
				versao.setTpOrigem( "U" );
				versao.setDtInclusao( agora );
				new ArquivoVersaoNegocio( conexao, versao ).insere();
				idArquivoVersao = versao.getIdArquivoVersao();
				UUID idMensagem = ForumProcessoService.registrar( conexao, idProcesso, usuario.idUsuario(), "1", texto, null );
				ProcessoAnexo anexo = new ProcessoAnexo();
				anexo.setIdMensagem( idMensagem );
				anexo.setIdArquivoVersao( idArquivoVersao );
				new ProcessoAnexoNegocio( conexao, anexo ).insere();
				try ( InputStream entrada = Files.newInputStream( temporario ) ) { mongo.enviar( arquivo.getIdArquivo(), idArquivoVersao, arquivo.getDsNomeArquivo(), nome, tipo, entrada ); }
				enviado = true;
				conexao.commit();
				return new JSONObject().put( "idMensagem", idMensagem.toString() ).put( "idAnexo", anexo.getIdProcessoAnexo().toString() )
					.put( "idArquivoVersao", idArquivoVersao.toString() ).put( "nome", nome ).put( "tipo", tipo );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				if( enviado && idArquivoVersao != null ) mongo.excluir( idArquivoVersao );
				throw e;
			}
		}
	}

	public JSONObject configurar( AutenticacaoLocalService.Usuario usuario, UUID idProcesso, UUID idDocumento, JSONArray informados ) throws Exception {

		if( informados == null || informados.length() > 100 ) throw new ArgousFormsApiException( 400, "ANEXOS_INVALIDOS", "Envie até 100 anexos." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				if( !new ForumProcessoService().podeComentar( conexao, idProcesso, usuario.idUsuario() ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode organizar anexos deste Processo." );
				if( !documentoDoProcesso( conexao, idProcesso, idDocumento ) ) throw new ArgousFormsApiException( 404, "DOCUMENTO_NAO_ENCONTRADO", "Documento não encontrado no Protocolo deste Processo." );
				Set<UUID> ids = new HashSet<>();
				Set<Integer> ordens = new HashSet<>();
				for( int i = 0; i < informados.length(); i++ ) {
					JSONObject item = informados.getJSONObject( i );
					UUID id = UUID.fromString( item.getString( "idAnexo" ) );
					int ordem = item.getInt( "ordem" );
					if( ordem < 1 || !ids.add( id ) || !ordens.add( ordem ) || !tipoJuntavel( conexao, idProcesso, id ) ) throw new ArgousFormsApiException( 400, "ANEXO_INVALIDO", "Anexo, ordem ou tipo de arquivo inválido para juntar." );
				}
				Set<UUID> anteriores = new HashSet<>();
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select a.ID_PROCESSO_ANEXO from Processos.PROCESSO_DOCUMENTO_ANEXOS a join Processos.PROCESSO_ANEXOS pa on pa.ID_PROCESSO_ANEXO = a.ID_PROCESSO_ANEXO join Processos.PROCESSO_FORUM m on m.ID_MENSAGEM = pa.ID_MENSAGEM where m.ID_PROCESSO = ? and a.ID_PROTOCOLO_DOCUMENTO = ?" ) ) {
					consulta.setObject( 1, idProcesso );
					consulta.setObject( 2, idDocumento );
					try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) anteriores.add( linhas.getObject( 1, UUID.class ) ); }
				}
				for( UUID id : anteriores ) new ProcessoDocumentoAnexoNegocio( conexao, ProcessoDocumentoAnexoLocalizador.buscaProcessoDocumentoAnexo( conexao, id, idDocumento ) ).exclui();
				for( int i = 0; i < informados.length(); i++ ) {
					JSONObject item = informados.getJSONObject( i );
					ProcessoDocumentoAnexo vinculo = new ProcessoDocumentoAnexo();
					vinculo.setIdProcessoAnexo( UUID.fromString( item.getString( "idAnexo" ) ) );
					vinculo.setIdProtocoloDocumento( idDocumento );
					vinculo.setNrOrdem( item.getInt( "ordem" ) );
					vinculo.setIdUsuarioInclusao( usuario.idUsuario() );
					vinculo.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
					new ProcessoDocumentoAnexoNegocio( conexao, vinculo ).insere();
				}
				conexao.commit();
				return new JSONObject().put( "idProcesso", idProcesso.toString() ).put( "idDocumento", idDocumento.toString() ).put( "anexos", informados );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private UUID versaoProtocolo( Conexao conexao, UUID idProcesso ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_VERSAO from Processos.PROCESSOS where ID_PROCESSO = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROCESSO_NAO_ENCONTRADO", "Processo não encontrado." );
				return linha.getObject( 1, UUID.class );
			}
		}
	}

	private boolean documentoDoProcesso( Conexao conexao, UUID idProcesso, UUID idDocumento ) throws Exception {

		String sql = "select 1 from Processos.PROCESSOS p join Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd on vd.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO "
			+ "where p.ID_PROCESSO = ? and vd.ID_PROTOCOLO_DOCUMENTO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idDocumento );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private boolean tipoJuntavel( Conexao conexao, UUID idProcesso, UUID idAnexo ) throws Exception {

		String sql = "select a.CD_CONTENT_TYPE from Processos.PROCESSO_ANEXOS pa "
			+ "join Processos.PROCESSO_FORUM m on m.ID_MENSAGEM = pa.ID_MENSAGEM "
			+ "join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = pa.ID_ARQUIVO_VERSAO "
			+ "join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO "
			+ "where pa.ID_PROCESSO_ANEXO = ? and m.ID_PROCESSO = ? and a.DT_LIXEIRA is null and a.DT_EXCLUSAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idAnexo );
			consulta.setObject( 2, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				return linha.next() && Set.of( "application/pdf", "image/png", "image/jpeg" ).contains( linha.getString( 1 ) );
			}
		}
	}

	private String nomeDisponivel( Conexao conexao, UUID pasta, String original ) throws Exception {

		String nome = original;
		int sequencia = 1;
		while( true ) {
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Docs.ARQUIVOS where ID_PASTA = ? and DS_NOME_ARQUIVO = ? and DT_EXCLUSAO is null" ) ) {
				consulta.setObject( 1, pasta );
				consulta.setString( 2, nome );
				try ( ResultSet linha = consulta.executeQuery() ) { if( !linha.next() ) return nome; }
			}
			String sufixo = " (" + sequencia++ + ")";
			int ponto = original.lastIndexOf( '.' );
			String base = ponto < 0 ? original : original.substring( 0, ponto );
			String extensao = ponto < 0 ? "" : original.substring( ponto );
			nome = base.substring( 0, Math.min( base.length(), 255 - sufixo.length() - extensao.length() ) ) + sufixo + extensao;
		}
	}
}
