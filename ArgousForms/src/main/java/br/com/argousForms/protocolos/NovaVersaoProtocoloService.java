package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.processos.EncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioNegocio;
import br.com.argousForms.model.negocio.processos.FormularioElementoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioVariavelNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHTMLNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHtmlCssNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHtmlParteNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoPDFNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoDocxNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoDocxCampoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoAssinaturaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoPdfCampoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaDestinatarioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaAssinaturaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloGestorElegivelNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoDocumentoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoVariavelNegocio;
import br.com.argousForms.model.persistencia.processos.Encaminhamento;
import br.com.argousForms.model.persistencia.processos.EncaminhamentoLocalizador;
import br.com.argousForms.model.persistencia.processos.Formulario;
import br.com.argousForms.model.persistencia.processos.FormularioElemento;
import br.com.argousForms.model.persistencia.processos.FormularioVariavel;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHTML;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHtmlCss;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHtmlParte;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPDF;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoDocx;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoDocxCampo;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoAssinatura;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPdfCampo;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapa;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaAssinatura;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloGestorElegivel;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoDocumento;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoVariavel;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class NovaVersaoProtocoloService {

	public JSONObject criar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		if( !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode criar versões de Protocolos." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String titulo;
				String descricao;
				UUID origem;
				String sql = "select p.DS_TITULO, p.DS_DESCRICAO, (select v.ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES v where v.ID_PROTOCOLO = p.ID_PROTOCOLO and v.NR_VERSAO > 0 order by v.NR_VERSAO desc limit 1) from Processos.PROTOCOLOS p where p.ID_PROTOCOLO = ? and p.ID_USUARIO_CRIADOR = ? for update of p";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idProtocolo );
					consulta.setObject( 2, usuario.idUsuario() );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo indisponível para este Criador." );
						titulo = linha.getString( 1 );
						descricao = linha.getString( 2 );
						origem = linha.getObject( 3, UUID.class );
					}
				}
				if( origem == null ) throw new ArgousFormsApiException( 409, "VERSAO_PUBLICADA_NAO_ENCONTRADA", "Publique a primeira versão antes de criar outra." );
				if( existeRascunho( conexao, idProtocolo ) ) throw new ArgousFormsApiException( 409, "RASCUNHO_EXISTENTE", "Este Protocolo já possui um rascunho em andamento." );

				QtData agora = new QtData( Instant.now().toEpochMilli() );
				ProtocoloVersao nova = new ProtocoloVersao();
				nova.setIdProtocoloVersao( UUID.randomUUID() );
				nova.setIdProtocolo( idProtocolo );
				nova.setNrVersao( -1 );
				nova.setTpSituacao( "R" );
				nova.setIdUsuarioAbriu( usuario.idUsuario() );
				nova.setIdUsuarioResponsavel( usuario.idUsuario() );
				nova.setDtInclusao( agora );
				nova.setDtAlteracao( agora );
				nova.setDsTitulo( titulo );
				nova.setDsDescricao( descricao );
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select SN_PERMITE_CONVIDADOS, TX_SCRIPT_INICIALIZACAO, TX_SCRIPT_FINALIZACAO, SN_GESTOR_FINALIZA, VL_TAMANHO_DECISAO, VL_ZOOM, NR_VISAO_X, NR_VISAO_Y, TP_LIGACAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
					consulta.setObject( 1, origem );
					try ( ResultSet linha = consulta.executeQuery() ) {
						linha.next();
						nova.setSnPermiteConvidados( linha.getBoolean( 1 ) );
						nova.setSnGestorFinaliza( linha.getBoolean( 4 ) );
						nova.setVlTamanhoDecisao( linha.getObject( 5 ) == null ? null : linha.getInt( 5 ) );
						nova.setVlZoom( linha.getBigDecimal( 6 ) );
						nova.setNrVisaoX( linha.getObject( 7 ) == null ? null : linha.getInt( 7 ) );
						nova.setNrVisaoY( linha.getObject( 8 ) == null ? null : linha.getInt( 8 ) );
						nova.setTpLigacao( linha.getString( 9 ) == null ? "O" : linha.getString( 9 ) );
						nova.setTxScriptInicializacao( linha.getString( 2 ) );
						nova.setTxScriptFinalizacao( linha.getString( 3 ) );
					}
				}
				new ProtocoloVersaoNegocio( conexao, nova ).insere();

				copiarVariaveis( conexao, origem, nova.getIdProtocoloVersao() );
				Map<UUID, UUID> formularios = copiarFormularios( conexao, origem, nova.getIdProtocoloVersao(), agora );
				Map<UUID, UUID> assinaturas = new HashMap<>();
				Map<UUID, UUID> documentos = copiarDocumentos( conexao, origem, nova.getIdProtocoloVersao(), agora, assinaturas );
				Map<UUID, UUID> etapasCopiadas = copiarFluxo( conexao, origem, nova.getIdProtocoloVersao(), formularios, documentos );
				copiarVinculosAssinaturas( conexao, etapasCopiadas, assinaturas );
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ETAPA_INICIAL, NR_POSICAO_INICIO_X, NR_POSICAO_INICIO_Y from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
					consulta.setObject( 1, origem );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( linha.next() ) {
							UUID inicioAntigo = linha.getObject( 1, UUID.class );
							nova.setIdEtapaInicial( inicioAntigo == null ? null : etapasCopiadas.get( inicioAntigo ) );
							nova.setNrPosicaoInicioX( linha.getObject( 2 ) == null ? null : linha.getInt( 2 ) );
							nova.setNrPosicaoInicioY( linha.getObject( 3 ) == null ? null : linha.getInt( 3 ) );
							new ProtocoloVersaoNegocio( conexao, nova ).altera();
						}
					}
				}
				copiarGestores( conexao, origem, nova.getIdProtocoloVersao() );
				conexao.commit();
				return new JSONObject().put( "idProtocolo", idProtocolo.toString() ).put( "idVersao", nova.getIdProtocoloVersao().toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private boolean existeRascunho( Conexao conexao, UUID idProtocolo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = ? and NR_VERSAO = -1" ) ) {
			consulta.setObject( 1, idProtocolo );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private void copiarVariaveis( Conexao conexao, UUID origem, UUID destino ) throws Exception {

		String sql = "select x.ID_VARIAVEL, (select max(v.NR_VERSAO) from Processos.PROTOCOLO_VARIAVEL_VERSOES v where v.ID_VARIAVEL = x.ID_VARIAVEL) as NR_ATUAL from Processos.PROTOCOLO_VERSAO_VARIAVEIS x where x.ID_PROTOCOLO_VERSAO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloVersaoVariavel item = new ProtocoloVersaoVariavel();
					item.setIdProtocoloVersao( destino );
					item.setIdVariavel( linhas.getObject( 1, UUID.class ) );
					item.setNrVersao( linhas.getInt( 2 ) );
					new ProtocoloVersaoVariavelNegocio( conexao, item ).insere();
				}
			}
		}
	}

	private Map<UUID, UUID> copiarFormularios( Conexao conexao, UUID origem, UUID destino, QtData agora ) throws Exception {

		Map<UUID, UUID> ids = new HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_FORMULARIO, DS_TITULO, DS_DESCRICAO from Processos.FORMULARIOS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID antigo = linhas.getObject( 1, UUID.class );
					Formulario formulario = new Formulario();
					formulario.setIdFormulario( UUID.randomUUID() );
					formulario.setIdProtocoloVersao( destino );
					formulario.setDsTitulo( linhas.getString( 2 ) );
					formulario.setDsDescricao( linhas.getString( 3 ) );
					formulario.setDtInclusao( agora );
					new FormularioNegocio( conexao, formulario ).insere();
					ids.put( antigo, formulario.getIdFormulario() );
					copiarCamposFormulario( conexao, antigo, formulario.getIdFormulario(), copiarElementosFormulario( conexao, antigo, formulario.getIdFormulario() ) );
				}
			}
		}
		return ids;
	}

	private void copiarCamposFormulario( Conexao conexao, UUID origem, UUID destino, Map<UUID, UUID> elementos ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_VARIAVEL, TP_ACESSO, NR_ORDEM, SN_OBRIGATORIA, TP_APRESENTACAO, DS_NOME_ALTERNATIVO, DS_TEXTO_AJUDA, TX_SCRIPT_ON_FOCUS, TX_SCRIPT_ON_CHANGE, TX_SCRIPT_ON_BLUR, ID_ELEMENTO_PAI, TP_LADO, JS_CONDICAO from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idElemento = linhas.getObject( 11, UUID.class );
					FormularioVariavel campo = new FormularioVariavel();
					campo.setIdFormulario( destino );
					campo.setIdVariavel( linhas.getObject( 1, UUID.class ) );
					campo.setTpAcesso( linhas.getString( 2 ) );
					campo.setNrOrdem( idElemento == null ? linhas.getInt( 3 ) : null );
					if( idElemento != null ) {
						UUID novoElemento = elementos.get( idElemento );
						if( novoElemento == null ) throw new ArgousFormsApiException( 409, "FORMULARIO_INCONSISTENTE", "O container do campo não foi encontrado na cópia." );
						campo.setIdElementoPai( novoElemento );
						campo.setTpLado( linhas.getString( 12 ) );
					}
					campo.setSnObrigatoria( linhas.getBoolean( 4 ) );
					campo.setTpApresentacao( linhas.getString( 5 ) );
					campo.setDsNomeAlternativo( linhas.getString( 6 ) );
					campo.setDsTextoAjuda( linhas.getString( 7 ) );
					campo.setTxScriptOnFocus( linhas.getString( 8 ) );
					campo.setTxScriptOnChange( linhas.getString( 9 ) );
					campo.setTxScriptOnBlur( linhas.getString( 10 ) );
					campo.setJsCondicao( linhas.getString( 13 ) );
					new FormularioVariavelNegocio( conexao, campo ).insere();
				}
			}
		}
	}

	private Map<UUID, UUID> copiarElementosFormulario( Conexao conexao, UUID origem, UUID destino ) throws Exception {

		Map<UUID, UUID> ids = new HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TX_CONTEUDO, TP_DIVISAO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ? order by NR_ORDEM" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while ( linhas.next() ) {
					FormularioElemento elemento = new FormularioElemento();
					elemento.setIdFormulario( destino );
					elemento.setTpElemento( linhas.getString( 2 ) );
					elemento.setNrOrdem( linhas.getInt( 3 ) );
					elemento.setDsTitulo( linhas.getString( 4 ) );
					elemento.setTxConteudo( linhas.getString( 5 ) );
					elemento.setTpDivisao( linhas.getString( 6 ) );
					new FormularioElementoNegocio( conexao, elemento ).insere();
					if( elemento.getIdElemento() == null ) throw new ArgousFormsApiException( 500, "ELEMENTO_NAO_COPIADO", "O item visual não recebeu identificador após a cópia." );
					ids.put( linhas.getObject( 1, UUID.class ), elemento.getIdElemento() );
				}
			}
		}
		return ids;
	}

	private Map<UUID, UUID> copiarDocumentos( Conexao conexao, UUID origem, UUID destino, QtData agora, Map<UUID, UUID> assinaturas ) throws Exception {

		Map<UUID, UUID> ids = new HashMap<>();
		String sql = "select x.ID_PROTOCOLO_DOCUMENTO, v.ID_PROTOCOLO_DOCUMENTO_VERSAO, v.TP_MODELO, v.DS_OBSERVACOES, v.NR_DIAS_VENCIMENTO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idDocumento = linhas.getObject( 1, UUID.class );
					UUID idAnterior = linhas.getObject( 2, UUID.class );
					ProtocoloDocumentoVersao versao = new ProtocoloDocumentoVersao();
					versao.setIdProtocoloDocumentoVersao( UUID.randomUUID() );
					versao.setIdProtocoloDocumento( idDocumento );
					versao.setNrVersao( proximoNumeroModelo( conexao, idDocumento ) );
					versao.setTpModelo( linhas.getString( 3 ) );
					versao.setDsObservacoes( linhas.getString( 4 ) );
					versao.setNrDiasVencimento( linhas.getObject( 5 ) == null ? null : linhas.getInt( 5 ) );
					versao.setDtInclusao( agora );
					new ProtocoloDocumentoVersaoNegocio( conexao, versao ).insere();
					UUID idNovo = versao.getIdProtocoloDocumentoVersao();
					copiarAssinaturas( conexao, idAnterior, idNovo, assinaturas );
					if( "P".equals( versao.getTpModelo() ) ) copiarPdf( conexao, idAnterior, idNovo, agora, assinaturas );
					else if( "W".equals( versao.getTpModelo() ) ) copiarWord( conexao, idAnterior, idNovo, agora );
					else if( "H".equals( versao.getTpModelo() ) ) copiarHtml( conexao, idAnterior, idNovo, agora );
					else throw new ArgousFormsApiException( 409, "MODELO_DESCONHECIDO", "Há um tipo de modelo de documento desconhecido." );
					ProtocoloVersaoDocumento vinculo = new ProtocoloVersaoDocumento();
					vinculo.setIdProtocoloVersao( destino );
					vinculo.setIdProtocoloDocumento( idDocumento );
					vinculo.setIdProtocoloDocumentoVersao( idNovo );
					new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).insere();
					ids.put( idAnterior, idNovo );
				}
			}
		}
		return ids;
	}

	private int proximoNumeroModelo( Conexao conexao, UUID idDocumento ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select coalesce(max(NR_VERSAO), 0) + 1 from Processos.PROTOCOLO_DOCUMENTO_VERSOES where ID_PROTOCOLO_DOCUMENTO = ?" ) ) {
			consulta.setObject( 1, idDocumento );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); return linha.getInt( 1 ); }
		}
	}

	private void copiarAssinaturas( Conexao conexao, UUID origem, UUID destino, Map<UUID, UUID> ids ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ASSINATURA, DS_ROTULO, NR_ORDEM, TP_NIVEL, TP_CONFIRMACAO from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoAssinatura assinatura = new ProtocoloDocumentoAssinatura();
					assinatura.setIdAssinatura( UUID.randomUUID() );
					assinatura.setIdProtocoloDocumentoVersao( destino );
					assinatura.setDsRotulo( linhas.getString( 2 ) );
					assinatura.setNrOrdem( linhas.getInt( 3 ) );
					assinatura.setTpNivel( linhas.getString( 4 ) );
					assinatura.setTpConfirmacao( linhas.getString( 5 ) );
					new ProtocoloDocumentoAssinaturaNegocio( conexao, assinatura ).insere();
					ids.put( linhas.getObject( 1, UUID.class ), assinatura.getIdAssinatura() );
				}
			}
		}
	}

	private void copiarVinculosAssinaturas( Conexao conexao, Map<UUID, UUID> etapas, Map<UUID, UUID> assinaturas ) throws Exception {

		for( Map.Entry<UUID, UUID> item : etapas.entrySet() ) {
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ASSINATURA from Processos.PROTOCOLO_ETAPA_ASSINATURAS where ID_PROTOCOLO_ETAPA = ?" ) ) {
				consulta.setObject( 1, item.getKey() );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) {
						UUID assinatura = assinaturas.get( linhas.getObject( 1, UUID.class ) );
						if( assinatura == null ) throw new ArgousFormsApiException( 409, "ASSINATURA_INCONSISTENTE", "A etapa referencia uma assinatura ausente desta versão." );
						ProtocoloEtapaAssinatura vinculo = new ProtocoloEtapaAssinatura();
						vinculo.setIdProtocoloEtapa( item.getValue() );
						vinculo.setIdAssinatura( assinatura );
						new ProtocoloEtapaAssinaturaNegocio( conexao, vinculo ).insere();
					}
				}
			}
		}
	}

	private void copiarWord( Conexao conexao, UUID origem, UUID destino, QtData agora ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ARQUIVO_MODELO_DOCX from Processos.PROTOCOLO_DOCUMENTO_DOCX where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "WORD_AUSENTE", "Modelo Word publicado sem arquivo de origem." );
				ProtocoloDocumentoDocx word = new ProtocoloDocumentoDocx();
				word.setIdProtocoloDocumentoVersao( destino );
				word.setIdArquivoModeloDocx( linha.getObject( 1, UUID.class ) );
				word.setDtInclusao( agora );
				new ProtocoloDocumentoDocxNegocio( conexao, word ).insere();
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_MARCA, TP_MARCA, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoDocxCampo campo = new ProtocoloDocumentoDocxCampo();
					campo.setIdDocxCampo( UUID.randomUUID() );
					campo.setIdProtocoloDocumentoVersao( destino );
					campo.setDsMarca( linhas.getString( 1 ) );
					campo.setTpMarca( linhas.getString( 2 ) );
					campo.setIdVariavel( linhas.getObject( 3, UUID.class ) );
					campo.setIdAtributo( (Integer) linhas.getObject( 4 ) );
					new ProtocoloDocumentoDocxCampoNegocio( conexao, campo ).insere();
				}
			}
		}
	}

	private void copiarPdf( Conexao conexao, UUID origem, UUID destino, QtData agora, Map<UUID, UUID> assinaturas ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ARQUIVO_MODELO_PDF from Processos.PROTOCOLO_DOCUMENTO_PDF where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "PDF_AUSENTE", "Modelo PDF publicado sem arquivo de origem." );
				ProtocoloDocumentoPDF pdf = new ProtocoloDocumentoPDF();
				pdf.setIdProtocoloDocumentoVersao( destino );
				pdf.setIdArquivoModeloPdf( linha.getObject( 1, UUID.class ) );
				pdf.setDtInclusao( agora );
				new ProtocoloDocumentoPDFNegocio( conexao, pdf ).insere();
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_VARIAVEL, ID_ATRIBUTO, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO, DS_CAMPO_PDF, ID_ASSINATURA from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
					campo.setIdPdfCampo( UUID.randomUUID() );
					campo.setIdProtocoloDocumentoVersao( destino );
					campo.setIdVariavel( linhas.getObject( 1, UUID.class ) );
					campo.setIdAtributo( (Integer) linhas.getObject( 2 ) );
					campo.setNrPagina( linhas.getInt( 3 ) );
					campo.setVlPosX( linhas.getBigDecimal( 4 ) );
					campo.setVlPosY( linhas.getBigDecimal( 5 ) );
					campo.setVlLargura( linhas.getBigDecimal( 6 ) );
					campo.setVlAltura( linhas.getBigDecimal( 7 ) );
					campo.setJsApresentacao( linhas.getString( 8 ) );
					campo.setDsCampoPdf( linhas.getString( 9 ) );
					UUID assinatura = linhas.getObject( 10, UUID.class );
					campo.setIdAssinatura( assinatura == null ? null : assinaturas.get( assinatura ) );
					new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).insere();
				}
			}
		}
	}

	private void copiarHtml( Conexao conexao, UUID origem, UUID destino, QtData agora ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_DOCUMENTO_HTML where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "HTML_AUSENTE", "Modelo HTML publicado sem conteúdo." );
				ProtocoloDocumentoHTML html = new ProtocoloDocumentoHTML();
				html.setIdProtocoloDocumentoVersao( destino );
				html.setDtInclusao( agora );
				new ProtocoloDocumentoHTMLNegocio( conexao, html ).insere();
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_NOME_ARQUIVO, NR_ORDEM, DS_CONTEUDO from Processos.PROTOCOLO_DOCUMENTO_HTML_CSS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by NR_ORDEM" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoHtmlCss estilo = new ProtocoloDocumentoHtmlCss();
					estilo.setIdDocumentoCss( UUID.randomUUID() );
					estilo.setIdProtocoloDocumentoVersao( destino );
					estilo.setDsNomeArquivo( linhas.getString( 1 ) );
					estilo.setNrOrdem( linhas.getInt( 2 ) );
					estilo.setDsConteudo( linhas.getString( 3 ) );
					new ProtocoloDocumentoHtmlCssNegocio( conexao, estilo ).insere();
				}
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select TP_PARTE, NR_ORDEM, TX_HTML from Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoHtmlParte parte = new ProtocoloDocumentoHtmlParte();
					parte.setIdDocumentoHtmlParte( UUID.randomUUID() );
					parte.setIdProtocoloDocumentoVersao( destino );
					parte.setTpParte( linhas.getString( 1 ) );
					parte.setNrOrdem( linhas.getInt( 2 ) );
					parte.setTxHtml( linhas.getString( 3 ) );
					new ProtocoloDocumentoHtmlParteNegocio( conexao, parte ).insere();
				}
			}
		}
	}

	private Map<UUID, UUID> copiarFluxo( Conexao conexao, UUID origem, UUID destino, Map<UUID, UUID> formularios, Map<UUID, UUID> documentos ) throws Exception {

		Map<UUID, UUID> etapas = new HashMap<>();
		Map<UUID, UUID> saidas = new HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA, ID_FORMULARIO, DS_TITULO, DS_OBSERVACOES, NR_POSICAO_X, NR_POSICAO_Y, TX_SCRIPT_INICIALIZACAO, TX_SCRIPT_FINALIZACAO, ID_ENCAMINHAMENTO, JS_GERACAO_DOCUMENTOS, TP_BLOCO, TP_RESULTADO_PADRAO, NR_PRAZO, TP_UNIDADE_PRAZO, VL_LARGURA, VL_ALTURA, NR_POSICAO_FIM_X, NR_POSICAO_FIM_Y, TP_LADO_ENTRADA, TP_LADO_SAIDA, CD_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID antigo = linhas.getObject( 1, UUID.class );
					String bloco = linhas.getString( 11 );
					UUID formulario = formularios.get( linhas.getObject( 2, UUID.class ) );
					if( "E".equals( bloco ) && formulario == null ) throw new ArgousFormsApiException( 409, "FLUXO_INCONSISTENTE", "Uma etapa do fluxo não possui formulário nesta versão." );
					ProtocoloEtapa etapa = new ProtocoloEtapa();
					etapa.setIdProtocoloEtapa( UUID.randomUUID() );
					etapa.setIdProtocoloVersao( destino );
					etapa.setTpBloco( bloco );
					etapa.setIdFormulario( formulario );
					etapa.setTpResultadoPadrao( linhas.getString( 12 ) );
					etapa.setNrPrazo( linhas.getObject( 13 ) == null ? null : linhas.getInt( 13 ) );
					etapa.setTpUnidadePrazo( linhas.getString( 14 ) );
					etapa.setDsTitulo( linhas.getString( 3 ) );
					etapa.setCdEtapa( linhas.getString( 21 ) );
					etapa.setDsObservacoes( linhas.getString( 4 ) );
					etapa.setNrPosicaoX( linhas.getObject( 5 ) == null ? null : linhas.getInt( 5 ) );
					etapa.setNrPosicaoY( linhas.getObject( 6 ) == null ? null : linhas.getInt( 6 ) );
					etapa.setVlLargura( linhas.getObject( 15 ) == null ? null : linhas.getInt( 15 ) );
					etapa.setVlAltura( linhas.getObject( 16 ) == null ? null : linhas.getInt( 16 ) );
					etapa.setNrPosicaoFimX( linhas.getObject( 17 ) == null ? null : linhas.getInt( 17 ) );
					etapa.setNrPosicaoFimY( linhas.getObject( 18 ) == null ? null : linhas.getInt( 18 ) );
					etapa.setTpLadoEntrada( linhas.getString( 19 ) );
					etapa.setTpLadoSaida( linhas.getString( 20 ) );
					etapa.setTxScriptInicializacao( linhas.getString( 7 ) );
					etapa.setTxScriptFinalizacao( linhas.getString( 8 ) );
					UUID saida = linhas.getObject( 9, UUID.class );
					if( saida != null ) saidas.put( antigo, saida );
					etapa.setJsGeracaoDocumentos( remapearDocumentos( linhas.getString( 10 ), documentos ) );
					new ProtocoloEtapaNegocio( conexao, etapa ).insere();
					etapas.put( antigo, etapa.getIdProtocoloEtapa() );
				}
			}
		}

		for( Map.Entry<UUID, UUID> item : etapas.entrySet() ) copiarDestinatarios( conexao, item.getKey(), item.getValue(), etapas );
		Map<UUID, UUID> encaminhamentos = copiarEncaminhamentos( conexao, origem, destino, etapas );
		for( Map.Entry<UUID, UUID> item : saidas.entrySet() ) {
			ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, etapas.get( item.getKey() ) );
			etapa.setIdEncaminhamento( encaminhamentos.get( item.getValue() ) );
			new ProtocoloEtapaNegocio( conexao, etapa ).altera();
		}
		return etapas;
	}

	private String remapearDocumentos( String definicao, Map<UUID, UUID> documentos ) throws Exception {

		if( definicao == null ) return null;
		JSONObject json = new JSONObject( definicao );
		JSONArray anteriores = json.optJSONArray( "aoFinalizar" );
		if( anteriores == null ) return definicao;
		JSONArray novos = new JSONArray();
		for( int i = 0; i < anteriores.length(); i++ ) {
			UUID novo = documentos.get( UUID.fromString( anteriores.getString( i ) ) );
			if( novo == null ) throw new ArgousFormsApiException( 409, "DOCUMENTO_INCONSISTENTE", "Uma etapa gera um documento ausente desta versão." );
			novos.put( novo.toString() );
		}
		json.put( "aoFinalizar", novos );
		return json.toString();
	}

	private void copiarDestinatarios( Conexao conexao, UUID origem, UUID destino, Map<UUID, UUID> etapas ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG_GRUPO, CD_TAG_USUARIO, CD_TAG_VINCULO, TP_REFERENCIA, TP_PAPEL, ID_ETAPA_REFERENCIA, JS_CONDICAO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloEtapaDestinatario regra = new ProtocoloEtapaDestinatario();
					regra.setIdEtapaDestinatario( UUID.randomUUID() );
					regra.setIdProtocoloEtapa( destino );
					regra.setIdUsuarioSistema( linhas.getObject( 1, UUID.class ) );
					regra.setIdGrupo( (Integer) linhas.getObject( 2 ) );
					regra.setCdTagGrupo( linhas.getString( 3 ) );
					regra.setCdTagUsuario( linhas.getString( 4 ) );
					regra.setCdTagVinculo( linhas.getString( 5 ) );
					regra.setTpReferencia( linhas.getString( 6 ) );
					regra.setTpPapel( linhas.getString( 7 ) );
					UUID idReferencia = linhas.getObject( 8, UUID.class );
					regra.setIdEtapaReferencia( idReferencia == null ? null : etapas.get( idReferencia ) );
					regra.setJsCondicao( linhas.getString( 9 ) );
					new ProtocoloEtapaDestinatarioNegocio( conexao, regra ).insere();
				}
			}
		}
	}

	private Map<UUID, UUID> copiarEncaminhamentos( Conexao conexao, UUID origem, UUID destino, Map<UUID, UUID> etapas ) throws Exception {

		Map<UUID, UUID> ids = new HashMap<>();
		Map<UUID, UUID> proximos = new HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ENCAMINHAMENTO, TP_ENCAMINHAMENTO, TX_TESTE, ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO, DS_ROTULO, NR_POSICAO_X, NR_POSICAO_Y, TP_LADO_ENTRADA, TP_LADO_SIM, TP_LADO_NAO from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID antigo = linhas.getObject( 1, UUID.class );
					UUID etapa = etapas.get( linhas.getObject( 4, UUID.class ) );
					if( etapa == null ) throw new ArgousFormsApiException( 409, "FLUXO_INCONSISTENTE", "Encaminhamento sem etapa de destino nesta versão." );
					Encaminhamento caminho = new Encaminhamento();
					caminho.setIdEncaminhamento( UUID.randomUUID() );
					caminho.setIdProtocoloVersao( destino );
					caminho.setTpEncaminhamento( linhas.getString( 2 ) );
					caminho.setTxTeste( linhas.getString( 3 ) );
					caminho.setDsRotulo( linhas.getString( 6 ) );
					caminho.setNrPosicaoX( linhas.getObject( 7 ) == null ? null : linhas.getInt( 7 ) );
					caminho.setNrPosicaoY( linhas.getObject( 8 ) == null ? null : linhas.getInt( 8 ) );
					caminho.setTpLadoEntrada( linhas.getString( 9 ) );
					caminho.setTpLadoSim( linhas.getString( 10 ) );
					caminho.setTpLadoNao( linhas.getString( 11 ) );
					caminho.setIdProximaEtapa( etapa );
					new EncaminhamentoNegocio( conexao, caminho ).insere();
					ids.put( antigo, caminho.getIdEncaminhamento() );
					UUID proximo = linhas.getObject( 5, UUID.class );
					if( proximo != null ) proximos.put( antigo, proximo );
				}
			}
		}
		for( Map.Entry<UUID, UUID> item : proximos.entrySet() ) {
			Encaminhamento caminho = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, ids.get( item.getKey() ) );
			caminho.setIdProximoEncaminhamento( ids.get( item.getValue() ) );
			new EncaminhamentoNegocio( conexao, caminho ).altera();
		}
		return ids;
	}

	private void copiarGestores( Conexao conexao, UUID origem, UUID destino ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG_GRUPO, CD_TAG_USUARIO, CD_TAG_VINCULO from Processos.PROTOCOLO_GESTORES_ELEGIVEIS where ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, origem );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloGestorElegivel regra = new ProtocoloGestorElegivel();
					regra.setIdGestorElegivel( UUID.randomUUID() );
					regra.setIdProtocoloVersao( destino );
					regra.setIdUsuarioSistema( linhas.getObject( 1, UUID.class ) );
					regra.setIdGrupo( (Integer) linhas.getObject( 2 ) );
					regra.setCdTagGrupo( linhas.getString( 3 ) );
					regra.setCdTagUsuario( linhas.getString( 4 ) );
					regra.setCdTagVinculo( linhas.getString( 5 ) );
					new ProtocoloGestorElegivelNegocio( conexao, regra ).insere();
				}
			}
		}
	}
}
