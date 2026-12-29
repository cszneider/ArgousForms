package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoAssinaturaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaAssinaturaNegocio;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoAssinatura;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoAssinaturaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaAssinatura;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaAssinaturaLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;

public final class AssinaturaModeloService {

	public JSONObject listar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idVersao = versaoModelo( conexao, usuario, idProtocolo, idModelo );
			JSONArray assinaturas = new JSONArray();
			String sql = "select a.ID_ASSINATURA, a.DS_ROTULO, a.NR_ORDEM, a.TP_NIVEL, a.TP_CONFIRMACAO, ea.ID_PROTOCOLO_ETAPA "
				+ "from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a left join Processos.PROTOCOLO_ETAPA_ASSINATURAS ea on ea.ID_ASSINATURA = a.ID_ASSINATURA "
				+ "where a.ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by a.NR_ORDEM";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) {
					while( linha.next() ) assinaturas.put( resposta( linha ) );
				}
			}
			return new JSONObject().put( "assinaturas", assinaturas );
		}
	}

	public JSONObject salvar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo, UUID idAssinatura,
		String rotulo, int ordem, String nivel, String confirmacao ) throws Exception {

		String nome = rotulo == null ? "" : rotulo.strip();
		if( nome.isEmpty() || nome.length() > 60 || ordem < 1 || ordem > Short.MAX_VALUE
			|| !"S".equals( nivel ) && !"T".equals( nivel ) || !"L".equals( confirmacao ) && !"S".equals( confirmacao ) && !"D".equals( confirmacao ) ) {
			throw new ArgousFormsApiException( 400, "ASSINATURA_INVALIDA", "Informe rótulo, ordem, nível e confirmação válidos." );
		}
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = versaoModelo( conexao, usuario, idProtocolo, idModelo );
				ProtocoloDocumentoAssinatura assinatura = idAssinatura == null ? null : ProtocoloDocumentoAssinaturaLocalizador.buscaProtocoloDocumentoAssinatura( conexao, idAssinatura );
				if( idAssinatura != null && ( assinatura == null || !idVersao.equals( assinatura.getIdProtocoloDocumentoVersao() ) ) ) {
					throw new ArgousFormsApiException( 404, "ASSINATURA_NAO_ENCONTRADA", "Assinatura não encontrada neste modelo." );
				}
				boolean nova = assinatura == null;
				if( nova ) {
					assinatura = new ProtocoloDocumentoAssinatura();
					assinatura.setIdAssinatura( UUID.randomUUID() );
					assinatura.setIdProtocoloDocumentoVersao( idVersao );
				}
				assinatura.setDsRotulo( nome );
				assinatura.setNrOrdem( ordem );
				assinatura.setTpNivel( nivel );
				assinatura.setTpConfirmacao( confirmacao );
				if( nova ) new ProtocoloDocumentoAssinaturaNegocio( conexao, assinatura ).insere();
				else new ProtocoloDocumentoAssinaturaNegocio( conexao, assinatura ).altera();
				conexao.commit();
				return new JSONObject().put( "idAssinatura", assinatura.getIdAssinatura().toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject vincularEtapa( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo,
		UUID idAssinatura, UUID idEtapa ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idRascunho = UUID.fromString( new ProtocolosService().exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				UUID idVersao = versaoModelo( conexao, usuario, idProtocolo, idModelo );
				ProtocoloDocumentoAssinatura assinatura = ProtocoloDocumentoAssinaturaLocalizador.buscaProtocoloDocumentoAssinatura( conexao, idAssinatura );
				if( assinatura == null || !idVersao.equals( assinatura.getIdProtocoloDocumentoVersao() ) ) throw new ArgousFormsApiException( 404, "ASSINATURA_NAO_ENCONTRADA", "Assinatura não encontrada neste modelo." );
				if( idEtapa != null ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? and TP_BLOCO = 'E'" ) ) {
						consulta.setObject( 1, idEtapa );
						consulta.setObject( 2, idRascunho );
						try ( ResultSet linha = consulta.executeQuery() ) {
							if( !linha.next() ) throw new ArgousFormsApiException( 400, "ETAPA_ASSINATURA_INVALIDA", "Escolha uma etapa deste rascunho." );
						}
					}
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLO_ETAPA_ASSINATURAS where ID_ASSINATURA = ?" ) ) {
					consulta.setObject( 1, idAssinatura );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) {
							UUID atual = linhas.getObject( 1, UUID.class );
							if( atual.equals( idEtapa ) ) continue;
							ProtocoloEtapaAssinatura vinculo = ProtocoloEtapaAssinaturaLocalizador.buscaProtocoloEtapaAssinatura( conexao, atual, idAssinatura );
							new ProtocoloEtapaAssinaturaNegocio( conexao, vinculo ).exclui();
						}
					}
				}
				if( idEtapa != null && ProtocoloEtapaAssinaturaLocalizador.buscaProtocoloEtapaAssinatura( conexao, idEtapa, idAssinatura ) == null ) {
					ProtocoloEtapaAssinatura vinculo = new ProtocoloEtapaAssinatura();
					vinculo.setIdProtocoloEtapa( idEtapa );
					vinculo.setIdAssinatura( idAssinatura );
					new ProtocoloEtapaAssinaturaNegocio( conexao, vinculo ).insere();
				}
				conexao.commit();
				return new JSONObject().put( "idAssinatura", idAssinatura.toString() ).put( "idEtapa", idEtapa == null ? JSONObject.NULL : idEtapa.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject remover( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo, UUID idAssinatura ) throws Exception {

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = versaoModelo( conexao, usuario, idProtocolo, idModelo );
				ProtocoloDocumentoAssinatura assinatura = ProtocoloDocumentoAssinaturaLocalizador.buscaProtocoloDocumentoAssinatura( conexao, idAssinatura );
				if( assinatura == null || !idVersao.equals( assinatura.getIdProtocoloDocumentoVersao() ) ) {
					throw new ArgousFormsApiException( 404, "ASSINATURA_NAO_ENCONTRADA", "Assinatura não encontrada neste modelo." );
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_ASSINATURA = ? limit 1" ) ) {
					consulta.setObject( 1, idAssinatura );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( linha.next() ) throw new ArgousFormsApiException( 409, "ASSINATURA_EM_USO", "Remova os espaços vinculados antes de excluir a assinatura." );
					}
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLO_ETAPA_ASSINATURAS where ID_ASSINATURA = ?" ) ) {
					consulta.setObject( 1, idAssinatura );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) {
							ProtocoloEtapaAssinatura vinculo = ProtocoloEtapaAssinaturaLocalizador.buscaProtocoloEtapaAssinatura( conexao, linhas.getObject( 1, UUID.class ), idAssinatura );
							new ProtocoloEtapaAssinaturaNegocio( conexao, vinculo ).exclui();
						}
					}
				}
				new ProtocoloDocumentoAssinaturaNegocio( conexao, assinatura ).exclui();
				conexao.commit();
				return new JSONObject().put( "idAssinatura", idAssinatura.toString() ).put( "removida", true );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private UUID versaoModelo( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo ) throws Exception {

		new ProtocolosService().exigirCriador( usuario );
		UUID idRascunho = UUID.fromString( new ProtocolosService().exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
		String sql = "select vd.ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd "
			+ "where vd.ID_PROTOCOLO_VERSAO = ? and vd.ID_PROTOCOLO_DOCUMENTO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idRascunho );
			consulta.setObject( 2, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo não encontrado neste rascunho." );
				return linha.getObject( 1, UUID.class );
			}
		}
	}

	private JSONObject resposta( ResultSet linha ) throws Exception {

		UUID idEtapa = linha.getObject( 6, UUID.class );
		return new JSONObject().put( "idAssinatura", linha.getObject( 1, UUID.class ).toString() ).put( "rotulo", linha.getString( 2 ) )
			.put( "ordem", linha.getInt( 3 ) ).put( "nivel", linha.getString( 4 ) ).put( "confirmacao", linha.getString( 5 ) )
			.put( "idEtapa", idEtapa == null ? JSONObject.NULL : idEtapa.toString() );
	}
}
