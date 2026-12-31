package br.com.argousForms.protocolos;

import java.math.BigDecimal;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.json.JSONArray;
import org.json.JSONObject;
import jakarta.servlet.ServletContext;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.DocumentosService;
import br.com.argousForms.documentos.MongoArmazenamento;
import br.com.argousForms.processos.FontesWord;
import br.com.argousForms.processos.ConteudoEspacoDocumento;
import br.com.argousForms.processos.DocumentoPdfProcessoService;
import br.com.argousForms.processos.FontesAssinatura;
import br.com.argousForms.model.negocio.docs.PastaNegocio;
import br.com.argousForms.model.negocio.processos.EncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioNegocio;
import br.com.argousForms.model.negocio.processos.FormularioElementoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioVariavelNegocio;
import br.com.argousForms.model.negocio.processos.ProcotoloVariavelVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHTMLNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoDocxNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoDocxCampoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHtmlCssNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoHtmlParteNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoPDFNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoPdfCampoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloDocumentoVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaDestinatarioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloGestorElegivelNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloRecursoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVariavelNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoDocumentoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoVariavelNegocio;
import br.com.argousForms.model.persistencia.docs.Pasta;
import br.com.argousForms.model.persistencia.processos.Encaminhamento;
import br.com.argousForms.model.persistencia.processos.EncaminhamentoLocalizador;
import br.com.argousForms.model.persistencia.processos.Formulario;
import br.com.argousForms.model.persistencia.processos.FormularioElemento;
import br.com.argousForms.model.persistencia.processos.FormularioElementoLocalizador;
import br.com.argousForms.model.persistencia.processos.FormularioLocalizador;
import br.com.argousForms.model.persistencia.processos.FormularioVariavel;
import br.com.argousForms.model.persistencia.processos.FormularioVariavelLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcotoloVariavelVersao;
import br.com.argousForms.model.persistencia.processos.ProcotoloVariavelVersaoLocalizador;
import br.com.argousForms.model.persistencia.processos.Protocolo;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumento;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHTML;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoDocx;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoDocxCampo;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHtmlCss;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoHtmlParte;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPDF;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPDFLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPdfCampo;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoPdfCampoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloDocumentoVersaoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapa;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatarioLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloGestorElegivel;
import br.com.argousForms.model.persistencia.processos.ProtocoloGestorElegivelLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloRecurso;
import br.com.argousForms.model.persistencia.processos.ProtocoloRecursoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVariavel;
import br.com.argousForms.model.persistencia.processos.ProtocoloVariavelLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoDocumento;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoDocumentoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoVariavel;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoVariavelLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.sql.Query;
import quatro.util.QtData;

public final class ProtocolosService {

	private static final Logger LOG = Logger.getLogger( ProtocolosService.class.getName() );

	private final DocumentosService documentos = new DocumentosService();

	public JSONObject publicar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode publicar Protocolos." );
		}
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao;
				int numero;
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_VERSAO, coalesce((select max(p.NR_VERSAO) from Processos.PROTOCOLO_VERSOES p where p.ID_PROTOCOLO = v.ID_PROTOCOLO and p.NR_VERSAO > 0), 0) from Processos.PROTOCOLO_VERSOES v where v.ID_PROTOCOLO = ? and v.NR_VERSAO = -1 for update of v" ) ) {
					consulta.setObject( 1, idProtocolo );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "RASCUNHO_NAO_ENCONTRADO", "Não há rascunho para publicar." );
						idVersao = linha.getObject( 1, UUID.class );
						numero = linha.getInt( 2 ) + 1;
					}
				}
				if( numero > Short.MAX_VALUE ) throw new ArgousFormsApiException( 409, "LIMITE_VERSOES", "O Protocolo atingiu o limite de versões." );
				validarFluxoPublicavel( conexao, idVersao );
				validarOpcoesPublicaveis( conexao, idVersao );
				validarDirecionamentoPublicavel( conexao, idVersao );
				validarDatasConclusaoPublicaveis( conexao, idVersao );
				new OrdemAssinaturasProtocolo().validar( conexao, idVersao );
				if( !existeSql( conexao, "select 1 from Processos.PROTOCOLOS where ID_PROTOCOLO = ? and ID_PASTA is not null", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PASTA_OBRIGATORIA", "Escolha a pasta do Protocolo antes de publicar." );
				}
				if( !existeSql( conexao, "select 1 from Processos.PROTOCOLOS where ID_PROTOCOLO = ? and CD_PREFIXO is not null", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PREFIXO_OBRIGATORIO", "Defina o prefixo do número nas configurações antes de publicar." );
				}
				if( existeSql( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'H'", idVersao ) ) {
					throw new ArgousFormsApiException( 409, "HTML_AINDA_NAO_PUBLICAVEL", "A geração de documentos HTML ainda não está disponível. Retire os modelos HTML deste rascunho antes de publicar." );
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select d.DS_TITULO, c.DS_CAMPO_PDF, c.NR_PAGINA from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = x.ID_PROTOCOLO_DOCUMENTO join Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS c on c.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and c.ID_VARIAVEL is null and c.ID_ATRIBUTO is null and c.ID_ASSINATURA is null order by d.DS_TITULO, c.NR_PAGINA limit 1" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet pendente = consulta.executeQuery() ) {
					if( pendente.next() ) throw new ArgousFormsApiException( 409, "CAMPO_PDF_PENDENTE", "Ligue o espaço " + ( pendente.getString( 2 ) == null ? "da página " + pendente.getInt( 3 ) : pendente.getString( 2 ) ) + " do documento " + pendente.getString( 1 ) + " antes de publicar." );
				}
				}
				if( existeSql( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = pdf.ID_ARQUIVO_MODELO_PDF left join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'P' and (pdf.ID_ARQUIVO_MODELO_PDF is null or av.ID_ARQUIVO_VERSAO is null or a.CD_CONTENT_TYPE <> 'application/pdf' or a.DT_LIXEIRA is not null or a.DT_EXCLUSAO is not null)", idVersao ) ) {
					throw new ArgousFormsApiException( 409, "MODELO_INDISPONIVEL", "Um PDF do Protocolo está indisponível ou inválido." );
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select d.DS_TITULO, c.DS_MARCA from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = x.ID_PROTOCOLO_DOCUMENTO join Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS c on c.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and c.ID_VARIAVEL is null and c.ID_ATRIBUTO is null limit 1" ) ) {
					consulta.setObject( 1, idVersao );
					try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) throw new ArgousFormsApiException( 409, "MARCA_WORD_PENDENTE", "Ligue a marca " + linha.getString( 2 ) + " do documento " + linha.getString( 1 ) + " antes de publicar." ); }
				}
				if( existeSql( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = d.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = word.ID_ARQUIVO_MODELO_DOCX left join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO where x.ID_PROTOCOLO_VERSAO = ? and d.TP_MODELO = 'W' and (word.ID_ARQUIVO_MODELO_DOCX is null or av.ID_ARQUIVO_VERSAO is null or a.CD_CONTENT_TYPE <> 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' or a.DT_LIXEIRA is not null or a.DT_EXCLUSAO is not null)", idVersao ) ) throw new ArgousFormsApiException( 409, "MODELO_WORD_INDISPONIVEL", "Um Word do Protocolo está indisponível." );
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select d.ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES d on d.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ?" ) ) {
					consulta.setObject( 1, idVersao );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) {
							ProtocoloDocumentoVersao documento = ProtocoloDocumentoVersaoLocalizador.buscaProtocoloDocumentoVersao( conexao, linhas.getObject( 1, UUID.class ) );
							if( documento.getDtPublicacao() == null ) {
								documento.setDtPublicacao( agora );
								new ProtocoloDocumentoVersaoNegocio( conexao, documento ).altera();
							}
						}
					}
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				versao.setNrVersao( numero );
				versao.setTpSituacao( "P" );
				versao.setIdUsuarioPublicou( usuario.idUsuario() );
				versao.setDtPublicacao( agora );
				versao.setDtAlteracao( agora );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				Protocolo protocolo = ProtocoloLocalizador.buscaProtocolo( conexao, idProtocolo );
				protocolo.setSnAtivo( true );
				new ProtocoloNegocio( conexao, protocolo ).altera();
				conexao.commit();
				return new JSONObject().put( "idProtocolo", idProtocolo.toString() ).put( "numeroVersao", numero );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private boolean existeSql( Conexao conexao, String sql, UUID id ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, id );
			try ( ResultSet linhas = consulta.executeQuery() ) { return linhas.next(); }
		}
	}

	void validarOpcoesPublicaveis( Conexao conexao, UUID idVersao ) throws Exception {

		String sql = "select v.DS_NOME, v.JS_DEFINICAO from Processos.PROTOCOLO_VERSAO_VARIAVEIS pv "
			+ "join Processos.PROTOCOLO_VARIAVEIS x on x.ID_VARIAVEL = pv.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES v on v.ID_VARIAVEL = pv.ID_VARIAVEL and v.NR_VERSAO = pv.NR_VERSAO "
			+ "where pv.ID_PROTOCOLO_VERSAO = ? and x.TP_DADO in ('O', 'C')";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					JSONArray opcoes = OpcoesVariavel.lista( new JSONObject( linhas.getString( "JS_DEFINICAO" ) ) );
					boolean ativa = false;
					for( int indice = 0; indice < opcoes.length(); indice++ ) ativa |= opcoes.getJSONObject( indice ).optBoolean( "ativa", true );
					if( !ativa ) throw new ArgousFormsApiException( 409, "OPCOES_OBRIGATORIAS", "Defina as opções do campo " + linhas.getString( "DS_NOME" ) + "." );
				}
			}
		}
	}

	private void validarDirecionamentoPublicavel( Conexao conexao, UUID idVersao ) throws Exception {

		String sintaxe = "select e.DS_TITULO, Processos.erro_condicao(?, null, d.JS_CONDICAO) "
			+ "from Processos.PROTOCOLO_ETAPA_DESTINATARIOS d "
			+ "join Processos.PROTOCOLOS_ETAPAS e on e.ID_PROTOCOLO_ETAPA = d.ID_PROTOCOLO_ETAPA "
			+ "where e.ID_PROTOCOLO_VERSAO = ? and d.JS_CONDICAO is not null "
			+ "and Processos.erro_condicao(?, null, d.JS_CONDICAO) is not null limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sintaxe ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idVersao );
			consulta.setObject( 3, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( linha.next() ) throw new ArgousFormsApiException( 409, "DIRECIONAMENTO_INVALIDO", "Direcionamento da etapa " + linha.getString( 1 ) + ": " + linha.getString( 2 ) );
			}
		}
		String anterior = "select e.DS_TITULO, v.CD_VARIAVEL from Processos.PROTOCOLO_ETAPA_DESTINATARIOS d "
			+ "join Processos.PROTOCOLOS_ETAPAS e on e.ID_PROTOCOLO_ETAPA = d.ID_PROTOCOLO_ETAPA "
			+ "cross join lateral jsonb_array_elements(d.JS_CONDICAO -> 'regras') regra "
			+ "join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = (regra ->> 'idVariavel')::uuid "
			+ "where e.ID_PROTOCOLO_VERSAO = ? and d.JS_CONDICAO is not null and not exists ("
			+ "select 1 from Processos.PROTOCOLOS_ETAPAS origem "
			+ "join Processos.FORMULARIO_VARIAVEIS fv on fv.ID_FORMULARIO = origem.ID_FORMULARIO "
			+ "where origem.ID_PROTOCOLO_ETAPA = any(Processos.etapas_sempre_antes(?, e.ID_PROTOCOLO_ETAPA)) "
			+ "and fv.ID_VARIAVEL = v.ID_VARIAVEL and fv.TP_ACESSO = 'E' and fv.SN_OBRIGATORIA and fv.JS_CONDICAO is null) limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( anterior ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( linha.next() ) throw new ArgousFormsApiException( 409, "CAMPO_DIRECIONAMENTO_INVALIDO",
					"O direcionamento da etapa " + linha.getString( 1 ) + " depende de " + linha.getString( 2 ) + ", que não é obrigatório numa etapa anterior em todos os caminhos." );
			}
		}
	}

	private void validarFluxoPublicavel( Conexao conexao, UUID idVersao ) throws Exception {

		JSONArray pendenciasFluxo = new FluxoProtocolosService().pendenciasEstrutura( conexao, idVersao );
		if( pendenciasFluxo.length() > 0 ) {
			JSONObject primeira = pendenciasFluxo.getJSONObject( 0 );
			throw new ArgousFormsApiException( 409, primeira.getString( "codigo" ), primeira.getString( "mensagem" ) );
		}
		if( !existeSql( conexao, "select 1 from Processos.PROTOCOLO_GESTORES_ELEGIVEIS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
			throw new ArgousFormsApiException( 409, "GESTOR_ELEGIVEL_OBRIGATORIO", "Defina ao menos uma regra de gestor elegível antes de publicar." );
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select count(*) filter (where not exists (select 1 from Processos.ENCAMINHAMENTOS caminho where caminho.ID_PROTOCOLO_VERSAO = etapa.ID_PROTOCOLO_VERSAO and caminho.ID_PROXIMA_ETAPA = etapa.ID_PROTOCOLO_ETAPA)), count(*) filter (where etapa.ID_ENCAMINHAMENTO is null) from Processos.PROTOCOLOS_ETAPAS etapa where etapa.ID_PROTOCOLO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				linha.next();
				if( linha.getInt( 1 ) != 1 || linha.getInt( 2 ) < 1 ) {
					throw new ArgousFormsApiException( 409, "FLUXO_INCOMPLETO", "A publicação exige uma etapa inicial e ao menos uma etapa final." );
				}
			}
		}
		if( existeSql( conexao, "select 1 from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_VERSAO = ? and e.TP_BLOCO = 'E' and not exists (select 1 from Processos.PROTOCOLO_ETAPA_DESTINATARIOS d where d.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA)", idVersao ) ) {
			throw new ArgousFormsApiException( 409, "ETAPA_SEM_DESTINATARIO", "Defina ao menos um destinatário em cada etapa antes de publicar." );
		}
		if( existeSql( conexao, "select 1 from Processos.PROTOCOLOS_ETAPAS e cross join Cadastro.INSTITUICAO i where e.ID_PROTOCOLO_VERSAO = ? and e.TP_BLOCO = 'E' and i.ID_INSTITUICAO = 1 and not i.SN_PERMITIR_DESTINATARIOS_UNICOS and not exists (select 1 from Processos.PROTOCOLO_ETAPA_DESTINATARIOS d where d.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA and (d.TP_REFERENCIA <> 'F' or d.ID_GRUPO is not null or d.CD_TAG_GRUPO is not null or d.CD_TAG_USUARIO is not null or d.CD_TAG_VINCULO is not null))", idVersao ) ) {
			throw new ArgousFormsApiException( 409, "DESTINATARIO_NOMINAL", "A política da instituição exige uma regra de destinatários não limitada a um único usuário em cada etapa." );
		}
	}

	public JSONObject associarPasta( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idPasta ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String idVersao = exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
				if( idPasta != null ) documentos.exigirPastaParaProtocolo( conexao, usuario, idPasta );
				Protocolo protocolo = ProtocoloLocalizador.buscaProtocolo( conexao, idProtocolo );
				if( !Objects.equals( idPasta, protocolo.getIdPasta() ) && existe( conexao,
					"select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS where ID_PROTOCOLO_VERSAO = :id", UUID.fromString( idVersao ) ) ) {
					throw new ArgousFormsApiException( 409, "PASTA_COM_MODELOS", "Remova os modelos de documento antes de trocar a pasta do Protocolo." );
				}
				if( !Objects.equals( idPasta, protocolo.getIdPasta() ) && existe( conexao,
					"select 1 from Processos.PROTOCOLO_RECURSOS where ID_PROTOCOLO = :id", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PASTA_COM_RECURSOS", "Remova os recursos antes de trocar a pasta do Protocolo." );
				}
				protocolo.setIdPasta( idPasta );
				new ProtocoloNegocio( conexao, protocolo ).altera();
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, UUID.fromString( idVersao ) );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return consultar( usuario, idProtocolo );
	}

	public JSONObject salvarVariavel( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idVariavel, String codigoInformado, String nomeInformado, String tipoInformado, String descricaoInformada, JSONObject definicaoInformada ) throws Exception {

		exigirCriador( usuario );
		String codigo = codigoInformado == null ? "" : codigoInformado.strip();
		String nome = nomeInformado == null ? "" : nomeInformado.strip();
		String descricao = descricaoInformada == null ? "" : descricaoInformada.strip();
		if( codigo.isEmpty() || codigo.length() > 100 || nome.isEmpty() || nome.length() > 255 || tipoInformado == null || !tipoInformado.matches( "[SIRMVBODHTC]" ) ) {
			throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Informe código, nome e tipo válidos para a variável." );
		}
		String definicaoJson = definicaoInformada == null ? null : DefinicaoVariavelTexto.validar( tipoInformado, definicaoInformada ).toString();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String idVersao = exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
				JSONObject erp = definicaoInformada == null ? null : definicaoInformada.optJSONObject( "erp" );
				if( erp != null ) {
					UUID idChave = UUID.fromString( erp.getString( "idVariavelChave" ) );
					if( idChave.equals( idVariavel ) || !variavelDaVersao( conexao, idVersao, idChave ) ) throw new ArgousFormsApiException( 400, "CHAVE_ERP_INVALIDA", "A chave do ERP deve ser outra variável deste Protocolo." );
				}
				JSONObject origem = definicaoInformada == null ? null : definicaoInformada.optJSONObject( "origem" );
				if( origem != null && "INSTITUICAO".equals( origem.optString( "tipo" ) )
					&& !variavelInstituicaoAtiva( conexao, origem.getInt( "idAtributo" ) ) ) {
					throw new ArgousFormsApiException( 400, "ATRIBUTO_INATIVO", "A variável da instituição não existe ou está inativa." );
				}
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				ProtocoloVariavel variavel;
				ProcotoloVariavelVersao definicao;
				boolean novaDefinicao = idVariavel == null;
				if( idVariavel == null ) {
					if( "O".equals( tipoInformado ) || "C".equals( tipoInformado ) ) OpcoesVariavel.validar( definicaoInformada, null, false );
					variavel = new ProtocoloVariavel();
					variavel.setIdProtocolo( idProtocolo );
					variavel.setDtInclusao( agora );
					variavel.setCdVariavel( codigo );
					variavel.setTpDado( tipoInformado );
					variavel.setDsDescricao( descricao.isEmpty() ? null : descricao );
					new ProtocoloVariavelNegocio( conexao, variavel ).insere();
					definicao = new ProcotoloVariavelVersao();
					definicao.setIdVariavel( variavel.getIdVariavel() );
					definicao.setNrVersao( 1 );
					definicao.setDtInclusao( agora );
					definicao.setJsDefinicao( definicaoJson == null ? "{}" : definicaoJson );
				} else {
					variavel = ProtocoloVariavelLocalizador.buscaProtocoloVariavel( conexao, idVariavel );
					if( variavel == null || !idProtocolo.equals( variavel.getIdProtocolo() ) ) {
						throw new ArgousFormsApiException( 404, "VARIAVEL_NAO_ENCONTRADA", "Variável não encontrada neste Protocolo." );
					}
					ProtocoloVersaoVariavel associacao = ProtocoloVersaoVariavelLocalizador.buscaPorProtocoloPorVariavel( conexao, UUID.fromString( idVersao ), idVariavel );
					if( associacao == null ) throw new ArgousFormsApiException( 404, "VARIAVEL_NAO_ENCONTRADA", "Variável não encontrada neste rascunho." );
					definicao = ProcotoloVariavelVersaoLocalizador.buscaPorVariaveisPorVersao( conexao, idVariavel, associacao.getNrVersao() );
					boolean publicada = variavelPublicada( conexao, idVariavel );
					if( "O".equals( tipoInformado ) || "C".equals( tipoInformado ) ) {
						OpcoesVariavel.validar( definicaoInformada == null ? new JSONObject( definicao.getJsDefinicao() ) : definicaoInformada,
							new JSONObject().put( "opcoes", codigosPublicados( conexao, idVariavel ) ), publicada );
					}
					if( publicada ) {
						if( !codigo.equals( variavel.getCdVariavel() ) || !tipoInformado.equals( variavel.getTpDado() ) || !Objects.equals( descricao.isEmpty() ? null : descricao, variavel.getDsDescricao() ) ) {
							throw new ArgousFormsApiException( 409, "IDENTIDADE_VARIAVEL_IMUTAVEL", "Código, tipo e descrição de uma variável publicada não podem ser alterados." );
						}
						if( nome.equals( definicao.getDsNome() ) && mesmaDefinicao( definicao.getJsDefinicao(), definicaoJson == null ? definicao.getJsDefinicao() : definicaoJson ) ) {
							conexao.commit();
							return new JSONObject().put( "idVariavel", idVariavel.toString() );
						}
						if( definicaoPublicada( conexao, idVariavel, associacao.getNrVersao() ) ) {
							ProcotoloVariavelVersao anterior = definicao;
							definicao = new ProcotoloVariavelVersao();
							definicao.setIdVariavel( idVariavel );
							definicao.setNrVersao( proximaVersaoVariavel( conexao, idVariavel ) );
							definicao.setDtInclusao( agora );
							definicao.setJsDefinicao( anterior.getJsDefinicao() );
							novaDefinicao = true;
						}
					} else {
						variavel.setCdVariavel( codigo );
						variavel.setTpDado( tipoInformado );
						variavel.setDsDescricao( descricao.isEmpty() ? null : descricao );
						new ProtocoloVariavelNegocio( conexao, variavel ).altera();
					}
				}
				definicao.setDsNome( nome );
				if( definicaoJson != null ) definicao.setJsDefinicao( definicaoJson );
				if( novaDefinicao ) {
					new ProcotoloVariavelVersaoNegocio( conexao, definicao ).insere();
					if( idVariavel == null ) {
						ProtocoloVersaoVariavel associacao = new ProtocoloVersaoVariavel();
						associacao.setIdProtocoloVersao( UUID.fromString( idVersao ) );
						associacao.setIdVariavel( variavel.getIdVariavel() );
						associacao.setNrVersao( 1 );
						new ProtocoloVersaoVariavelNegocio( conexao, associacao ).insere();
					} else {
						ProtocoloVersaoVariavel associacao = ProtocoloVersaoVariavelLocalizador.buscaPorProtocoloPorVariavel( conexao, UUID.fromString( idVersao ), idVariavel );
						new ProtocoloVersaoVariavelNegocio( conexao, associacao ).exclui();
						ProtocoloVersaoVariavel novoVinculo = new ProtocoloVersaoVariavel();
						novoVinculo.setIdProtocoloVersao( UUID.fromString( idVersao ) );
						novoVinculo.setIdVariavel( idVariavel );
						novoVinculo.setNrVersao( definicao.getNrVersao() );
						new ProtocoloVersaoVariavelNegocio( conexao, novoVinculo ).insere();
					}
				} else new ProcotoloVariavelVersaoNegocio( conexao, definicao ).altera();

				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, UUID.fromString( idVersao ) );
				versao.setDtAlteracao( agora );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
				return new JSONObject().put( "idVariavel", variavel.getIdVariavel().toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private JSONArray codigosPublicados( Conexao conexao, UUID idVariavel ) throws Exception {

		JSONArray codigos = new JSONArray();
		Set<String> vistos = new HashSet<>();
		String sql = "select vv.JS_DEFINICAO from Processos.PROTOCOLO_VERSAO_VARIAVEIS pv "
			+ "join Processos.PROTOCOLO_VERSOES p on p.ID_PROTOCOLO_VERSAO = pv.ID_PROTOCOLO_VERSAO "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "where pv.ID_VARIAVEL = ? and p.NR_VERSAO > 0";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					JSONArray opcoes = OpcoesVariavel.lista( new JSONObject( linhas.getString( 1 ) ) );
					for( int indice = 0; indice < opcoes.length(); indice++ ) {
						String codigo = opcoes.getJSONObject( indice ).optString( "codigo" );
						if( vistos.add( codigo ) ) codigos.put( new JSONObject().put( "codigo", codigo ) );
					}
				}
			}
		}
		return codigos;
	}

	private boolean variavelPublicada( Conexao conexao, UUID idVariavel ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select x.ID_VARIAVEL from Processos.PROTOCOLO_VERSAO_VARIAVEIS x join Processos.PROTOCOLO_VERSOES v "
				+ "on v.ID_PROTOCOLO_VERSAO = x.ID_PROTOCOLO_VERSAO where x.ID_VARIAVEL = :variavel and v.NR_VERSAO > 0" );
			query.setParameter( "variavel", idVariavel.toString() );
			query.executeQuery();
			return !query.isEmpty();
		}
	}

	private boolean definicaoPublicada( Conexao conexao, UUID idVariavel, int nrVersao ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select x.ID_VARIAVEL from Processos.PROTOCOLO_VERSAO_VARIAVEIS x join Processos.PROTOCOLO_VERSOES v "
				+ "on v.ID_PROTOCOLO_VERSAO = x.ID_PROTOCOLO_VERSAO where x.ID_VARIAVEL = :variavel and x.NR_VERSAO = :versao and v.NR_VERSAO > 0" );
			query.setParameter( "variavel", idVariavel.toString() );
			query.setParameter( "versao", nrVersao );
			query.executeQuery();
			return !query.isEmpty();
		}
	}

	private boolean mesmaDefinicao( String anterior, String atual ) throws Exception {

		return mesmoValorJson( new JSONObject( anterior ), new JSONObject( atual ) );
	}

	private boolean mesmoValorJson( Object anterior, Object atual ) throws Exception {

		if( anterior instanceof JSONObject objetoAnterior && atual instanceof JSONObject objetoAtual ) {
			if( objetoAnterior.length() != objetoAtual.length() ) return false;
			
			Iterator itr = objetoAnterior.keys();
			
			while( itr.hasNext() ) {
				String chave = (String) itr.next();
				if( !objetoAtual.has( chave ) || !mesmoValorJson( objetoAnterior.get( chave ), objetoAtual.get( chave ) ) ) return false;
			}
			return true;
		}
		if( anterior instanceof JSONArray listaAnterior && atual instanceof JSONArray listaAtual ) {
			if( listaAnterior.length() != listaAtual.length() ) return false;
			for( int indice = 0; indice < listaAnterior.length(); indice++ ) {
				if( !mesmoValorJson( listaAnterior.get( indice ), listaAtual.get( indice ) ) ) return false;
			}
			return true;
		}
		if( anterior instanceof Number numeroAnterior && atual instanceof Number numeroAtual ) {
			return new BigDecimal( numeroAnterior.toString() ).compareTo( new BigDecimal( numeroAtual.toString() ) ) == 0;
		}
		return Objects.equals( anterior, atual );
	}

	private int proximaVersaoVariavel( Conexao conexao, UUID idVariavel ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select coalesce(max(NR_VERSAO), 0) + 1 from Processos.PROTOCOLO_VARIAVEL_VERSOES where ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idVariavel );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); return linha.getInt( 1 ); }
		}
	}

	public JSONObject criar( AutenticacaoLocalService.Usuario usuario, String tituloInformado, String descricaoInformada ) throws Exception {

		exigirCriador( usuario );
		String titulo = titulo( tituloInformado );
		String descricao = descricaoInformada == null ? "" : descricaoInformada.strip();
		UUID id;
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				QtData agora = new QtData( Instant.now().toEpochMilli() );
				Protocolo protocolo = new Protocolo();
				protocolo.setIdUsuarioCriador( usuario.idUsuario() );
				protocolo.setDsTitulo( titulo );
				protocolo.setDsDescricao( descricao.isEmpty() ? null : descricao );
				protocolo.setDtInclusao( agora );
				protocolo.setSnAtivo( false );
				protocolo.setTpSequencia( "A" );
				new ProtocoloNegocio( conexao, protocolo ).insere();

				ProtocoloVersao versao = new ProtocoloVersao();
				versao.setIdProtocolo( protocolo.getIdProtocolo() );
				versao.setNrVersao( -1 );
				versao.setTpSituacao( "R" );
				versao.setIdUsuarioAbriu( usuario.idUsuario() );
				versao.setIdUsuarioResponsavel( usuario.idUsuario() );
				versao.setDtInclusao( agora );
				versao.setDtAlteracao( agora );
				versao.setSnPermiteConvidados( false );
				versao.setSnGestorFinaliza( true );
				versao.setTpLigacao( "O" );
				versao.setDsTitulo( titulo );
				versao.setDsDescricao( descricao.isEmpty() ? null : descricao );
				new ProtocoloVersaoNegocio( conexao, versao ).insere();

				id = protocolo.getIdProtocolo();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return consultar( usuario, id );
	}

	public JSONObject excluir( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				if( existe( conexao, "select 1 from Processos.PROCESSOS p join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO where v.ID_PROTOCOLO = :id", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PROTOCOLO_EM_USO", "Um Processo já foi iniciado a partir deste Protocolo." );
				}
				if( existe( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = :id and NR_VERSAO > 0", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PROTOCOLO_PUBLICADO", "A exclusão de Protocolos publicados ainda não está disponível." );
				}
				if( existe( conexao, "select 1 from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = :id", idVersao ) ) {
					throw new ArgousFormsApiException( 409, "PROTOCOLO_COM_FLUXO", "Este Protocolo já possui etapas; sua exclusão exige revisão do fluxo." );
				}
				List<UUID> modelosPdf = new ArrayList<>();
				List<UUID> modelosHtml = new ArrayList<>();
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select x.ID_PROTOCOLO_DOCUMENTO, v.TP_MODELO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x " +
						"join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
						"where x.ID_PROTOCOLO_VERSAO = :versao" );
					query.setParameter( "versao", idVersao.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						("H".equals( query.getString( "TP_MODELO" ) ) ? modelosHtml : modelosPdf)
							.add( UUID.fromString( query.getString( "ID_PROTOCOLO_DOCUMENTO" ) ) );
					}
					while ( query.next() );
				}
				for( UUID idModelo : modelosPdf ) excluirModeloPdf( conexao, idVersao, idModelo );
				for( UUID idModelo : modelosHtml ) excluirModeloHtml( conexao, idVersao, idModelo );

				List<FormularioVariavel> campos = new ArrayList<>();
				List<Formulario> formularios = new ArrayList<>();
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select fv.* from Processos.FORMULARIO_VARIAVEIS fv join Processos.FORMULARIOS f on f.ID_FORMULARIO = fv.ID_FORMULARIO where f.ID_PROTOCOLO_VERSAO = :id" );
					query.setParameter( "id", idVersao.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						FormularioVariavel campo = new FormularioVariavel();
						FormularioVariavelLocalizador.buscaCampos( campo, query );
						campos.add( campo );
					} while ( query.next() );
				}
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select * from Processos.FORMULARIOS where ID_PROTOCOLO_VERSAO = :id" );
					query.setParameter( "id", idVersao.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						Formulario formulario = new Formulario();
						FormularioLocalizador.buscaCampos( formulario, query );
						formularios.add( formulario );
					} while ( query.next() );
				}
				for( FormularioVariavel campo : campos ) new FormularioVariavelNegocio( conexao, campo ).exclui();
				for( Formulario formulario : formularios ) removerElementosFormulario( conexao, formulario.getIdFormulario() );
				for( Formulario formulario : formularios ) new FormularioNegocio( conexao, formulario ).exclui();

				List<ProtocoloVersaoVariavel> associacoes = new ArrayList<>();
				List<ProcotoloVariavelVersao> definicoes = new ArrayList<>();
				List<ProtocoloVariavel> variaveis = new ArrayList<>();
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select * from Processos.PROTOCOLO_VERSAO_VARIAVEIS where ID_PROTOCOLO_VERSAO = :id" );
					query.setParameter( "id", idVersao.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						ProtocoloVersaoVariavel associacao = new ProtocoloVersaoVariavel();
						ProtocoloVersaoVariavelLocalizador.buscaCampos( associacao, query );
						associacoes.add( associacao );
					} while ( query.next() );
				}
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select vv.* from Processos.PROTOCOLO_VARIAVEL_VERSOES vv join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = vv.ID_VARIAVEL where v.ID_PROTOCOLO = :id" );
					query.setParameter( "id", idProtocolo.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						ProcotoloVariavelVersao definicao = new ProcotoloVariavelVersao();
						ProcotoloVariavelVersaoLocalizador.buscaCampos( definicao, query );
						definicoes.add( definicao );
					} while ( query.next() );
				}
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select * from Processos.PROTOCOLO_VARIAVEIS where ID_PROTOCOLO = :id" );
					query.setParameter( "id", idProtocolo.toString() );
					query.executeQuery();
					if( !query.isEmpty() ) do {
						ProtocoloVariavel variavel = new ProtocoloVariavel();
						ProtocoloVariavelLocalizador.buscaCampos( variavel, query );
						variaveis.add( variavel );
					} while ( query.next() );
				}
				for( ProtocoloVersaoVariavel associacao : associacoes ) new ProtocoloVersaoVariavelNegocio( conexao, associacao ).exclui();
				for( ProcotoloVariavelVersao definicao : definicoes ) new ProcotoloVariavelVersaoNegocio( conexao, definicao ).exclui();
				for( ProtocoloVariavel variavel : variaveis ) new ProtocoloVariavelNegocio( conexao, variavel ).exclui();
				List<ProtocoloRecurso> recursos = new ArrayList<>();
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_RECURSO from Processos.PROTOCOLO_RECURSOS where ID_PROTOCOLO = ?" ) ) {
					consulta.setObject( 1, idProtocolo );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) recursos.add( ProtocoloRecursoLocalizador.buscaProtocoloRecurso( conexao, linhas.getObject( 1, UUID.class ) ) );
					}
				}
				for( ProtocoloRecurso recurso : recursos ) new ProtocoloRecursoNegocio( conexao, recurso ).exclui();
				new ProtocoloVersaoNegocio( conexao, ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao ) ).exclui();
				new ProtocoloNegocio( conexao, ProtocoloLocalizador.buscaProtocolo( conexao, idProtocolo ) ).exclui();
				conexao.commit();
				return new JSONObject().put( "excluido", true );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject descartarRascunho( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO from Processos.PROTOCOLOS where ID_PROTOCOLO = ? for update" ) ) {
					bloqueio.setObject( 1, idProtocolo );
					try ( ResultSet linha = bloqueio.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo não encontrado." );
					}
				}
				UUID idVersao = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				if( !existe( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = :id and NR_VERSAO > 0", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PROTOCOLO_SEM_PUBLICACAO", "Este Protocolo ainda não foi publicado; use Excluir Protocolo." );
				}
				if( existe( conexao, "select 1 from Processos.PROCESSOS where ID_PROTOCOLO_VERSAO = :id", idVersao ) ) {
					throw new ArgousFormsApiException( 409, "RASCUNHO_EM_USO", "Um Processo referencia este rascunho." );
				}

				removerFluxoRascunho( conexao, idVersao );
				List<UUID> modelos = idsDoRascunho( conexao, "select ID_PROTOCOLO_DOCUMENTO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
				for( UUID idModelo : modelos ) {
					ProtocoloVersaoDocumento vinculo = ProtocoloVersaoDocumentoLocalizador.buscaProtocoloVersaoDocumento( conexao, idVersao, idModelo );
					ProtocoloDocumentoVersao versaoModelo = ProtocoloDocumentoVersaoLocalizador.buscaProtocoloDocumentoVersao( conexao, vinculo.getIdProtocoloDocumentoVersao() );
					if( "H".equals( versaoModelo.getTpModelo() ) ) excluirModeloHtml( conexao, idVersao, idModelo );
					else if( "P".equals( versaoModelo.getTpModelo() ) ) excluirModeloPdf( conexao, idVersao, idModelo );
					else throw new ArgousFormsApiException( 409, "MODELO_DESCONHECIDO", "O rascunho contém um modelo de documento desconhecido." );
				}

				for( UUID idFormulario : idsDoRascunho( conexao, "select ID_FORMULARIO from Processos.FORMULARIOS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
					for( UUID idVariavel : idsDoRascunho( conexao, "select ID_VARIAVEL from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = ?", idFormulario ) ) {
						FormularioVariavel campo = new FormularioVariavel();
						campo.setIdFormulario( idFormulario );
						campo.setIdVariavel( idVariavel );
						new FormularioVariavelNegocio( conexao, campo ).exclui();
					}
					removerElementosFormulario( conexao, idFormulario );
					new FormularioNegocio( conexao, FormularioLocalizador.buscaFormulario( conexao, idFormulario ) ).exclui();
				}

				for( UUID idGestor : idsDoRascunho( conexao, "select ID_GESTOR_ELEGIVEL from Processos.PROTOCOLO_GESTORES_ELEGIVEIS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
					new ProtocoloGestorElegivelNegocio( conexao, ProtocoloGestorElegivelLocalizador.buscaProtocoloGestorElegivel( conexao, idGestor ) ).exclui();
				}
				List<UUID> definicoesDoRascunho = idsDoRascunho( conexao, "select vv.ID_VARIAVEL_VERSAO from Processos.PROTOCOLO_VERSAO_VARIAVEIS x join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = x.ID_VARIAVEL and vv.NR_VERSAO = x.NR_VERSAO where x.ID_PROTOCOLO_VERSAO = ?", idVersao );
				for( UUID idVariavel : idsDoRascunho( conexao, "select ID_VARIAVEL from Processos.PROTOCOLO_VERSAO_VARIAVEIS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
					ProtocoloVersaoVariavel vinculo = ProtocoloVersaoVariavelLocalizador.buscaPorProtocoloPorVariavel( conexao, idVersao, idVariavel );
					new ProtocoloVersaoVariavelNegocio( conexao, vinculo ).exclui();
				}
				new ProtocoloVersaoNegocio( conexao, ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao ) ).exclui();

				for( UUID idDefinicao : definicoesDoRascunho ) {
					if( existe( conexao, "select 1 from Processos.PROTOCOLO_VARIAVEL_VERSOES vv join Processos.PROTOCOLO_VERSAO_VARIAVEIS x on x.ID_VARIAVEL = vv.ID_VARIAVEL and x.NR_VERSAO = vv.NR_VERSAO where vv.ID_VARIAVEL_VERSAO = :id", idDefinicao ) ) continue;
					ProcotoloVariavelVersao definicao = new ProcotoloVariavelVersao();
					definicao.setIdVariavelVersao( idDefinicao );
					new ProcotoloVariavelVersaoNegocio( conexao, definicao ).exclui();
				}
				for( UUID idVariavel : idsDoRascunho( conexao, "select ID_VARIAVEL from Processos.PROTOCOLO_VARIAVEIS where ID_PROTOCOLO = ?", idProtocolo ) ) {
					if( !existe( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_VARIAVEIS where ID_VARIAVEL = :id", idVariavel ) ) {
						for( UUID idDefinicao : idsDoRascunho( conexao, "select ID_VARIAVEL_VERSAO from Processos.PROTOCOLO_VARIAVEL_VERSOES where ID_VARIAVEL = ?", idVariavel ) ) {
							ProcotoloVariavelVersao definicao = new ProcotoloVariavelVersao();
							definicao.setIdVariavelVersao( idDefinicao );
							new ProcotoloVariavelVersaoNegocio( conexao, definicao ).exclui();
						}
						new ProtocoloVariavelNegocio( conexao, ProtocoloVariavelLocalizador.buscaProtocoloVariavel( conexao, idVariavel ) ).exclui();
					}
				}
				conexao.commit();
				return new JSONObject().put( "rascunhoDescartado", true );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void removerFluxoRascunho( Conexao conexao, UUID idVersao ) throws Exception {

		for( UUID idEtapa : idsDoRascunho( conexao, "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
			for( UUID idDestinatario : idsDoRascunho( conexao, "select ID_ETAPA_DESTINATARIO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?", idEtapa ) ) {
				new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, idDestinatario ) ).exclui();
			}
			ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, idEtapa );
			if( etapa.getIdEncaminhamento() != null ) {
				etapa.setIdEncaminhamento( null );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			}
		}
		List<UUID> caminhos = idsDoRascunho( conexao, "select ID_ENCAMINHAMENTO from Processos.ENCAMINHAMENTOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
		for( UUID idCaminho : caminhos ) {
			Encaminhamento caminho = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, idCaminho );
			if( caminho.getIdProximoEncaminhamento() != null ) {
				caminho.setIdProximoEncaminhamento( null );
				new EncaminhamentoNegocio( conexao, caminho ).altera();
			}
		}
		for( UUID idCaminho : caminhos ) new EncaminhamentoNegocio( conexao, EncaminhamentoLocalizador.buscaEncaminhamento( conexao, idCaminho ) ).exclui();
		for( UUID idEtapa : idsDoRascunho( conexao, "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) {
			new ProtocoloEtapaNegocio( conexao, ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, idEtapa ) ).exclui();
		}
	}

	private List<UUID> idsDoRascunho( Conexao conexao, String sql, UUID id ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, id );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) ids.add( linhas.getObject( 1, UUID.class ) );
			}
		}
		return ids;
	}

	private boolean existe( Conexao conexao, String sql, UUID id ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( sql );
			query.setParameter( "id", id.toString() );
			query.executeQuery();
			return !query.isEmpty();
		}
	}

	public JSONObject salvarDados( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, String tituloInformado, String descricaoInformada, Boolean gestorFinaliza, String prefixoInformado, String sequencia, Boolean permiteConvidados ) throws Exception {

		exigirCriador( usuario );
		String titulo = tituloInformado == null ? null : titulo( tituloInformado );
		String descricao = descricaoInformada == null ? null : descricaoInformada.strip();
		String prefixo = prefixoInformado == null ? null : prefixoInformado.strip().toUpperCase();
		JSONObject alteracoes = new JSONObject();
		if( titulo != null ) alteracoes.put( "titulo", titulo );
		if( descricao != null ) alteracoes.put( "descricao", descricao );
		if( gestorFinaliza != null ) alteracoes.put( "gestorFinaliza", gestorFinaliza );
		if( prefixo != null ) alteracoes.put( "prefixo", prefixo );
		if( sequencia != null ) alteracoes.put( "sequencia", sequencia );
		if( permiteConvidados != null ) alteracoes.put( "permiteConvidados", permiteConvidados );
		if( alteracoes.length() == 0 ) throw new ArgousFormsApiException( 400, "DADOS_OBRIGATORIOS", "Informe ao menos uma configuração para gravar." );
		if( prefixo != null && !prefixo.isEmpty() && !prefixo.matches( "[A-Z0-9]{2,6}" ) ) throw new ArgousFormsApiException( 400, "PREFIXO_INVALIDO", "Use de 2 a 6 letras maiúsculas ou dígitos no prefixo." );
		if( sequencia != null && !"A".equals( sequencia ) && !"C".equals( sequencia ) ) throw new ArgousFormsApiException( 400, "SEQUENCIA_INVALIDA", "Escolha numeração anual ou contínua." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String idVersao = exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
				Protocolo protocolo = ProtocoloLocalizador.buscaProtocolo( conexao, idProtocolo );
				if( ( prefixo != null && !Objects.equals( prefixo.isEmpty() ? null : prefixo, protocolo.getCdPrefixo() )
					|| sequencia != null && !Objects.equals( sequencia, protocolo.getTpSequencia() ) )
					&& existeSql( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = ? and TP_SITUACAO = 'P'", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "NUMERACAO_BLOQUEADA", "O prefixo e a contagem não podem ser alterados após a primeira publicação." );
				}
				if( prefixo != null && !prefixo.isEmpty() ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS where CD_PREFIXO = ? and ID_PROTOCOLO <> ?" ) ) {
						consulta.setString( 1, prefixo );
						consulta.setObject( 2, idProtocolo );
						try ( ResultSet linhas = consulta.executeQuery() ) {
							if( linhas.next() ) throw new ArgousFormsApiException( 409, "PREFIXO_EM_USO", "Este prefixo já está em uso por outro Protocolo." );
						}
					}
				}
				if( titulo != null ) protocolo.setDsTitulo( titulo );
				if( descricao != null ) protocolo.setDsDescricao( descricao.isEmpty() ? null : descricao );
				if( prefixo != null ) protocolo.setCdPrefixo( prefixo.isEmpty() ? null : prefixo );
				if( sequencia != null ) protocolo.setTpSequencia( sequencia );
				new ProtocoloNegocio( conexao, protocolo ).altera();

				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, UUID.fromString( idVersao ) );
				if( titulo != null ) versao.setDsTitulo( titulo );
				if( descricao != null ) versao.setDsDescricao( descricao.isEmpty() ? null : descricao );
				if( gestorFinaliza != null ) versao.setSnGestorFinaliza( gestorFinaliza );
				if( permiteConvidados != null ) versao.setSnPermiteConvidados( permiteConvidados );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "idProtocolo", idProtocolo.toString() ).put( "alteracoes", alteracoes );
	}

	public JSONObject definirAtivacao( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, boolean ativo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				Protocolo protocolo = ProtocoloLocalizador.buscaProtocolo( conexao, idProtocolo );
				if( protocolo == null || !usuario.idUsuario().equals( protocolo.getIdUsuarioCriador() ) ) {
					throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo não encontrado." );
				}
				if( ativo && !existeSql( conexao, "select 1 from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = ? and TP_SITUACAO = 'P'", idProtocolo ) ) {
					throw new ArgousFormsApiException( 409, "PROTOCOLO_NAO_PUBLICADO", "Publique uma versão antes de ativar o Protocolo." );
				}
				protocolo.setSnAtivo( ativo );
				new ProtocoloNegocio( conexao, protocolo ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "idProtocolo", idProtocolo.toString() ).put( "ativo", ativo );
	}

	private String titulo( String informado ) throws ArgousFormsApiException {

		String titulo = informado == null ? "" : informado.strip();
		if( titulo.isEmpty() || titulo.length() > 255 ) {
			throw new ArgousFormsApiException( 400, "PROTOCOLO_INVALIDO", "Informe um título de Protocolo com até 255 caracteres." );
		}
		return titulo;
	}

	public JSONObject salvarFormulario( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idFormulario, String tituloInformado, String descricaoInformada, JSONArray campos ) throws Exception {

		return salvarFormulario( usuario, idProtocolo, idFormulario, tituloInformado, descricaoInformada, campos, null );
	}

	public JSONObject excluirFormularios( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idFormulario ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				List<UUID> candidatos = new ArrayList<>();
				if( idFormulario != null ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.FORMULARIOS where ID_FORMULARIO = ? and ID_PROTOCOLO_VERSAO = ?" ) ) {
						consulta.setObject( 1, idFormulario );
						consulta.setObject( 2, idVersao );
						try ( ResultSet linha = consulta.executeQuery() ) {
							if( !linha.next() ) throw new ArgousFormsApiException( 404, "FORMULARIO_NAO_ENCONTRADO", "Formulário não encontrado neste rascunho." );
						}
					}
					candidatos.add( idFormulario );
				} else {
					String sql = "select f.ID_FORMULARIO from Processos.FORMULARIOS f where f.ID_PROTOCOLO_VERSAO = ? and not exists (select 1 from Processos.PROTOCOLOS_ETAPAS e where e.ID_FORMULARIO = f.ID_FORMULARIO) order by f.ID_FORMULARIO";
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
						consulta.setObject( 1, idVersao );
						try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) candidatos.add( linhas.getObject( 1, UUID.class ) ); }
					}
				}
				JSONArray excluidos = new JSONArray();
				FormularioExclusaoService exclusao = new FormularioExclusaoService();
				for( UUID id : candidatos ) {
					if( idFormulario != null ) exclusao.exigirExclusao( conexao, id );
					else if( !exclusao.excluirSeOrfao( conexao, id ) ) continue;
					excluidos.put( id.toString() );
				}
				if( excluidos.length() > 0 ) {
					ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
					versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
					new ProtocoloVersaoNegocio( conexao, versao ).altera();
				}
				conexao.commit();
				return new JSONObject().put( "idsFormularios", excluidos ).put( "total", excluidos.length() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject salvarFormulario( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idFormulario, String tituloInformado, String descricaoInformada, JSONArray campos, JSONArray itens ) throws Exception {

		exigirCriador( usuario );
		String titulo = tituloInformado == null ? "" : tituloInformado.strip();
		if( titulo.isEmpty() || titulo.length() > 255 ) throw new ArgousFormsApiException( 400, "FORMULARIO_INVALIDO", "Informe um título de formulário com até 255 caracteres." );
		String descricao = descricaoInformada == null ? "" : descricaoInformada.strip();
		if( campos.length() > Short.MAX_VALUE || itens != null && itens.length() > Short.MAX_VALUE ) throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "O formulário contém itens demais." );
		List<JSONObject> elementos = new ArrayList<>();
		if( itens != null ) {
			JSONArray ordenados = new JSONArray();
			Set<String> codigos = new HashSet<>();
			for( int indice = 0; indice < itens.length(); indice++ ) {
				JSONObject item = itens.getJSONObject( indice );
				String tipo = item.optString( "tipo", "" );
				if( "campo".equals( tipo ) ) {
					String id = item.getString( "idVariavel" );
					if( !codigos.add( id ) ) throw new ArgousFormsApiException( 400, "CAMPOS_DUPLICADOS", "A mesma variável não pode aparecer duas vezes no formulário." );
					JSONObject campo = item.getJSONObject( "campo" );
					campo.put( "idVariavel", id ).put( "ordem", indice + 1 );
					ordenados.put( campo );
				} else if( "S".equals( tipo ) || "T".equals( tipo ) || "D".equals( tipo ) ) {
					String tituloItem = item.optString( "titulo", "" ).strip();
					String conteudo = item.optString( "conteudo", "" ).strip();
					if( tituloItem.length() > 120 || "S".equals( tipo ) && tituloItem.isEmpty() || "T".equals( tipo ) && conteudo.isEmpty() ) throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "Preencha o texto do item visual dentro do limite permitido." );
					elementos.add( new JSONObject().put( "tipo", tipo ).put( "titulo", tituloItem ).put( "conteudo", conteudo )
						.put( "id", item.optString( "id", UUID.randomUUID().toString() ) ).put( "ordem", indice + 1 ) );
				} else if( "C".equals( tipo ) ) {
					String divisao = item.optString( "divisao", "" );
					if( !divisao.matches( "[123]" ) ) throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "Escolha a divisão do container." );
					String idElemento = item.optString( "id", UUID.randomUUID().toString() );
					elementos.add( new JSONObject().put( "tipo", "C" ).put( "divisao", divisao ).put( "id", idElemento ).put( "ordem", indice + 1 ) );
					JSONArray lados = item.optJSONArray( "campos" );
					Set<String> posicoes = new HashSet<>();
					if( lados != null ) for( int ladoIndice = 0; ladoIndice < lados.length(); ladoIndice++ ) {
						JSONObject lado = lados.getJSONObject( ladoIndice );
						String posicao = lado.optString( "lado", "" );
						if( !( "E".equals( posicao ) || "D".equals( posicao ) ) || !posicoes.add( posicao ) ) throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "O container aceita um campo à esquerda e um à direita." );
						String id = lado.getString( "idVariavel" );
						if( !codigos.add( id ) ) throw new ArgousFormsApiException( 400, "CAMPOS_DUPLICADOS", "A mesma variável não pode aparecer duas vezes no formulário." );
						JSONObject campo = lado.getJSONObject( "campo" );
						campo.put( "idVariavel", id ).put( "idElementoPai", idElemento ).put( "lado", posicao );
						ordenados.put( campo );
					}
				} else throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "Tipo de item visual inválido." );
			}
			campos = ordenados;
		}

		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String idVersao = exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
				Formulario formulario;
				if( idFormulario == null ) {
					formulario = new Formulario();
					formulario.setIdProtocoloVersao( UUID.fromString( idVersao ) );
					formulario.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
				} else {
					formulario = FormularioLocalizador.buscaFormulario( conexao, idFormulario );
					if( formulario == null || !UUID.fromString( idVersao ).equals( formulario.getIdProtocoloVersao() ) ) {
						throw new ArgousFormsApiException( 404, "FORMULARIO_NAO_ENCONTRADO", "Formulário não encontrado neste rascunho." );
					}
				}
				String descricaoGravada = descricao.isEmpty() ? null : descricao;
				boolean formularioAlterado = idFormulario == null || !Objects.equals( formulario.getDsTitulo(), titulo )
					|| !Objects.equals( formulario.getDsDescricao(), descricaoGravada );
				formulario.setDsTitulo( titulo );
				formulario.setDsDescricao( descricaoGravada );
				if( idFormulario == null ) new FormularioNegocio( conexao, formulario ).insere();
				else if( formularioAlterado ) new FormularioNegocio( conexao, formulario ).altera();

				Map<UUID, UUID> idsCriados = new HashMap<>();
				if( itens != null ) {
					soltarCamposDeContainer( conexao, formulario.getIdFormulario(), campos );
					idsCriados = gravarElementosFormulario( conexao, formulario.getIdFormulario(), elementos );
					for( int indice = 0; indice < campos.length(); indice++ ) {
						JSONObject campo = campos.getJSONObject( indice );
						if( !campo.has( "idElementoPai" ) ) continue;
						UUID idTemporario = UUID.fromString( campo.getString( "idElementoPai" ) );
						if( idsCriados.containsKey( idTemporario ) ) campo.put( "idElementoPai", idsCriados.get( idTemporario ).toString() );
					}
				}
				Set<UUID> ids = new HashSet<>();
				for( int indice = 0; indice < campos.length(); indice++ ) {
					JSONObject campo = campos.getJSONObject( indice );
					UUID idVariavel = UUID.fromString( campo.getString( "idVariavel" ) );
					if( !ids.add( idVariavel ) ) throw new ArgousFormsApiException( 400, "CAMPOS_DUPLICADOS", "A mesma variável não pode aparecer duas vezes no formulário." );
					if( !variavelDaVersao( conexao, idVersao, idVariavel ) ) {
						throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "A variável não pertence ao rascunho deste Protocolo." );
					}
					String acesso = campo.optString( "acesso", "E" );
					String apresentacao = campo.optString( "apresentacao", "1" );
					if( !( "L".equals( acesso ) || "E".equals( acesso ) ) || !apresentacao.matches( "[1-6]" ) ) {
						throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Acesso ou apresentação inválidos em um campo." );
					}
					FormularioVariavel vinculo = FormularioVariavelLocalizador.buscaFormularioVariavel( conexao, formulario.getIdFormulario(), idVariavel );
					boolean novoVinculo = vinculo == null;
					if( vinculo == null ) {
						vinculo = new FormularioVariavel();
						vinculo.setIdFormulario( formulario.getIdFormulario() );
						vinculo.setIdVariavel( idVariavel );
					}
					if( "L".equals( acesso ) && campo.optBoolean( "obrigatorio", false ) ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Campo só para exibição não pode ser obrigatório." );
					String nomeAlternativo = campo.optString( "nomeAlternativo", "" ).strip();
					String textoAjuda = campo.optString( "textoAjuda", "" ).strip();
					if( nomeAlternativo.length() > 255 ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "O rótulo do campo deve ter até 255 caracteres." );
					Integer novaOrdem = campo.has( "idElementoPai" ) ? null : campo.optInt( "ordem", indice + 1 );
					UUID novoPai = campo.has( "idElementoPai" ) ? UUID.fromString( campo.getString( "idElementoPai" ) ) : null;
					String novoLado = novoPai == null ? null : campo.getString( "lado" );
					String novoNome = nomeAlternativo.isEmpty() ? null : nomeAlternativo;
					String novaAjuda = textoAjuda.isEmpty() ? null : textoAjuda;
					String foco = itens == null ? vinculo.getTxScriptOnFocus() : textoOpcional( campo.optString( "scriptAoEntrar", "" ) );
					String mudanca = itens == null ? vinculo.getTxScriptOnChange() : textoOpcional( campo.optString( "scriptAoMudar", "" ) );
					String saida = itens == null ? vinculo.getTxScriptOnBlur() : textoOpcional( campo.optString( "scriptAoSair", "" ) );
					String condicao = vinculo.getJsCondicao();
					if( campo.has( "condicao" ) ) {
						if( campo.isNull( "condicao" ) ) condicao = null;
						else if( campo.optJSONObject( "condicao" ) != null ) condicao = campo.getJSONObject( "condicao" ).toString();
						else throw new ArgousFormsApiException( 400, "CONDICAO_INVALIDA", "A condição do campo deve ser um objeto ou nula." );
					}
					if( condicao != null ) {
						try ( PreparedStatement verificacao = conexao.getConnection().prepareStatement( "select Processos.erro_condicao_campo(?, ?, ?::jsonb)" ) ) {
							verificacao.setObject( 1, formulario.getIdFormulario() );
							verificacao.setObject( 2, idVariavel );
							verificacao.setString( 3, condicao );
							try ( ResultSet resultado = verificacao.executeQuery() ) {
								resultado.next();
								if( resultado.getString( 1 ) != null ) throw new ArgousFormsApiException( 400, "CONDICAO_INVALIDA", resultado.getString( 1 ) );
							}
						}
					}
					boolean campoAlterado = novoVinculo || !Objects.equals( vinculo.getTpAcesso(), acesso )
						|| !Objects.equals( vinculo.getTpApresentacao(), apresentacao ) || !Objects.equals( vinculo.isSnObrigatoria(), campo.optBoolean( "obrigatorio", false ) )
						|| !Objects.equals( vinculo.getDsNomeAlternativo(), novoNome ) || !Objects.equals( vinculo.getDsTextoAjuda(), novaAjuda )
						|| !Objects.equals( vinculo.getNrOrdem(), novaOrdem ) || !Objects.equals( vinculo.getIdElementoPai(), novoPai )
						|| !Objects.equals( vinculo.getTpLado(), novoLado ) || !Objects.equals( vinculo.getTxScriptOnFocus(), foco )
						|| !Objects.equals( vinculo.getTxScriptOnChange(), mudanca ) || !Objects.equals( vinculo.getTxScriptOnBlur(), saida )
						|| !Objects.equals( vinculo.getJsCondicao(), condicao );
					vinculo.setTpAcesso( acesso );
					vinculo.setTpApresentacao( apresentacao );
					vinculo.setSnObrigatoria( campo.optBoolean( "obrigatorio", false ) );
					vinculo.setDsNomeAlternativo( novoNome );
					vinculo.setDsTextoAjuda( novaAjuda );
					vinculo.setNrOrdem( novaOrdem );
					vinculo.setIdElementoPai( novoPai );
					vinculo.setTpLado( novoLado );
					vinculo.setJsCondicao( condicao );
					if( itens != null ) {
						vinculo.setTxScriptOnFocus( foco );
						vinculo.setTxScriptOnChange( mudanca );
						vinculo.setTxScriptOnBlur( saida );
					}
					if( novoVinculo ) new FormularioVariavelNegocio( conexao, vinculo ).insere();
					else if( campoAlterado ) new FormularioVariavelNegocio( conexao, vinculo ).altera();
				}
				if( itens == null ) reposicionarElementosFormulario( conexao, formulario.getIdFormulario(), campos.length() );
				try ( Query query = new Query( conexao ) ) {
					query.setSQL( "select * from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = :formulario" );
					query.setParameter( "formulario", formulario.getIdFormulario().toString() );
					query.executeQuery();
					if( !query.isEmpty() ) {
						do {
							UUID idVariavel = UUID.fromString( query.getString( "ID_VARIAVEL" ) );
							if( ids.contains( idVariavel ) ) continue;
							FormularioVariavel antigo = new FormularioVariavel();
							FormularioVariavelLocalizador.buscaCampos( antigo, query );
							new FormularioVariavelNegocio( conexao, antigo ).exclui();
						} while ( query.next() );
					}
				}
				if( itens != null ) {
					removerElementosNaoEnviados( conexao, formulario.getIdFormulario(), elementos );
					conferirElementosFormulario( conexao, formulario.getIdFormulario(), elementos.size() );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, UUID.fromString( idVersao ) );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
				JSONObject idsElementos = new JSONObject();
				for( Map.Entry<UUID, UUID> entrada : idsCriados.entrySet() ) idsElementos.put( entrada.getKey().toString(), entrada.getValue().toString() );
				JSONArray itensVisuais = new JSONArray();
				for( JSONObject item : elementos ) itensVisuais.put( new JSONObject().put( "id", item.getString( "id" ) ).put( "ordem", item.getInt( "ordem" ) ) );
				return new JSONObject().put( "idFormulario", formulario.getIdFormulario().toString() )
					.put( "idsElementos", idsElementos ).put( "itensVisuais", itensVisuais );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void soltarCamposDeContainer( Conexao conexao, UUID idFormulario, JSONArray campos ) throws Exception {

		Map<UUID, JSONObject> desejados = new HashMap<>();
		for( int indice = 0; indice < campos.length(); indice++ ) {
			JSONObject campo = campos.getJSONObject( indice );
			desejados.put( UUID.fromString( campo.getString( "idVariavel" ) ), campo );
		}
		Set<Integer> ordens = new HashSet<>();
		List<UUID> vinculados = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_VARIAVEL, NR_ORDEM, ID_ELEMENTO_PAI, TP_LADO from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idVariavel = linhas.getObject( 1, UUID.class );
					int ordem = linhas.getInt( 2 );
					if( !linhas.wasNull() ) ordens.add( ordem );
					UUID idElemento = linhas.getObject( 3, UUID.class );
					if( idElemento == null ) continue;
					JSONObject desejado = desejados.get( idVariavel );
					if( desejado != null && idElemento.toString().equals( desejado.optString( "idElementoPai" ) )
						&& linhas.getString( 4 ).equals( desejado.optString( "lado" ) ) ) continue;
					vinculados.add( idVariavel );
				}
			}
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select NR_ORDEM from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) ordens.add( linhas.getInt( 1 ) ); }
		}
		int temporaria = Short.MAX_VALUE;
		for( UUID idVariavel : vinculados ) {
			while( ordens.contains( temporaria ) ) temporaria--;
			if( temporaria < 1 ) throw new ArgousFormsApiException( 400, "FORMULARIO_INVALIDO", "O formulário excedeu o limite de posições." );
			FormularioVariavel campo = FormularioVariavelLocalizador.buscaFormularioVariavel( conexao, idFormulario, idVariavel );
			campo.setIdElementoPai( null );
			campo.setTpLado( null );
			campo.setNrOrdem( temporaria );
			new FormularioVariavelNegocio( conexao, campo ).altera();
			ordens.add( temporaria-- );
		}
	}

	private Map<UUID, UUID> gravarElementosFormulario( Conexao conexao, UUID idFormulario, List<JSONObject> itens ) throws Exception {

		Set<UUID> ids = new HashSet<>();
		Map<UUID, UUID> criados = new HashMap<>();
		for( JSONObject item : itens ) {
			UUID id = UUID.fromString( item.getString( "id" ) );
			if( !ids.add( id ) ) throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "O mesmo item visual aparece duas vezes." );
			FormularioElemento elemento = FormularioElementoLocalizador.buscaFormularioElemento( conexao, id );
			if( elemento != null && !idFormulario.equals( elemento.getIdFormulario() ) ) throw new ArgousFormsApiException( 400, "ELEMENTO_INVALIDO", "O item visual pertence a outro formulário." );
			boolean novo = elemento == null;
			if( novo ) elemento = new FormularioElemento();
			String tipo = item.getString( "tipo" );
			String titulo = "S".equals( tipo ) ? item.getString( "titulo" ) : null;
			String conteudo = "T".equals( tipo ) ? item.getString( "conteudo" ) : null;
			String divisao = "C".equals( tipo ) ? item.getString( "divisao" ) : null;
			int ordem = item.getInt( "ordem" );
			if( !novo && Objects.equals( elemento.getTpElemento(), tipo ) && Objects.equals( elemento.getNrOrdem(), ordem )
				&& Objects.equals( elemento.getDsTitulo(), titulo ) && Objects.equals( elemento.getTxConteudo(), conteudo )
				&& Objects.equals( elemento.getTpDivisao(), divisao ) ) continue;
			if( !novo ) elemento.setIdElemento( id );
			elemento.setIdFormulario( idFormulario );
			elemento.setTpElemento( tipo );
			elemento.setNrOrdem( ordem );
			elemento.setDsTitulo( titulo );
			elemento.setTxConteudo( conteudo );
			elemento.setTpDivisao( divisao );
			if( novo ) {
				new FormularioElementoNegocio( conexao, elemento ).insere();
				if( elemento.getIdElemento() == null ) throw new ArgousFormsApiException( 500, "ELEMENTO_NAO_GRAVADO", "O item visual não recebeu identificador após a inclusão." );
				criados.put( id, elemento.getIdElemento() );
				item.put( "id", elemento.getIdElemento().toString() );
			} else new FormularioElementoNegocio( conexao, elemento ).altera();
		}
		return criados;
	}

	private void removerElementosNaoEnviados( Conexao conexao, UUID idFormulario, List<JSONObject> enviados ) throws Exception {

		Set<UUID> ids = new HashSet<>();
		for( JSONObject item : enviados ) ids.add( UUID.fromString( item.getString( "id" ) ) );
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				List<UUID> removidos = new ArrayList<>();
				while( linhas.next() ) {
					UUID id = linhas.getObject( 1, UUID.class );
					if( !ids.contains( id ) ) removidos.add( id );
				}
				for( UUID id : removidos ) new FormularioElementoNegocio( conexao, FormularioElementoLocalizador.buscaFormularioElemento( conexao, id ) ).exclui();
			}
		}
	}

	private void conferirElementosFormulario( Conexao conexao, UUID idFormulario, int esperados ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select count(*) from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() || linha.getInt( 1 ) != esperados ) {
					throw new ArgousFormsApiException( 500, "ELEMENTOS_NAO_GRAVADOS", "Os itens visuais do formulário não foram gravados. Nenhuma alteração foi confirmada." );
				}
			}
		}
	}

	private void removerElementosFormulario( Conexao conexao, UUID idFormulario ) throws Exception {

		List<FormularioElemento> elementos = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TX_CONTEUDO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while ( linhas.next() ) {
					FormularioElemento elemento = new FormularioElemento();
					elemento.setIdElemento( linhas.getObject( 1, UUID.class ) );
					elemento.setIdFormulario( idFormulario );
					elemento.setTpElemento( linhas.getString( 2 ) );
					elemento.setNrOrdem( linhas.getInt( 3 ) );
					elemento.setDsTitulo( linhas.getString( 4 ) );
					elemento.setTxConteudo( linhas.getString( 5 ) );
					elementos.add( elemento );
				}
			}
		}
		for( FormularioElemento elemento : elementos ) new FormularioElementoNegocio( conexao, elemento ).exclui();
	}

	private void reposicionarElementosFormulario( Conexao conexao, UUID idFormulario, int primeiraOrdem ) throws Exception {

		List<FormularioElemento> elementos = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TX_CONTEUDO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ? order by NR_ORDEM" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while ( linhas.next() ) {
					FormularioElemento elemento = new FormularioElemento();
					elemento.setIdElemento( linhas.getObject( 1, UUID.class ) );
					elemento.setIdFormulario( idFormulario );
					elemento.setTpElemento( linhas.getString( 2 ) );
					elemento.setNrOrdem( linhas.getInt( 3 ) );
					elemento.setDsTitulo( linhas.getString( 4 ) );
					elemento.setTxConteudo( linhas.getString( 5 ) );
					elementos.add( elemento );
				}
			}
		}
		for( FormularioElemento elemento : elementos ) {
			elemento.setNrOrdem( ++primeiraOrdem );
			new FormularioElementoNegocio( conexao, elemento ).altera();
		}
	}

	private String textoOpcional( String texto ) {

		String valor = texto == null ? "" : texto.strip();
		return valor.isEmpty() ? null : valor;
	}

	String exigirRascunho( Conexao conexao, UUID idUsuario, UUID idProtocolo ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select v.ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES v "
				+ "join Processos.PROTOCOLOS p on p.ID_PROTOCOLO = v.ID_PROTOCOLO "
				+ "where p.ID_PROTOCOLO = :protocolo and p.ID_USUARIO_CRIADOR = :usuario and v.NR_VERSAO = -1 and v.ID_USUARIO_RESPONSAVEL = :usuario" );
			query.setParameter( "protocolo", idProtocolo.toString() );
			query.setParameter( "usuario", idUsuario.toString() );
			query.executeQuery();
			if( query.isEmpty() ) throw new ArgousFormsApiException( 404, "RASCUNHO_NAO_ENCONTRADO", "Rascunho não encontrado ou indisponível para edição." );
			return query.getString( "ID_PROTOCOLO_VERSAO" );
		}
	}

	private boolean variavelDaVersao( Conexao conexao, String idVersao, UUID idVariavel ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select ID_VARIAVEL from Processos.PROTOCOLO_VERSAO_VARIAVEIS where ID_PROTOCOLO_VERSAO = :versao and ID_VARIAVEL = :variavel" );
			query.setParameter( "versao", idVersao );
			query.setParameter( "variavel", idVariavel.toString() );
			query.executeQuery();
			return !query.isEmpty();
		}
	}

	private boolean variavelInstituicaoAtiva( Conexao conexao, int idAtributo ) throws Exception {

		String sql = "select ID_ATRIBUTO from Cadastro.VARIAVEIS_INSTITUICAO where ID_ATRIBUTO = ? and TP_ATRIBUTO = 'V' and DT_INVALIDACAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setInt( 1, idAtributo );
			try ( ResultSet resultado = consulta.executeQuery() ) { return resultado.next(); }
		}
	}

	public JSONObject listar( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) ) exigirCriador( usuario );
		JSONArray protocolos = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao(); Query query = new Query( conexao ) ) {
			query.setSQL( "select p.ID_PROTOCOLO, p.ID_USUARIO_CRIADOR, p.DS_TITULO, p.DS_DESCRICAO, p.DT_INCLUSAO, p.SN_ATIVO, "
				+ "v.ID_PROTOCOLO_VERSAO, v.DT_ALTERACAO, "
				+ "(select max(NR_VERSAO) from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = p.ID_PROTOCOLO and NR_VERSAO > 0) as NR_PUBLICADA "
				+ "from Processos.PROTOCOLOS p left join Processos.PROTOCOLO_VERSOES v "
				+ "on v.ID_PROTOCOLO = p.ID_PROTOCOLO and v.NR_VERSAO = -1 "
				+ ( usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) ? "where 1 = 1 " : "where p.ID_USUARIO_CRIADOR = :usuario " )
				+ "order by coalesce(v.DT_ALTERACAO, p.DT_INCLUSAO) desc" );
			if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) ) query.setParameter( "usuario", usuario.idUsuario().toString() );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					JSONObject protocolo = new JSONObject();
					protocolo.put( "id", query.getString( "ID_PROTOCOLO" ) );
					protocolo.put( "proprio", query.getString( "ID_USUARIO_CRIADOR" ) != null && usuario.idUsuario().toString().equals( query.getString( "ID_USUARIO_CRIADOR" ) ) );
					protocolo.put( "titulo", query.getString( "DS_TITULO" ) );
					protocolo.put( "descricao", query.getString( "DS_DESCRICAO" ) == null ? "" : query.getString( "DS_DESCRICAO" ) );
					protocolo.put( "criadoEm", query.getString( "DT_INCLUSAO" ) );
					protocolo.put( "atualizadoEm", query.getString( "DT_ALTERACAO" ) == null ? query.getString( "DT_INCLUSAO" ) : query.getString( "DT_ALTERACAO" ) );
					protocolo.put( "ativo", query.getBoolean( "SN_ATIVO" ) );
					String versao = query.getString( "NR_PUBLICADA" );
					protocolo.put( "versaoPublicada", versao == null ? 0 : Integer.parseInt( versao ) );
					protocolo.put( "temRascunho", query.getString( "ID_PROTOCOLO_VERSAO" ) != null );
					protocolos.put( protocolo );
				} while ( query.next() );
			}
		}
		return new JSONObject().put( "protocolos", protocolos );
	}

	public JSONObject consultar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		long inicio = System.nanoTime();
		exigirCriador( usuario );
		JSONObject protocolo = null;
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			try ( Query query = new Query( conexao ) ) {
				query.setSQL( "select p.ID_PROTOCOLO, p.DS_TITULO, p.DS_DESCRICAO, p.CD_PREFIXO, p.TP_SEQUENCIA, p.DT_INCLUSAO, p.SN_ATIVO, p.ID_PASTA, d.DS_NOME as PASTA_NOME, "
					+ "v.ID_PROTOCOLO_VERSAO, v.ID_USUARIO_RESPONSAVEL, v.DT_ALTERACAO, v.SN_GESTOR_FINALIZA, v.SN_PERMITE_CONVIDADOS, "
					+ "(select max(NR_VERSAO) from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = p.ID_PROTOCOLO and NR_VERSAO > 0) as NR_PUBLICADA "
					+ "from Processos.PROTOCOLOS p left join Docs.PASTAS d on d.ID_PASTA = p.ID_PASTA left join Processos.PROTOCOLO_VERSOES v "
					+ "on v.ID_PROTOCOLO = p.ID_PROTOCOLO and v.NR_VERSAO = -1 "
					+ "where p.ID_PROTOCOLO = :protocolo and p.ID_USUARIO_CRIADOR = :usuario" );
				query.setParameter( "protocolo", idProtocolo.toString() );
				query.setParameter( "usuario", usuario.idUsuario().toString() );
				query.executeQuery();
				if( query.isEmpty() ) throw new ArgousFormsApiException( 404, "PROTOCOLO_NAO_ENCONTRADO", "Protocolo não encontrado." );
				protocolo = new JSONObject().put( "id", query.getString( "ID_PROTOCOLO" ) )
					.put( "prefixo", query.getString( "CD_PREFIXO" ) == null ? "" : query.getString( "CD_PREFIXO" ) )
					.put( "sequencia", query.getString( "TP_SEQUENCIA" ) )
					.put( "titulo", query.getString( "DS_TITULO" ) )
					.put( "descricao", query.getString( "DS_DESCRICAO" ) == null ? "" : query.getString( "DS_DESCRICAO" ) )
					.put( "criadoEm", query.getString( "DT_INCLUSAO" ) )
					.put( "atualizadoEm", query.getString( "DT_ALTERACAO" ) == null ? query.getString( "DT_INCLUSAO" ) : query.getString( "DT_ALTERACAO" ) )
					.put( "ativo", query.getBoolean( "SN_ATIVO" ) );
				String publicada = query.getString( "NR_PUBLICADA" );
				protocolo.put( "versaoPublicada", publicada == null ? 0 : Integer.parseInt( publicada ) );
				protocolo.put( "numeracaoBloqueada", publicada != null );
				String idVersao = query.getString( "ID_PROTOCOLO_VERSAO" );
				if( idVersao != null ) {
					JSONObject rascunho = new JSONObject().put( "id", idVersao ).put( "idUsuarioResponsavel", query.getString( "ID_USUARIO_RESPONSAVEL" ) )
						.put( "gestorFinaliza", query.getBoolean( "SN_GESTOR_FINALIZA" ) )
						.put( "permiteConvidados", query.getBoolean( "SN_PERMITE_CONVIDADOS" ) )
						.put( "numero", -1 ).put( "variaveis", new JSONArray() ).put( "formularios", new JSONArray() )
						.put( "etapas", new JSONArray() ).put( "documentos", new JSONArray() );
					String idPasta = query.getString( "ID_PASTA" );
					rascunho.put( "pasta", idPasta == null ? JSONObject.NULL : idPasta );
					rascunho.put( "pastaNome", query.getString( "PASTA_NOME" ) == null ? JSONObject.NULL : query.getString( "PASTA_NOME" ) );
					protocolo.put( "rascunho", rascunho );
				}
			}
			long cabecalho = System.nanoTime();
			if( !protocolo.has( "rascunho" ) ) return protocolo;
			JSONObject rascunho = protocolo.getJSONObject( "rascunho" );
			if( !rascunho.isNull( "pasta" ) ) rascunho.put( "pastaCaminho", caminhoPasta( conexao, rascunho.getString( "pasta" ) ) );
			long pasta = System.nanoTime();
			carregarVariaveis( conexao, rascunho );
			long variaveis = System.nanoTime();
			carregarFormularios( conexao, rascunho );
			long formularios = System.nanoTime();
			carregarModelosPdf( conexao, rascunho );
			long modelos = System.nanoTime();
			carregarGestoresElegiveis( conexao, rascunho );
			LOG.info( "CONSULTAR_PROTOCOLO: cabecalho=" + ( cabecalho - inicio ) / 1_000_000
				+ " ms, pasta=" + ( pasta - cabecalho ) / 1_000_000
				+ " ms, variaveis=" + ( variaveis - pasta ) / 1_000_000
				+ " ms, formularios=" + ( formularios - variaveis ) / 1_000_000
				+ " ms, modelos=" + ( modelos - formularios ) / 1_000_000
				+ " ms, gestores=" + ( System.nanoTime() - modelos ) / 1_000_000
				+ " ms, quantidades=" + rascunho.getJSONArray( "variaveis" ).length() + "/"
				+ rascunho.getJSONArray( "formularios" ).length() + "/" + rascunho.getJSONArray( "documentos" ).length() );
		}
		return protocolo;
	}

	private void carregarGestoresElegiveis( Conexao conexao, JSONObject rascunho ) throws Exception {

		JSONArray gestores = new JSONArray();
		String sql = "select ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG_GRUPO, CD_TAG_USUARIO, CD_TAG_VINCULO from Processos.PROTOCOLO_GESTORES_ELEGIVEIS where ID_PROTOCOLO_VERSAO = ? order by ID_GESTOR_ELEGIVEL";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( rascunho.getString( "id" ) ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) gestores.put( new JSONObject()
					.put( "idUsuarioSistema", linhas.getString( "ID_USUARIO_SISTEMA" ) == null ? "" : linhas.getString( "ID_USUARIO_SISTEMA" ) )
					.put( "idGrupo", linhas.getString( "ID_GRUPO" ) == null ? "" : linhas.getString( "ID_GRUPO" ) )
					.put( "cdTagGrupo", linhas.getString( "CD_TAG_GRUPO" ) == null ? "" : linhas.getString( "CD_TAG_GRUPO" ) )
					.put( "cdTagUsuario", linhas.getString( "CD_TAG_USUARIO" ) == null ? "" : linhas.getString( "CD_TAG_USUARIO" ) )
					.put( "cdTagVinculo", linhas.getString( "CD_TAG_VINCULO" ) == null ? "" : linhas.getString( "CD_TAG_VINCULO" ) ) );
			}
		}
		rascunho.put( "gestoresElegiveis", gestores );
	}

	public JSONObject consultarPublicado( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, int numeroVersao ) throws Exception {

		if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) ) exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			JSONObject protocolo = new JSONObject();
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select p.ID_USUARIO_CRIADOR, p.ID_PASTA, v.ID_PROTOCOLO_VERSAO, v.NR_VERSAO, v.DS_TITULO, v.DS_DESCRICAO, v.DT_PUBLICACAO, v.SN_GESTOR_FINALIZA, v.SN_PERMITE_CONVIDADOS from Processos.PROTOCOLOS p join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO = p.ID_PROTOCOLO where p.ID_PROTOCOLO = ? and v.NR_VERSAO = ? and v.TP_SITUACAO = 'P'" ) ) {
				consulta.setObject( 1, idProtocolo );
				consulta.setInt( 2, numeroVersao );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) throw new ArgousFormsApiException( 404, "VERSAO_NAO_ENCONTRADA", "Versão publicada não encontrada." );
					if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) && !usuario.idUsuario().toString().equals( linha.getString( "ID_USUARIO_CRIADOR" ) ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode consultar este Protocolo." );
					protocolo.put( "id", idProtocolo.toString() ).put( "idVersao", linha.getString( "ID_PROTOCOLO_VERSAO" ) ).put( "numero", linha.getInt( "NR_VERSAO" ) )
						.put( "gestorFinaliza", linha.getBoolean( "SN_GESTOR_FINALIZA" ) )
						.put( "permiteConvidados", linha.getBoolean( "SN_PERMITE_CONVIDADOS" ) )
						.put( "titulo", linha.getString( "DS_TITULO" ) ).put( "descricao", linha.getString( "DS_DESCRICAO" ) == null ? "" : linha.getString( "DS_DESCRICAO" ) )
						.put( "publicadoEm", linha.getString( "DT_PUBLICACAO" ) ).put( "pasta", linha.getString( "ID_PASTA" ) == null ? JSONObject.NULL : linha.getString( "ID_PASTA" ) )
						.put( "variaveis", new JSONArray() ).put( "formularios", new JSONArray() ).put( "documentos", new JSONArray() );
				}
			}
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select NR_VERSAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO = ? and NR_VERSAO > 0 and TP_SITUACAO = 'P' order by NR_VERSAO desc" ) ) {
				consulta.setObject( 1, idProtocolo );
				JSONArray versoes = new JSONArray();
				try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) versoes.put( linhas.getInt( 1 ) ); }
				protocolo.put( "versoes", versoes );
			}
			carregarVariaveis( conexao, new JSONObject().put( "id", protocolo.getString( "idVersao" ) ).put( "variaveis", protocolo.getJSONArray( "variaveis" ) ) );
			carregarFormularios( conexao, new JSONObject().put( "id", protocolo.getString( "idVersao" ) ).put( "formularios", protocolo.getJSONArray( "formularios" ) ) );
			carregarModelosPdf( conexao, new JSONObject().put( "id", protocolo.getString( "idVersao" ) ).put( "documentos", protocolo.getJSONArray( "documentos" ) ) );
			JSONArray recursos = new JSONArray();
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_RECURSO, ID_ARQUIVO_VERSAO from Processos.PROTOCOLO_RECURSOS where ID_PROTOCOLO = ? order by CD_RECURSO" ) ) {
				consulta.setObject( 1, idProtocolo );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) recursos.put( new JSONObject().put( "codigo", linhas.getString( 1 ) ).put( "idArquivoVersao", linhas.getString( 2 ) ) );
				}
			}
			protocolo.put( "recursosAtuais", recursos );
			return protocolo;
		}
	}

	private void carregarModelosPdf( Conexao conexao, JSONObject rascunho ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select d.ID_PROTOCOLO_DOCUMENTO, d.CD_DOCUMENTO, d.DS_TITULO, d.DS_OBSERVACOES, " +
				"v.ID_PROTOCOLO_DOCUMENTO_VERSAO, v.NR_VERSAO, v.NR_DIAS_VENCIMENTO, pdf.ID_ARQUIVO_MODELO_PDF, " +
				"a.ID_ARQUIVO, a.DS_NOME_ARQUIVO " +
				"from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x " +
				"join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = x.ID_PROTOCOLO_DOCUMENTO " +
				"join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
				"join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
				"join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = pdf.ID_ARQUIVO_MODELO_PDF " +
				"join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO " +
				"where x.ID_PROTOCOLO_VERSAO = :versao order by d.DS_TITULO" );
			query.setParameter( "versao", rascunho.getString( "id" ) );
			query.executeQuery();
			if( !query.isEmpty() ) do {
				rascunho.getJSONArray( "documentos" ).put( new JSONObject()
					.put( "id", query.getString( "ID_PROTOCOLO_DOCUMENTO" ) )
					.put( "tipo", "P" )
					.put( "codigo", query.getString( "CD_DOCUMENTO" ) )
					.put( "titulo", query.getString( "DS_TITULO" ) )
					.put( "observacoes", query.getString( "DS_OBSERVACOES" ) == null ? "" : query.getString( "DS_OBSERVACOES" ) )
					.put( "idVersao", query.getString( "ID_PROTOCOLO_DOCUMENTO_VERSAO" ) )
					.put( "versao", query.getInt( "NR_VERSAO" ) )
					.put( "diasVencimento", query.getString( "NR_DIAS_VENCIMENTO" ) == null ? JSONObject.NULL : query.getInt( "NR_DIAS_VENCIMENTO" ) )
					.put( "idArquivoVersao", query.getString( "ID_ARQUIVO_MODELO_PDF" ) )
					.put( "idArquivo", query.getString( "ID_ARQUIVO" ) )
					.put( "arquivoNome", query.getString( "DS_NOME_ARQUIVO" ) )
					.put( "campos", carregarCamposPdf( conexao, UUID.fromString( query.getString( "ID_PROTOCOLO_DOCUMENTO_VERSAO" ) ) ) ) );
			} while ( query.next() );
		}
		carregarModelosHtml( conexao, rascunho );
		carregarModelosWord( conexao, rascunho );
	}

	private void carregarModelosWord( Conexao conexao, JSONObject rascunho ) throws Exception {

		String sql = "select d.ID_PROTOCOLO_DOCUMENTO, d.CD_DOCUMENTO, d.DS_TITULO, d.DS_OBSERVACOES, v.ID_PROTOCOLO_DOCUMENTO_VERSAO, v.NR_VERSAO, v.NR_DIAS_VENCIMENTO, word.ID_ARQUIVO_MODELO_DOCX, a.ID_ARQUIVO, a.DS_NOME_ARQUIVO " +
			"from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = x.ID_PROTOCOLO_DOCUMENTO join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = word.ID_ARQUIVO_MODELO_DOCX join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO where x.ID_PROTOCOLO_VERSAO = ? order by d.DS_TITULO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( rascunho.getString( "id" ) ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idVersao = linhas.getObject( "ID_PROTOCOLO_DOCUMENTO_VERSAO", UUID.class );
					rascunho.getJSONArray( "documentos" ).put( new JSONObject().put( "id", linhas.getString( "ID_PROTOCOLO_DOCUMENTO" ) )
						.put( "tipo", "W" ).put( "codigo", linhas.getString( "CD_DOCUMENTO" ) ).put( "titulo", linhas.getString( "DS_TITULO" ) )
						.put( "observacoes", linhas.getString( "DS_OBSERVACOES" ) == null ? "" : linhas.getString( "DS_OBSERVACOES" ) )
						.put( "idVersao", idVersao.toString() ).put( "versao", linhas.getInt( "NR_VERSAO" ) )
						.put( "diasVencimento", linhas.getObject( "NR_DIAS_VENCIMENTO" ) == null ? JSONObject.NULL : linhas.getInt( "NR_DIAS_VENCIMENTO" ) )
						.put( "idArquivoVersao", linhas.getString( "ID_ARQUIVO_MODELO_DOCX" ) ).put( "idArquivo", linhas.getString( "ID_ARQUIVO" ) )
						.put( "arquivoNome", linhas.getString( "DS_NOME_ARQUIVO" ) ).put( "campos", carregarMarcasWord( conexao, idVersao ) ) );
				}
			}
		}
	}

	private JSONArray carregarMarcasWord( Conexao conexao, UUID idVersao ) throws Exception {

		JSONArray campos = new JSONArray();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_DOCX_CAMPO, DS_MARCA, TP_MARCA, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by ID_DOCX_CAMPO" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) campos.put( new JSONObject().put( "id", linhas.getString( "ID_DOCX_CAMPO" ) ).put( "marca", linhas.getString( "DS_MARCA" ) )
					.put( "tipo", linhas.getString( "TP_MARCA" ) ).put( "idVariavel", linhas.getString( "ID_VARIAVEL" ) == null ? JSONObject.NULL : linhas.getString( "ID_VARIAVEL" ) )
					.put( "idAtributo", linhas.getObject( "ID_ATRIBUTO" ) == null ? JSONObject.NULL : linhas.getInt( "ID_ATRIBUTO" ) ) );
			}
		}
		return campos;
	}

	private void carregarModelosHtml( Conexao conexao, JSONObject rascunho ) throws Exception {

		String sql = "select d.ID_PROTOCOLO_DOCUMENTO, d.CD_DOCUMENTO, d.DS_TITULO, d.DS_OBSERVACOES, " +
			"v.ID_PROTOCOLO_DOCUMENTO_VERSAO, v.NR_VERSAO, v.NR_DIAS_VENCIMENTO " +
			"from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x " +
			"join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = x.ID_PROTOCOLO_DOCUMENTO " +
			"join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
			"join Processos.PROTOCOLO_DOCUMENTO_HTML html on html.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
			"where x.ID_PROTOCOLO_VERSAO = ? order by d.DS_TITULO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( rascunho.getString( "id" ) ) );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) {
					UUID idVersao = resultado.getObject( "ID_PROTOCOLO_DOCUMENTO_VERSAO", UUID.class );
					rascunho.getJSONArray( "documentos" ).put( new JSONObject()
						.put( "id", resultado.getString( "ID_PROTOCOLO_DOCUMENTO" ) )
						.put( "codigo", resultado.getString( "CD_DOCUMENTO" ) )
						.put( "titulo", resultado.getString( "DS_TITULO" ) )
						.put( "observacoes", resultado.getString( "DS_OBSERVACOES" ) == null ? "" : resultado.getString( "DS_OBSERVACOES" ) )
						.put( "idVersao", idVersao.toString() ).put( "versao", resultado.getInt( "NR_VERSAO" ) )
						.put( "diasVencimento", resultado.getObject( "NR_DIAS_VENCIMENTO" ) == null ? JSONObject.NULL : resultado.getInt( "NR_DIAS_VENCIMENTO" ) )
						.put( "tipoModelo", "H" ).put( "estilos", carregarEstilosHtml( conexao, idVersao ) )
						.put( "partes", carregarPartesHtml( conexao, idVersao ) ) );
				}
			}
		}
	}

	private JSONArray carregarEstilosHtml( Conexao conexao, UUID idVersao ) throws Exception {

		JSONArray estilos = new JSONArray();
		String sql = "select ID_DOCUMENTO_CSS, DS_NOME_ARQUIVO, NR_ORDEM, DS_CONTEUDO from Processos.PROTOCOLO_DOCUMENTO_HTML_CSS " +
			"where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) estilos.put( new JSONObject()
					.put( "id", resultado.getString( "ID_DOCUMENTO_CSS" ) )
					.put( "nome", resultado.getString( "DS_NOME_ARQUIVO" ) )
					.put( "ordem", resultado.getInt( "NR_ORDEM" ) )
					.put( "conteudo", resultado.getString( "DS_CONTEUDO" ) == null ? "" : resultado.getString( "DS_CONTEUDO" ) ) );
			}
		}
		return estilos;
	}

	private JSONArray carregarPartesHtml( Conexao conexao, UUID idVersao ) throws Exception {

		JSONArray partes = new JSONArray();
		String sql = "select TP_PARTE, NR_ORDEM, TX_HTML from Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES " +
			"where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by case TP_PARTE when 'A' then 1 when 'H' then 2 " +
			"when 'B' then 3 when 'F' then 4 else 5 end, NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) partes.put( new JSONObject().put( "tipo", resultado.getString( "TP_PARTE" ) )
					.put( "ordem", resultado.getInt( "NR_ORDEM" ) ).put( "html", resultado.getString( "TX_HTML" ) ) );
			}
		}
		return partes;
	}

	private JSONArray carregarCamposPdf( Conexao conexao, UUID idVersaoModelo ) throws Exception {

		JSONArray campos = new JSONArray();
		String sql = "select ID_PDF_CAMPO, ID_VARIAVEL, ID_ATRIBUTO, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO, DS_CAMPO_PDF, ID_ASSINATURA " +
			"from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by NR_PAGINA, ID_PDF_CAMPO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersaoModelo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) {
					campos.put( new JSONObject().put( "id", resultado.getString( "ID_PDF_CAMPO" ) )
						.put( "idVariavel", resultado.getString( "ID_VARIAVEL" ) == null ? JSONObject.NULL : resultado.getString( "ID_VARIAVEL" ) )
						.put( "idAtributo", resultado.getObject( "ID_ATRIBUTO" ) == null ? JSONObject.NULL : resultado.getInt( "ID_ATRIBUTO" ) )
						.put( "idAssinatura", resultado.getString( "ID_ASSINATURA" ) == null ? JSONObject.NULL : resultado.getString( "ID_ASSINATURA" ) )
						.put( "pagina", resultado.getInt( "NR_PAGINA" ) )
						.put( "x", resultado.getBigDecimal( "VL_POS_X" ) ).put( "y", resultado.getBigDecimal( "VL_POS_Y" ) )
						.put( "largura", resultado.getBigDecimal( "VL_LARGURA" ) ).put( "altura", resultado.getBigDecimal( "VL_ALTURA" ) )
						.put( "campoPdf", resultado.getString( "DS_CAMPO_PDF" ) == null ? JSONObject.NULL : resultado.getString( "DS_CAMPO_PDF" ) )
						.put( "apresentacao", new JSONObject( resultado.getString( "JS_APRESENTACAO" ) ) ) );
				}
			}
		}
		return campos;
	}

	private String caminhoPasta( Conexao conexao, String idPasta ) throws Exception {

		String sql = "with recursive caminho as (" +
				"select ID_PASTA, ID_PASTA_PAI, DS_NOME::text as CAMINHO, array[ID_PASTA] as VISITADOS from Docs.PASTAS where ID_PASTA = ? " +
				"union all select pai.ID_PASTA, pai.ID_PASTA_PAI, pai.DS_NOME || ' / ' || atual.CAMINHO, atual.VISITADOS || pai.ID_PASTA " +
				"from Docs.PASTAS pai join caminho atual on pai.ID_PASTA = atual.ID_PASTA_PAI where not pai.ID_PASTA = any(atual.VISITADOS)) " +
				"select CAMINHO from caminho order by cardinality(VISITADOS) desc limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, UUID.fromString( idPasta ) );
			try ( ResultSet resultado = consulta.executeQuery() ) { return resultado.next() ? resultado.getString( 1 ) : ""; }
		}
	}

	public UUID registrarModeloPdf( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idArquivoVersao,
		Path arquivo, String codigoInformado, String tituloInformado, String observacoesInformadas, Integer diasVencimento ) throws Exception {

		exigirCriador( usuario );
		String codigo = codigoInformado == null ? "" : codigoInformado.strip();
		String titulo = tituloInformado == null ? "" : tituloInformado.strip();
		String observacoes = observacoesInformadas == null ? "" : observacoesInformadas.strip();
		if( codigo.isEmpty() || codigo.length() > 30 || titulo.isEmpty() || titulo.length() > 70 ) {
			throw new ArgousFormsApiException( 400, "MODELO_INVALIDO", "Informe código de até 30 caracteres e título de até 70 caracteres." );
		}
		validarDiasVencimento( diasVencimento );

		UUID idProtocoloVersao = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select av.ID_ARQUIVO_VERSAO from Docs.ARQUIVO_VERSOES av " +
				"join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO " +
				"join Docs.PASTAS pasta on pasta.ID_PASTA = a.ID_PASTA " +
				"join Processos.PROTOCOLOS p on p.ID_PASTA = pasta.ID_PASTA_PAI " +
				"where p.ID_PROTOCOLO = :protocolo and av.ID_ARQUIVO_VERSAO = :arquivo " +
				"and av.ID_USUARIO_INCLUIU = :usuario and upper(pasta.DS_NOME) = 'MODELOS' " +
				"and a.CD_CONTENT_TYPE = 'application/pdf' and a.DT_LIXEIRA is null and a.DT_EXCLUSAO is null " +
				"and pasta.DT_LIXEIRA is null and pasta.DT_EXCLUSAO is null" );
			query.setParameter( "protocolo", idProtocolo.toString() );
			query.setParameter( "arquivo", idArquivoVersao.toString() );
			query.setParameter( "usuario", usuario.idUsuario().toString() );
			query.executeQuery();
			if( query.isEmpty() ) throw new ArgousFormsApiException( 400, "PDF_INVALIDO", "O PDF precisa estar na subpasta MODELOS deste Protocolo e ter sido enviado por você." );
		}

		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProtocoloDocumento documento = new ProtocoloDocumento();
		documento.setIdProtocolo( idProtocolo );
		documento.setCdDocumento( codigo );
		documento.setDsTitulo( titulo );
		documento.setDsObservacoes( observacoes.isEmpty() ? null : observacoes );
		documento.setDtInclusao( agora );
		new ProtocoloDocumentoNegocio( conexao, documento ).insere();

		ProtocoloDocumentoVersao versao = new ProtocoloDocumentoVersao();
		versao.setIdProtocoloDocumento( documento.getIdProtocoloDocumento() );
		versao.setNrVersao( 1 );
		versao.setTpModelo( "P" );
		versao.setNrDiasVencimento( diasVencimento );
		versao.setDtInclusao( agora );
		new ProtocoloDocumentoVersaoNegocio( conexao, versao ).insere();

		ProtocoloDocumentoPDF pdf = new ProtocoloDocumentoPDF();
		pdf.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		pdf.setIdArquivoModeloPdf( idArquivoVersao );
		pdf.setDtInclusao( agora );
		new ProtocoloDocumentoPDFNegocio( conexao, pdf ).insere();

		ProtocoloVersaoDocumento vinculo = new ProtocoloVersaoDocumento();
		vinculo.setIdProtocoloVersao( idProtocoloVersao );
		vinculo.setIdProtocoloDocumento( documento.getIdProtocoloDocumento() );
		vinculo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).insere();

		ProtocoloVersao protocoloVersao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idProtocoloVersao );
		protocoloVersao.setDtAlteracao( agora );
		new ProtocoloVersaoNegocio( conexao, protocoloVersao ).altera();

		for( PdfCamposImportador.Campo encontrado : new PdfCamposImportador().ler( arquivo ) ) {
			ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
			campo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
			campo.setDsCampoPdf( encontrado.nome() );
			campo.setNrPagina( encontrado.pagina() );
			campo.setVlPosX( encontrado.x() );
			campo.setVlPosY( encontrado.y() );
			campo.setVlLargura( encontrado.largura() );
			campo.setVlAltura( encontrado.altura() );
			campo.setJsApresentacao( new JSONObject().put( "tipoOrigem", encontrado.tipo() ).put( "opcoesOrigem", encontrado.opcoes() ).toString() );
			new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).insere();
		}
		return documento.getIdProtocoloDocumento();
	}

	private void excluirEstilosHtml( Conexao conexao, UUID idVersaoModelo ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_DOCUMENTO_CSS from Processos.PROTOCOLO_DOCUMENTO_HTML_CSS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersaoModelo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) ids.add( resultado.getObject( 1, UUID.class ) );
			}
		}
		for( UUID id : ids ) {
			ProtocoloDocumentoHtmlCss estilo = new ProtocoloDocumentoHtmlCss();
			estilo.setIdDocumentoCss( id );
			new ProtocoloDocumentoHtmlCssNegocio( conexao, estilo ).exclui();
		}
	}

	public JSONObject atualizarGeometriaEspacosPdf( String hashSessao, UUID idProtocolo, UUID idVersao, UUID idModelo,
		UUID idModeloVersao, JSONArray campos ) throws Exception {

		if( campos == null || campos.length() == 0 || campos.length() > 500 ) throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "Informe de 1 a 500 espaços PDF." );
		long inicio = System.nanoTime();
		JSONArray gravados = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				confirmarEdicaoRapidaPdf( conexao, hashSessao, idProtocolo, idVersao, idModelo, idModeloVersao );
				long autorizado = System.nanoTime();
				Set<UUID> recebidos = new HashSet<>();
				for( int indice = 0; indice < campos.length(); indice++ ) {
					JSONObject campo = campos.optJSONObject( indice );
					if( campo == null ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Informe um espaço PDF válido." );
					UUID idCampo;
					try { idCampo = UUID.fromString( campo.getString( "idCampo" ) ); }
					catch ( Exception e ) { throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Informe o identificador do espaço PDF." ); }
					if( !recebidos.add( idCampo ) ) throw new ArgousFormsApiException( 400, "CAMPO_REPETIDO", "O mesmo espaço foi informado duas vezes." );
					for( Iterator<?> chaves = campo.keys(); chaves.hasNext(); ) if( !Set.of( "idCampo", "x", "y", "largura", "altura" ).contains( chaves.next() ) ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "A gravação rápida aceita apenas posição e tamanho." );
					boolean posicao = campo.has( "x" ) && campo.has( "y" );
					boolean tamanho = campo.has( "largura" ) && campo.has( "altura" );
					if( campo.has( "x" ) != campo.has( "y" ) || campo.has( "largura" ) != campo.has( "altura" ) || !posicao && !tamanho ) throw new ArgousFormsApiException( 400, "DIMENSAO_INVALIDA", "Informe posição ou tamanho em pares." );
					String atualizacao = posicao && tamanho ? "VL_POS_X = ?, VL_POS_Y = ?, VL_LARGURA = ?, VL_ALTURA = ?"
						: posicao ? "VL_POS_X = ?, VL_POS_Y = ?" : "VL_LARGURA = ?, VL_ALTURA = ?";
					String sql = "update Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS set " + atualizacao
						+ " where ID_PDF_CAMPO = ? and ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and DS_CAMPO_PDF is null "
						+ "returning VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA";
					try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
						int parametro = 1;
						if( posicao ) { alteracao.setBigDecimal( parametro++, numeroCampoPdf( campo, "x", false ) ); alteracao.setBigDecimal( parametro++, numeroCampoPdf( campo, "y", false ) ); }
						if( tamanho ) { alteracao.setBigDecimal( parametro++, numeroCampoPdf( campo, "largura", true ) ); alteracao.setBigDecimal( parametro++, numeroCampoPdf( campo, "altura", true ) ); }
						alteracao.setObject( parametro++, idCampo );
						alteracao.setObject( parametro, idModeloVersao );
						try ( ResultSet linha = alteracao.executeQuery() ) {
							if( !linha.next() ) throw new ArgousFormsApiException( 404, "CAMPO_NAO_ENCONTRADO", "Espaço PDF indisponível para edição." );
							gravados.put( new JSONObject().put( "id", idCampo.toString() ).put( "x", linha.getBigDecimal( 1 ) )
								.put( "y", linha.getBigDecimal( 2 ) ).put( "largura", linha.getBigDecimal( 3 ) ).put( "altura", linha.getBigDecimal( 4 ) ) );
						}
					}
				}
				long alterado = System.nanoTime();
				conexao.commit();
				LOG.info( "SALVAR_GEOMETRIA_ESPACOS_PDF: autorizacao=" + ( autorizado - inicio ) / 1_000_000
					+ " ms, gravacao=" + ( alterado - autorizado ) / 1_000_000 + " ms, commit="
					+ ( System.nanoTime() - alterado ) / 1_000_000 + " ms, elementos=" + campos.length() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "idModelo", idModelo.toString() ).put( "campos", gravados );
	}

	public JSONObject incluirEspacoPdf( String hashSessao, UUID idProtocolo, UUID idVersao, UUID idModelo,
		UUID idModeloVersao, JSONObject informado ) throws Exception {

		if( informado == null ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Informe o espaço PDF." );
		for( Iterator<?> chaves = informado.keys(); chaves.hasNext(); ) {
			if( !Set.of( "pagina", "x", "y", "largura", "altura", "apresentacao", "idVariavel", "idAtributo", "idAssinatura", "campoPdf" ).contains( chaves.next() ) ) {
				throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "O espaço PDF contém um atributo não aceito nesta operação." );
			}
		}
		long inicio = System.nanoTime();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				confirmarEdicaoRapidaPdf( conexao, hashSessao, idProtocolo, idVersao, idModelo, idModeloVersao );
				long autorizado = System.nanoTime();
				if( informado.has( "campoPdf" ) && !informado.isNull( "campoPdf" ) ) throw new ArgousFormsApiException( 400, "CAMPO_PDF_NATIVO", "Não é possível criar um campo nativo do PDF nesta operação." );
				int pagina = informado.optInt( "pagina" );
				if( pagina < 1 || pagina > Short.MAX_VALUE ) throw new ArgousFormsApiException( 400, "PAGINA_INVALIDA", "Informe uma página válida." );
				UUID idVariavel = null;
				if( informado.has( "idVariavel" ) && !informado.isNull( "idVariavel" ) ) {
					try { idVariavel = UUID.fromString( informado.getString( "idVariavel" ) ); }
					catch ( Exception e ) { throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Escolha uma variável válida." ); }
				}
				Integer idAtributo = null;
				if( informado.has( "idAtributo" ) && !informado.isNull( "idAtributo" ) ) {
					Object valor = informado.opt( "idAtributo" );
					if( !( valor instanceof Integer numero ) || numero <= 0 ) throw new ArgousFormsApiException( 400, "ATRIBUTO_INVALIDO", "Escolha um dado da instituição válido." );
					idAtributo = numero;
				}
				UUID idAssinatura = assinaturaCampoPdf( conexao, idModeloVersao, informado.opt( "idAssinatura" ) );
				if( ( idVariavel != null ? 1 : 0 ) + ( idAtributo != null ? 1 : 0 ) + ( idAssinatura != null ? 1 : 0 ) > 1 ) {
					throw new ArgousFormsApiException( 400, "REFERENCIA_INVALIDA", "Escolha uma única origem para o espaço." );
				}
				if( idVariavel != null && !variavelDaVersao( conexao, idVersao.toString(), idVariavel ) ) throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "A variável não pertence ao rascunho." );
				if( idAtributo != null && !variavelInstituicaoAtiva( conexao, idAtributo ) ) throw new ArgousFormsApiException( 400, "ATRIBUTO_INATIVO", "O dado da instituição está indisponível." );
				ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
				campo.setIdProtocoloDocumentoVersao( idModeloVersao );
				campo.setIdVariavel( idVariavel );
				campo.setIdAtributo( idAtributo );
				campo.setIdAssinatura( idAssinatura );
				campo.setNrPagina( pagina );
				campo.setVlPosX( numeroCampoPdf( informado, "x", false ) );
				campo.setVlPosY( numeroCampoPdf( informado, "y", false ) );
				campo.setVlLargura( numeroCampoPdf( informado, "largura", true ) );
				campo.setVlAltura( numeroCampoPdf( informado, "altura", true ) );
				campo.setJsApresentacao( apresentacaoCampoPdf( informado ) );
				validarMargensCampoPdf( campo );
				validarConteudoCampoPdf( conexao, idVersao, campo );
				new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).insere();
				long gravado = System.nanoTime();
				conexao.commit();
				LOG.info( "INCLUIR_ESPACO_PDF: autorizacao=" + ( autorizado - inicio ) / 1_000_000
					+ " ms, gravacao=" + ( gravado - autorizado ) / 1_000_000 + " ms, commit="
					+ ( System.nanoTime() - gravado ) / 1_000_000 + " ms" );
				return new JSONObject().put( "campo", new JSONObject().put( "id", campo.getIdPdfCampo().toString() )
					.put( "idVariavel", idVariavel == null ? JSONObject.NULL : idVariavel.toString() )
					.put( "idAtributo", idAtributo == null ? JSONObject.NULL : idAtributo ).put( "pagina", pagina )
					.put( "idAssinatura", idAssinatura == null ? JSONObject.NULL : idAssinatura.toString() )
					.put( "x", campo.getVlPosX() ).put( "y", campo.getVlPosY() ).put( "largura", campo.getVlLargura() )
					.put( "altura", campo.getVlAltura() ).put( "campoPdf", JSONObject.NULL )
					.put( "apresentacao", new JSONObject( campo.getJsApresentacao() ) ) );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	public JSONObject excluirEspacoPdf( String hashSessao, UUID idProtocolo, UUID idVersao, UUID idModelo,
		UUID idModeloVersao, UUID idCampo ) throws Exception {

		long inicio = System.nanoTime();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				confirmarEdicaoRapidaPdf( conexao, hashSessao, idProtocolo, idVersao, idModelo, idModeloVersao );
				long autorizado = System.nanoTime();
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PDF_CAMPO = ? and ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and DS_CAMPO_PDF is null" ) ) {
					consulta.setObject( 1, idCampo );
					consulta.setObject( 2, idModeloVersao );
					try ( ResultSet linha = consulta.executeQuery() ) { if( !linha.next() ) throw new ArgousFormsApiException( 404, "CAMPO_NAO_ENCONTRADO", "Espaço PDF indisponível para exclusão." ); }
				}
				ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
				campo.setIdPdfCampo( idCampo );
				new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).exclui();
				long excluido = System.nanoTime();
				conexao.commit();
				LOG.info( "EXCLUIR_ESPACO_PDF: autorizacao=" + ( autorizado - inicio ) / 1_000_000
					+ " ms, gravacao=" + ( excluido - autorizado ) / 1_000_000 + " ms, commit="
					+ ( System.nanoTime() - excluido ) / 1_000_000 + " ms" );
				return new JSONObject().put( "idCampo", idCampo.toString() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private void confirmarEdicaoRapidaPdf( Conexao conexao, String hashSessao, UUID idProtocolo, UUID idVersao,
		UUID idModelo, UUID idModeloVersao ) throws Exception {

		String sql = "update Processos.PROTOCOLO_VERSOES v set DT_ALTERACAO = ? "
			+ "from Processos.PROTOCOLOS p, Cadastro.HISTORICO_LOGINS h "
			+ "join Cadastro.USUARIO_ORIGENS_LOGIN origem on origem.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
			+ "join Cadastro.USUARIOS_SISTEMA usuario on usuario.ID_USUARIO_SISTEMA = origem.ID_USUARIO_SISTEMA "
			+ "join Cadastro.ORIGENS_LOGIN tipo on tipo.ID_ORIGEM_LOGIN = origem.ID_ORIGEM_LOGIN "
			+ "where v.ID_PROTOCOLO_VERSAO = ? and v.ID_PROTOCOLO = ? and p.ID_PROTOCOLO = v.ID_PROTOCOLO "
			+ "and p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA and v.ID_USUARIO_RESPONSAVEL = usuario.ID_USUARIO_SISTEMA "
			+ "and v.NR_VERSAO = -1 and v.TP_SITUACAO = 'R' "
			+ "and h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
			+ "and origem.SN_EMAIL_VERIFICADO = true and origem.DT_REVOGACAO is null and usuario.DT_EXCLUSAO is null "
			+ "and tipo.CD_ORIGEM = 1 and tipo.SN_ATIVA = true and tipo.DT_EXCLUSAO is null "
			+ "and exists (select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd "
			+ "join Processos.PROTOCOLO_DOCUMENTO_VERSOES dv on dv.ID_PROTOCOLO_DOCUMENTO_VERSAO = vd.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = dv.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "where vd.ID_PROTOCOLO_VERSAO = v.ID_PROTOCOLO_VERSAO and vd.ID_PROTOCOLO_DOCUMENTO = ? "
			+ "and vd.ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and dv.TP_MODELO = 'P')";
		try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
			alteracao.setTimestamp( 1, Timestamp.from( Instant.now() ) );
			alteracao.setObject( 2, idVersao );
			alteracao.setObject( 3, idProtocolo );
			alteracao.setString( 4, hashSessao );
			alteracao.setObject( 5, idModelo );
			alteracao.setObject( 6, idModeloVersao );
			if( alteracao.executeUpdate() != 1 ) throw new ArgousFormsApiException( 409, "GRAVACAO_INDISPONIVEL", "Sessão, rascunho ou modelo PDF indisponível para edição." );
		}
	}

	public JSONObject salvarCamposPdf( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo, JSONArray campos ) throws Exception {

		exigirCriador( usuario );
		if( campos == null || campos.length() > 500 ) {
			throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "Envie até 500 campos do PDF." );
		}
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				String idRascunho = exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
				UUID idVersaoModelo = exigirModeloPdfRascunho( conexao, UUID.fromString( idRascunho ), idModelo );
				List<ProtocoloDocumentoPdfCampo> novos = new ArrayList<>();
				for( int indice = 0; indice < campos.length(); indice++ ) {
					JSONObject informado = campos.optJSONObject( indice );
					if( informado == null ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Há um campo PDF inválido." );
					Object referenciaVariavel = informado.opt( "idVariavel" );
					Object referenciaAtributo = informado.opt( "idAtributo" );
					UUID idAssinatura = assinaturaCampoPdf( conexao, idVersaoModelo, informado.opt( "idAssinatura" ) );
					boolean temVariavel = referenciaVariavel != null && !JSONObject.NULL.equals( referenciaVariavel );
					boolean temAtributo = referenciaAtributo != null && !JSONObject.NULL.equals( referenciaAtributo );
						if( ( temVariavel ? 1 : 0 ) + ( temAtributo ? 1 : 0 ) + ( idAssinatura != null ? 1 : 0 ) > 1 ) {
						throw new ArgousFormsApiException( 400, "REFERENCIA_INVALIDA", "Cada campo PDF deve referenciar uma variável do Protocolo ou da instituição." );
					}
					UUID idVariavel = null;
					Integer idAtributo = null;
					if( temVariavel ) {
						try { idVariavel = UUID.fromString( informado.getString( "idVariavel" ) ); }
						catch ( Exception e ) { throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Escolha uma variável válida." ); }
						if( !variavelDaVersao( conexao, idRascunho, idVariavel ) ) {
							throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Uma variável não pertence a este Protocolo." );
						}
						} else if( temAtributo ) {
						if( !( referenciaAtributo instanceof Integer valor ) || valor <= 0 ) {
							throw new ArgousFormsApiException( 400, "ATRIBUTO_INVALIDO", "Escolha uma variável da instituição válida." );
						}
						idAtributo = valor;
						if( !variavelInstituicaoAtiva( conexao, idAtributo ) ) {
							throw new ArgousFormsApiException( 400, "ATRIBUTO_INATIVO", "A variável da instituição não existe ou está inativa." );
						}
					}
					int pagina = informado.optInt( "pagina" );
					if( pagina < 1 || pagina > 32767 ) throw new ArgousFormsApiException( 400, "PAGINA_INVALIDA", "Informe uma página válida." );
					ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
					campo.setIdProtocoloDocumentoVersao( idVersaoModelo );
					campo.setIdVariavel( idVariavel );
					campo.setIdAtributo( idAtributo );
					campo.setIdAssinatura( idAssinatura );
						if( informado.has( "campoPdf" ) && !informado.isNull( "campoPdf" ) ) {
							String nomeCampo = informado.getString( "campoPdf" ).strip();
							if( nomeCampo.isEmpty() || nomeCampo.length() > 255 ) throw new ArgousFormsApiException( 400, "CAMPO_PDF_INVALIDO", "Nome do campo PDF inválido." );
							campo.setDsCampoPdf( nomeCampo );
						}
					campo.setNrPagina( pagina );
					campo.setVlPosX( numeroCampoPdf( informado, "x", false ) );
					campo.setVlPosY( numeroCampoPdf( informado, "y", false ) );
					campo.setVlLargura( numeroCampoPdf( informado, "largura", true ) );
					campo.setVlAltura( numeroCampoPdf( informado, "altura", true ) );
						campo.setJsApresentacao( apresentacaoCampoPdf( informado ) );
						validarMargensCampoPdf( campo );
						validarConteudoCampoPdf( conexao, UUID.fromString( idRascunho ), campo );
					novos.add( campo );
				}
				excluirCamposPdf( conexao, idVersaoModelo );
				for( ProtocoloDocumentoPdfCampo campo : novos ) new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).insere();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return consultar( usuario, idProtocolo );
	}

	public JSONObject atualizarEspacosPdf( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo, JSONArray alteracoes ) throws Exception {

		exigirCriador( usuario );
		if( alteracoes == null || alteracoes.length() == 0 || alteracoes.length() > 500 ) {
			throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "Informe de 1 a 500 espaços PDF para alterar." );
		}
		JSONArray resultado = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				UUID idVersaoModelo = exigirModeloPdfRascunho( conexao, idRascunho, idModelo );
				Set<UUID> recebidos = new HashSet<>();
				for( int indice = 0; indice < alteracoes.length(); indice++ ) {
					JSONObject alteracao = alteracoes.optJSONObject( indice );
					if( alteracao == null ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Alteração de espaço PDF inválida." );
					UUID idCampo;
					try { idCampo = UUID.fromString( alteracao.getString( "idCampo" ) ); }
					catch ( Exception e ) { throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Informe o identificador do espaço PDF." ); }
					if( !recebidos.add( idCampo ) ) throw new ArgousFormsApiException( 400, "CAMPO_REPETIDO", "Um espaço PDF foi informado mais de uma vez." );
					ProtocoloDocumentoPdfCampo campo = ProtocoloDocumentoPdfCampoLocalizador.buscaProtocoloDocumentoPdfCampo( conexao, idCampo );
					if( campo == null || !idVersaoModelo.equals( campo.getIdProtocoloDocumentoVersao() ) ) throw new ArgousFormsApiException( 404, "CAMPO_NAO_ENCONTRADO", "Espaço PDF não encontrado neste modelo." );
					if( campo.getDsCampoPdf() != null ) throw new ArgousFormsApiException( 409, "CAMPO_PDF_NATIVO", "A posição e a aparência de um campo do arquivo PDF não podem ser alteradas aqui." );
					if( alteracao.has( "x" ) ) campo.setVlPosX( numeroCampoPdf( alteracao, "x", false ) );
					if( alteracao.has( "y" ) ) campo.setVlPosY( numeroCampoPdf( alteracao, "y", false ) );
					if( alteracao.has( "largura" ) ) campo.setVlLargura( numeroCampoPdf( alteracao, "largura", true ) );
					if( alteracao.has( "altura" ) ) campo.setVlAltura( numeroCampoPdf( alteracao, "altura", true ) );
					if( alteracao.has( "idAssinatura" ) ) {
						UUID idAssinatura = assinaturaCampoPdf( conexao, idVersaoModelo, alteracao.opt( "idAssinatura" ) );
						if( idAssinatura != null && ( campo.getIdVariavel() != null || campo.getIdAtributo() != null ) ) {
							throw new ArgousFormsApiException( 400, "REFERENCIA_INVALIDA", "Retire a origem atual antes de ligar uma assinatura." );
						}
						campo.setIdAssinatura( idAssinatura );
					}
					if( alteracao.has( "apresentacao" ) ) {
						JSONObject parcial = alteracao.optJSONObject( "apresentacao" );
						if( parcial == null ) throw new ArgousFormsApiException( 400, "APRESENTACAO_INVALIDA", "A apresentação do espaço PDF deve ser um objeto." );
						JSONObject completa = new JSONObject( campo.getJsApresentacao() );
						for( Iterator<String> chaves = parcial.keys(); chaves.hasNext(); ) {
							String chave = chaves.next();
							if( "conteudo".equals( chave ) && parcial.isNull( chave ) ) completa.remove( chave );
							else completa.put( chave, parcial.get( chave ) );
						}
						campo.setJsApresentacao( apresentacaoCampoPdf( new JSONObject().put( "apresentacao", completa ) ) );
					}
					validarConteudoCampoPdf( conexao, idRascunho, campo );
					validarMargensCampoPdf( campo );
					new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).altera();
					resultado.put( new JSONObject().put( "id", idCampo.toString() )
						.put( "x", campo.getVlPosX() ).put( "y", campo.getVlPosY() )
						.put( "largura", campo.getVlLargura() ).put( "altura", campo.getVlAltura() )
						.put( "idAssinatura", campo.getIdAssinatura() == null ? JSONObject.NULL : campo.getIdAssinatura().toString() )
						.put( "apresentacao", new JSONObject( campo.getJsApresentacao() ) ) );
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "idModelo", idModelo.toString() ).put( "campos", resultado );
	}

	public UUID registrarModeloWord( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idArquivoVersao,
		Path arquivo, String codigoInformado, String tituloInformado, String observacoesInformadas, Integer diasVencimento ) throws Exception {

		exigirCriador( usuario );
		String codigo = codigoInformado == null ? "" : codigoInformado.strip();
		String titulo = tituloInformado == null ? "" : tituloInformado.strip();
		String observacoes = observacoesInformadas == null ? "" : observacoesInformadas.strip();
		if( codigo.isEmpty() || codigo.length() > 30 || titulo.isEmpty() || titulo.length() > 70 ) throw new ArgousFormsApiException( 400, "MODELO_INVALIDO", "Informe código de até 30 caracteres e título de até 70 caracteres." );
		validarDiasVencimento( diasVencimento );
		UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Docs.ARQUIVO_VERSOES av join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO join Docs.PASTAS pasta on pasta.ID_PASTA = a.ID_PASTA join Processos.PROTOCOLOS p on p.ID_PASTA = pasta.ID_PASTA_PAI where p.ID_PROTOCOLO = ? and av.ID_ARQUIVO_VERSAO = ? and av.ID_USUARIO_INCLUIU = ? and upper(pasta.DS_NOME) = 'MODELOS' and a.CD_CONTENT_TYPE = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' and a.DT_LIXEIRA is null and a.DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setObject( 2, idArquivoVersao );
			consulta.setObject( 3, usuario.idUsuario() );
			try ( ResultSet linha = consulta.executeQuery() ) { if( !linha.next() ) throw new ArgousFormsApiException( 400, "WORD_INVALIDO", "O Word precisa estar na pasta MODELOS deste Protocolo." ); }
		}
		List<DocxMarcadores.Marca> marcas = new DocxMarcadores().ler( arquivo );
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProtocoloDocumento documento = new ProtocoloDocumento();
		documento.setIdProtocolo( idProtocolo );
		documento.setCdDocumento( codigo );
		documento.setDsTitulo( titulo );
		documento.setDsObservacoes( observacoes.isEmpty() ? null : observacoes );
		documento.setDtInclusao( agora );
		new ProtocoloDocumentoNegocio( conexao, documento ).insere();
		ProtocoloDocumentoVersao versao = new ProtocoloDocumentoVersao();
		versao.setIdProtocoloDocumento( documento.getIdProtocoloDocumento() );
		versao.setNrVersao( 1 );
		versao.setTpModelo( "W" );
		versao.setNrDiasVencimento( diasVencimento );
		versao.setDtInclusao( agora );
		new ProtocoloDocumentoVersaoNegocio( conexao, versao ).insere();
		ProtocoloDocumentoDocx word = new ProtocoloDocumentoDocx();
		word.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		word.setIdArquivoModeloDocx( idArquivoVersao );
		word.setDtInclusao( agora );
		new ProtocoloDocumentoDocxNegocio( conexao, word ).insere();
		ProtocoloVersaoDocumento vinculo = new ProtocoloVersaoDocumento();
		vinculo.setIdProtocoloVersao( idRascunho );
		vinculo.setIdProtocoloDocumento( documento.getIdProtocoloDocumento() );
		vinculo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).insere();
		for( DocxMarcadores.Marca encontrada : marcas ) {
			ProtocoloDocumentoDocxCampo campo = new ProtocoloDocumentoDocxCampo();
			campo.setIdDocxCampo( UUID.randomUUID() );
			campo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
			campo.setDsMarca( encontrada.nome() );
			campo.setTpMarca( encontrada.tipo() );
			if( "T".equals( encontrada.tipo() ) ) campo.setIdVariavel( variavelPeloCodigo( conexao, idRascunho, encontrada.nome() ) );
			new ProtocoloDocumentoDocxCampoNegocio( conexao, campo ).insere();
		}
		ProtocoloVersao protocoloVersao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idRascunho );
		protocoloVersao.setDtAlteracao( agora );
		new ProtocoloVersaoNegocio( conexao, protocoloVersao ).altera();
		return documento.getIdProtocoloDocumento();
	}

	public UUID substituirModeloWord( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo,
		UUID idArquivoVersao, Path arquivo, boolean confirmarRemocao ) throws Exception {

		exigirCriador( usuario );
		UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
		UUID idAnterior = exigirModeloWordRascunho( conexao, idRascunho, idModelo );
		List<DocxMarcadores.Marca> marcas = new DocxMarcadores().ler( arquivo );
		Map<String, ProtocoloDocumentoDocxCampo> anteriores = new java.util.HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_MARCA, TP_MARCA, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idAnterior );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					ProtocoloDocumentoDocxCampo campo = new ProtocoloDocumentoDocxCampo();
					campo.setDsMarca( linhas.getString( 1 ) );
					campo.setTpMarca( linhas.getString( 2 ) );
					campo.setIdVariavel( linhas.getObject( 3, UUID.class ) );
					campo.setIdAtributo( (Integer) linhas.getObject( 4 ) );
					anteriores.put( campo.getDsMarca(), campo );
				}
			}
		}
		Set<String> presentes = new HashSet<>();
		for( DocxMarcadores.Marca marca : marcas ) presentes.add( marca.nome() );
		List<String> removidas = new ArrayList<>();
		for( String nome : anteriores.keySet() ) if( !presentes.contains( nome ) ) removidas.add( nome );
		if( !removidas.isEmpty() && !confirmarRemocao ) throw new ArgousFormsApiException( 409, "MARCAS_REMOVIDAS", "Confirme a remoção destas marcas do Word: " + String.join( ", ", removidas ) );
		int numero;
		Integer diasVencimento;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.NR_DIAS_VENCIMENTO, (select coalesce(max(NR_VERSAO), 0) + 1 from Processos.PROTOCOLO_DOCUMENTO_VERSOES where ID_PROTOCOLO_DOCUMENTO = ?) from Processos.PROTOCOLO_DOCUMENTO_VERSOES v where v.ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idModelo );
			consulta.setObject( 2, idAnterior );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo Word não encontrado." );
				diasVencimento = linha.getObject( 1 ) == null ? null : linha.getInt( 1 );
				numero = linha.getInt( 2 );
			}
		}
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProtocoloDocumentoVersao versao = new ProtocoloDocumentoVersao();
		versao.setIdProtocoloDocumento( idModelo );
		versao.setNrVersao( numero );
		versao.setTpModelo( "W" );
		versao.setNrDiasVencimento( diasVencimento );
		versao.setDtInclusao( agora );
		new ProtocoloDocumentoVersaoNegocio( conexao, versao ).insere();
		ProtocoloDocumentoDocx word = new ProtocoloDocumentoDocx();
		word.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		word.setIdArquivoModeloDocx( idArquivoVersao );
		word.setDtInclusao( agora );
		new ProtocoloDocumentoDocxNegocio( conexao, word ).insere();
		for( DocxMarcadores.Marca marca : marcas ) {
			ProtocoloDocumentoDocxCampo campo = new ProtocoloDocumentoDocxCampo();
			campo.setIdDocxCampo( UUID.randomUUID() );
			campo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
			campo.setDsMarca( marca.nome() );
			campo.setTpMarca( marca.tipo() );
			ProtocoloDocumentoDocxCampo anterior = anteriores.get( marca.nome() );
			if( anterior != null && marca.tipo().equals( anterior.getTpMarca() ) ) {
				campo.setIdVariavel( anterior.getIdVariavel() );
				campo.setIdAtributo( anterior.getIdAtributo() );
			} else if( "T".equals( marca.tipo() ) ) campo.setIdVariavel( variavelPeloCodigo( conexao, idRascunho, marca.nome() ) );
			new ProtocoloDocumentoDocxCampoNegocio( conexao, campo ).insere();
		}
		ProtocoloVersaoDocumento vinculo = new ProtocoloVersaoDocumento();
		vinculo.setIdProtocoloVersao( idRascunho );
		vinculo.setIdProtocoloDocumento( idModelo );
		vinculo.setIdProtocoloDocumentoVersao( versao.getIdProtocoloDocumentoVersao() );
		new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).altera();
		List<UUID> etapas = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? and JS_GERACAO_DOCUMENTOS::text like ?" ) ) {
			consulta.setObject( 1, idRascunho );
			consulta.setString( 2, "%" + idAnterior + "%" );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) etapas.add( linhas.getObject( 1, UUID.class ) ); }
		}
		for( UUID idEtapa : etapas ) {
			ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, idEtapa );
			JSONObject configuracao = new JSONObject( etapa.getJsGeracaoDocumentos() );
			JSONArray aoFinalizar = configuracao.optJSONArray( "aoFinalizar" );
			if( aoFinalizar == null ) continue;
			boolean alterou = false;
			for( int i = 0; i < aoFinalizar.length(); i++ ) if( idAnterior.toString().equals( aoFinalizar.optString( i ) ) ) { aoFinalizar.put( i, versao.getIdProtocoloDocumentoVersao().toString() ); alterou = true; }
			if( alterou ) { etapa.setJsGeracaoDocumentos( configuracao.toString() ); new ProtocoloEtapaNegocio( conexao, etapa ).altera(); }
		}
		ProtocoloVersao protocoloVersao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idRascunho );
		protocoloVersao.setDtAlteracao( agora );
		new ProtocoloVersaoNegocio( conexao, protocoloVersao ).altera();
		return idModelo;
	}

	private UUID variavelPeloCodigo( Conexao conexao, UUID idRascunho, String codigo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_VARIAVEL from Processos.PROTOCOLO_VARIAVEIS v join Processos.PROTOCOLO_VERSAO_VARIAVEIS x on x.ID_VARIAVEL = v.ID_VARIAVEL where x.ID_PROTOCOLO_VERSAO = ? and v.CD_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idRascunho );
			consulta.setString( 2, codigo );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next() ? linha.getObject( 1, UUID.class ) : null; }
		}
	}

	public JSONObject mapearMarcasWord( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idModelo, JSONArray alteracoes, boolean criarTodos ) throws Exception {

		exigirCriador( usuario );
		if( alteracoes == null ) alteracoes = new JSONArray();
		if( alteracoes.length() > 500 ) throw new ArgousFormsApiException( 400, "MARCAS_INVALIDAS", "Envie até 500 marcas." );
		JSONArray resposta = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				UUID idVersao = exigirModeloWordRascunho( conexao, idRascunho, idModelo );
				boolean criarAlgum = criarTodos;
				for( int i = 0; i < alteracoes.length() && !criarAlgum; i++ ) criarAlgum = alteracoes.getJSONObject( i ).optJSONObject( "criar" ) != null;
				Map<String, DocxMarcadores.Marca> sugestoes = criarAlgum ? sugestoesWord( conexao, contexto, idVersao ) : Map.of();
				Set<UUID> recebidos = new HashSet<>();
				for( int i = 0; i < alteracoes.length(); i++ ) {
					JSONObject alteracao = alteracoes.getJSONObject( i );
					UUID idCampo = UUID.fromString( alteracao.getString( "idCampo" ) );
					if( !recebidos.add( idCampo ) ) throw new ArgousFormsApiException( 400, "MARCA_REPETIDA", "Uma marca foi informada mais de uma vez." );
					mapearMarcaWord( conexao, idProtocolo, idRascunho, idVersao, idCampo, alteracao, sugestoes, resposta );
				}
				if( criarTodos ) {
					List<UUID> faltantes = new ArrayList<>();
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_DOCX_CAMPO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and ID_VARIAVEL is null and ID_ATRIBUTO is null order by ID_DOCX_CAMPO" ) ) {
						consulta.setObject( 1, idVersao );
						try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) if( !recebidos.contains( linhas.getObject( 1, UUID.class ) ) ) faltantes.add( linhas.getObject( 1, UUID.class ) ); }
					}
					for( UUID idCampo : faltantes ) mapearMarcaWord( conexao, idProtocolo, idRascunho, idVersao, idCampo, new JSONObject().put( "criar", new JSONObject() ), sugestoes, resposta );
				}
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "campos", resposta );
	}

	private void mapearMarcaWord( Conexao conexao, UUID idProtocolo, UUID idRascunho, UUID idVersao, UUID idCampo, JSONObject alteracao, Map<String, DocxMarcadores.Marca> sugestoes, JSONArray resposta ) throws Exception {

		ProtocoloDocumentoDocxCampo campo = new ProtocoloDocumentoDocxCampo();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_MARCA, TP_MARCA from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_DOCX_CAMPO = ? and ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idCampo );
			consulta.setObject( 2, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "MARCA_NAO_ENCONTRADA", "Marca Word não encontrada neste modelo." );
				campo.setIdDocxCampo( idCampo );
				campo.setIdProtocoloDocumentoVersao( idVersao );
				campo.setDsMarca( linha.getString( 1 ) );
				campo.setTpMarca( linha.getString( 2 ) );
			}
		}
		UUID idVariavel = alteracao.has( "idVariavel" ) && !alteracao.isNull( "idVariavel" ) ? UUID.fromString( alteracao.getString( "idVariavel" ) ) : null;
		Integer idAtributo = alteracao.has( "idAtributo" ) && !alteracao.isNull( "idAtributo" ) ? alteracao.getInt( "idAtributo" ) : null;
		JSONObject criar = alteracao.optJSONObject( "criar" );
		if( ( idVariavel == null ? 0 : 1 ) + ( idAtributo == null ? 0 : 1 ) + ( criar == null ? 0 : 1 ) > 1 ) throw new ArgousFormsApiException( 400, "ORIGEM_INVALIDA", "Escolha apenas uma origem para a marca." );
		if( idVariavel != null && !variavelDaVersao( conexao, idRascunho.toString(), idVariavel ) ) throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Campo não pertence ao Protocolo." );
		if( idAtributo != null && !variavelInstituicaoAtiva( conexao, idAtributo ) ) throw new ArgousFormsApiException( 400, "ATRIBUTO_INATIVO", "Dado da instituição indisponível." );
		if( criar != null ) {
			DocxMarcadores.Marca sugestao = sugestoes.get( campo.getDsMarca() );
			idVariavel = criarVariavelDocumento( conexao, idProtocolo, idRascunho, campo.getDsMarca(), criar,
				sugestao == null ? "S" : sugestao.tipoSugerido(), sugestao == null ? List.of() : sugestao.opcoes() );
		}
		campo.setIdVariavel( idVariavel );
		campo.setIdAtributo( idAtributo );
		new ProtocoloDocumentoDocxCampoNegocio( conexao, campo ).altera();
		resposta.put( new JSONObject().put( "idCampo", idCampo.toString() ).put( "idVariavel", idVariavel == null ? JSONObject.NULL : idVariavel.toString() ).put( "idAtributo", idAtributo == null ? JSONObject.NULL : idAtributo ) );
	}

	private UUID criarVariavelDocumento( Conexao conexao, UUID idProtocolo, UUID idRascunho, String nomeSugerido, JSONObject criar, String tipoSugerido, List<String> opcoesSugeridas ) throws Exception {

		String nome = criar.optString( "nome", nomeSugerido ).strip();
		String tipo = criar.optString( "tipo", tipoSugerido );
		if( nome.isEmpty() || nome.length() > 255 || !Set.of( "S", "B", "O", "D" ).contains( tipo ) ) throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Nome ou tipo de campo inválido." );
		String codigo = criar.optString( "codigo", "" ).strip();
		if( codigo.isEmpty() ) codigo = codigoDisponivel( conexao, idProtocolo, nome );
		if( codigo.length() > 100 || !codigo.matches( "[A-Za-z][A-Za-z0-9_]*" ) || existeCodigoVariavel( conexao, idProtocolo, codigo ) ) throw new ArgousFormsApiException( 400, "CODIGO_VARIAVEL_INVALIDO", "Código técnico inválido ou já utilizado." );
		JSONObject definicao = new JSONObject();
		if( "O".equals( tipo ) ) {
			definicao.put( "opcoes", criar.optJSONArray( "opcoes" ) == null ? opcoesSugeridas( new JSONArray( opcoesSugeridas ) ) : criar.getJSONArray( "opcoes" ) );
			OpcoesVariavel.validar( definicao, null, false );
		}
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProtocoloVariavel variavel = new ProtocoloVariavel();
		variavel.setIdProtocolo( idProtocolo );
		variavel.setCdVariavel( codigo );
		variavel.setTpDado( tipo );
		variavel.setDtInclusao( agora );
		new ProtocoloVariavelNegocio( conexao, variavel ).insere();
		ProcotoloVariavelVersao versao = new ProcotoloVariavelVersao();
		versao.setIdVariavel( variavel.getIdVariavel() );
		versao.setNrVersao( 1 );
		versao.setDsNome( nome );
		versao.setJsDefinicao( definicao.toString() );
		versao.setDtInclusao( agora );
		new ProcotoloVariavelVersaoNegocio( conexao, versao ).insere();
		ProtocoloVersaoVariavel vinculo = new ProtocoloVersaoVariavel();
		vinculo.setIdProtocoloVersao( idRascunho );
		vinculo.setIdVariavel( variavel.getIdVariavel() );
		vinculo.setNrVersao( 1 );
		new ProtocoloVersaoVariavelNegocio( conexao, vinculo ).insere();
		return variavel.getIdVariavel();
	}

	private UUID exigirModeloWordRascunho( Conexao conexao, UUID idRascunho, UUID idModelo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select x.ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and x.ID_PROTOCOLO_DOCUMENTO = ? and v.TP_MODELO = 'W' for update of x" ) ) {
			consulta.setObject( 1, idRascunho );
			consulta.setObject( 2, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo Word não encontrado neste rascunho." );
				return linha.getObject( 1, UUID.class );
			}
		}
	}

	public JSONObject consultarMarcasWord( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idModelo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
			UUID idVersao = exigirModeloWordRascunho( conexao, idRascunho, idModelo );
			Map<String, DocxMarcadores.Marca> sugestoes = sugestoesWord( conexao, contexto, idVersao );
			JSONArray gravados = carregarMarcasWord( conexao, idVersao );
			Map<String, JSONObject> porNome = new java.util.HashMap<>();
			for( int i = 0; i < gravados.length(); i++ ) porNome.put( gravados.getJSONObject( i ).getString( "marca" ), gravados.getJSONObject( i ) );
			JSONArray ordenados = new JSONArray();
			for( DocxMarcadores.Marca sugestao : sugestoes.values() ) {
				JSONObject campo = porNome.get( sugestao.nome() );
				if( campo != null ) ordenados.put( campo.put( "tipoSugerido", sugestao.tipoSugerido() ).put( "opcoesSugeridas", new JSONArray( sugestao.opcoes() ) ) );
			}
			UUID idArquivo;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ARQUIVO_MODELO_DOCX from Processos.PROTOCOLO_DOCUMENTO_DOCX where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) throw new ArgousFormsApiException( 404, "WORD_INDISPONIVEL", "Arquivo Word não encontrado." );
					idArquivo = linha.getObject( 1, UUID.class );
				}
			}
			JSONArray fontesAusentes;
			try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) {
				ByteArrayOutputStream conteudo = new ByteArrayOutputStream();
				mongo.baixar( idArquivo, conteudo );
				fontesAusentes = new JSONArray( new FontesWord().ausentes( conteudo.toByteArray(), conexao, mongo ) );
			}
			return new JSONObject().put( "campos", ordenados ).put( "fontesAusentes", fontesAusentes );
		}
	}

	private Map<String, DocxMarcadores.Marca> sugestoesWord( Conexao conexao, ServletContext contexto, UUID idVersao ) throws Exception {

		UUID idArquivo;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ARQUIVO_MODELO_DOCX from Processos.PROTOCOLO_DOCUMENTO_DOCX where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "WORD_INDISPONIVEL", "Arquivo Word não encontrado." );
				idArquivo = linha.getObject( 1, UUID.class );
			}
		}
		ByteArrayOutputStream conteudo = new ByteArrayOutputStream();
		try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) { mongo.baixar( idArquivo, conteudo ); }
		Path temporario = Files.createTempFile( "argous-marcas-word-", ".docx" );
		try {
			Files.write( temporario, conteudo.toByteArray() );
			Map<String, DocxMarcadores.Marca> marcas = new java.util.LinkedHashMap<>();
			for( DocxMarcadores.Marca marca : new DocxMarcadores().ler( temporario ) ) marcas.put( marca.nome(), marca );
			return marcas;
		} finally { Files.deleteIfExists( temporario ); }
	}

	public byte[] previsualizarModelo( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idModelo, JSONObject exemplos ) throws Exception {

		exigirCriador( usuario );
		if( exemplos == null ) exemplos = new JSONObject();
		if( exemplos.length() > 500 ) throw new ArgousFormsApiException( 400, "EXEMPLOS_INVALIDOS", "Envie até 500 valores de exemplo." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
			String formatoData = br.com.argousForms.processos.FormatoDataInstituicao.consultar( conexao );
			UUID idVersao;
			UUID idArquivo;
			String tipo;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_DOCUMENTO_VERSAO, v.TP_MODELO, coalesce(pdf.ID_ARQUIVO_MODELO_PDF, word.ID_ARQUIVO_MODELO_DOCX) from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and x.ID_PROTOCOLO_DOCUMENTO = ? and v.TP_MODELO in ('P', 'W')" ) ) {
				consulta.setObject( 1, idRascunho );
				consulta.setObject( 2, idModelo );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo não encontrado neste rascunho." );
					idVersao = linha.getObject( 1, UUID.class );
					tipo = linha.getString( 2 );
					idArquivo = linha.getObject( 3, UUID.class );
				}
			}
			ByteArrayOutputStream origem = new ByteArrayOutputStream();
			try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) { mongo.baixar( idArquivo, origem ); }
			if( "W".equals( tipo ) ) {
				Map<String, String> valores = new java.util.HashMap<>();
				String sql = "select c.ID_DOCX_CAMPO, c.DS_MARCA, v.TP_DADO, vv.JS_DEFINICAO, a.VL_ATRIBUTO "
					+ "from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS c "
					+ "left join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = c.ID_VARIAVEL "
					+ "left join Processos.PROTOCOLO_VERSAO_VARIAVEIS pv on pv.ID_VARIAVEL = c.ID_VARIAVEL and pv.ID_PROTOCOLO_VERSAO = ? "
					+ "left join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
					+ "left join Cadastro.VARIAVEIS_INSTITUICAO a on a.ID_ATRIBUTO = c.ID_ATRIBUTO and a.TP_ATRIBUTO = 'V' and a.DT_INVALIDACAO is null "
					+ "where c.ID_PROTOCOLO_DOCUMENTO_VERSAO = ?";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idRascunho );
					consulta.setObject( 2, idVersao );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) valores.put( linhas.getString( "DS_MARCA" ), exemplo( exemplos, linhas.getString( "ID_DOCX_CAMPO" ), exemploDaOrigem( linhas, "Exemplo", formatoData ) ) );
					}
				}
				try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) {
					return new br.com.argousForms.processos.WordPdfConversor().converter( new DocxMarcadores().preencher( origem.toByteArray(), valores ), conexao, mongo );
				}
			}
			List<br.com.argousForms.processos.PdfProcessoRenderer.Campo> campos = new ArrayList<>();
			String sql = "select c.ID_PDF_CAMPO, c.NR_PAGINA, c.VL_POS_X, c.VL_POS_Y, c.VL_LARGURA, c.VL_ALTURA, c.JS_APRESENTACAO, c.DS_CAMPO_PDF, c.ID_ASSINATURA, "
				+ "(select (current_timestamp at time zone CD_FUSO_HORARIO)::date from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1) as DATA_HOJE, "
				+ "v.TP_DADO, vv.JS_DEFINICAO, a.VL_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS c "
				+ "left join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = c.ID_VARIAVEL "
				+ "left join Processos.PROTOCOLO_VERSAO_VARIAVEIS pv on pv.ID_VARIAVEL = c.ID_VARIAVEL and pv.ID_PROTOCOLO_VERSAO = ? "
				+ "left join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
				+ "left join Cadastro.VARIAVEIS_INSTITUICAO a on a.ID_ATRIBUTO = c.ID_ATRIBUTO and a.TP_ATRIBUTO = 'V' and a.DT_INVALIDACAO is null "
				+ "where c.ID_PROTOCOLO_DOCUMENTO_VERSAO = ?";
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
				consulta.setObject( 1, idRascunho );
				consulta.setObject( 2, idVersao );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) {
						JSONObject estilo = new JSONObject( linhas.getString( "JS_APRESENTACAO" ) );
						String sugerido = "SIM_NAO".equals( estilo.optString( "tipoOrigem" ) ) ? "Sim" : "Exemplo";
						JSONArray opcoes = estilo.optJSONArray( "opcoesOrigem" );
						if( opcoes != null && opcoes.length() > 0 ) sugerido = opcoes.optString( 0, sugerido );
						String idCampo = linhas.getString( "ID_PDF_CAMPO" );
						UUID idAssinatura = linhas.getObject( "ID_ASSINATURA", UUID.class );
						String valor = idAssinatura == null ? exemplo( exemplos, idCampo, exemploDaOrigem( linhas, sugerido, formatoData ) ) : "";
						if( idAssinatura != null ) {
							estilo.put( "_fonteAssinatura", true ).put( "_codigoFonteAssinatura", FontesAssinatura.codigoPara( idAssinatura ) );
							valor = DocumentoPdfProcessoService.montarValorAssinatura( "Exemplo Assina", "EA", "Exemplo Assina",
								linhas.getDate( "DATA_HOJE" ).toLocalDate(), estilo, formatoData );
						} else if( estilo.has( "conteudo" ) ) {
							String bruto = exemplos.has( idCampo ) && !exemplos.isNull( idCampo ) ? exemplos.get( idCampo ).toString() : "";
							String definicao = linhas.getString( "JS_DEFINICAO" );
							if( bruto.isEmpty() && definicao != null ) bruto = new JSONObject( definicao ).optString( "valorExemplo", "" );
							Object codigos = "C".equals( linhas.getString( "TP_DADO" ) ) ? codigosExemplo( bruto ) : codigoExemplo( bruto, linhas.getString( "TP_DADO" ) );
							valor = ConteudoEspacoDocumento.apresentar( valor, codigos, estilo );
						}
						campos.add( new br.com.argousForms.processos.PdfProcessoRenderer.Campo( linhas.getInt( "NR_PAGINA" ), linhas.getFloat( "VL_POS_X" ), linhas.getFloat( "VL_POS_Y" ), linhas.getFloat( "VL_LARGURA" ), linhas.getFloat( "VL_ALTURA" ), valor, estilo, linhas.getString( "DS_CAMPO_PDF" ) ) );
					}
				}
			}
			return new br.com.argousForms.processos.PdfProcessoRenderer().gerar( origem.toByteArray(), campos );
		}
	}

	private String exemploDaOrigem( ResultSet linha, String sugerido, String formatoData ) throws Exception {

		String valorInstituicao = linha.getString( "VL_ATRIBUTO" );
		if( valorInstituicao != null && !valorInstituicao.isEmpty() ) return valorInstituicao;
		String definicaoJson = linha.getString( "JS_DEFINICAO" );
		if( definicaoJson != null ) {
			JSONObject definicao = new JSONObject( definicaoJson );
			Object exemplo = definicao.opt( "valorExemplo" );
			if( exemplo instanceof String texto && !texto.isEmpty() ) {
				if( "S".equals( linha.getString( "TP_DADO" ) ) ) return br.com.argousForms.processos.DocumentoPdfProcessoService.formatarMascara( texto, definicao.optJSONObject( "texto" ) );
				if( "D".equals( linha.getString( "TP_DADO" ) ) ) return br.com.argousForms.processos.FormatoDataInstituicao.formatar( texto, formatoData );
				return texto;
			}
		}
		return "B".equals( linha.getString( "TP_DADO" ) ) ? "Sim" : sugerido;
	}

	private Object codigoExemplo( String valor, String tipo ) {

		if( !"B".equals( tipo ) ) return valor.isEmpty() ? null : valor;
		if( "Sim".equalsIgnoreCase( valor ) || "true".equalsIgnoreCase( valor ) || "S".equalsIgnoreCase( valor ) ) return "S";
		if( "Não".equalsIgnoreCase( valor ) || "Nao".equalsIgnoreCase( valor ) || "false".equalsIgnoreCase( valor ) || "N".equalsIgnoreCase( valor ) ) return "N";
		return null;
	}

	private List<String> codigosExemplo( String valor ) {

		if( valor.isBlank() ) return List.of();
		if( valor.startsWith( "[" ) ) {
			try {
				JSONArray lista = new JSONArray( valor );
				List<String> codigos = new ArrayList<>();
				for( int i = 0; i < lista.length(); i++ ) codigos.add( lista.getString( i ) );
				return codigos;
			} catch ( Exception ignorada ) { return List.of(); }
		}
		return java.util.Arrays.stream( valor.split( "," ) ).map( String::strip ).filter( item -> !item.isEmpty() ).toList();
	}

	private String exemplo( JSONObject exemplos, String idCampo, String sugerido ) throws Exception {

		String valor = exemplos.has( idCampo ) && !exemplos.isNull( idCampo ) ? exemplos.get( idCampo ).toString() : sugerido;
		if( valor.length() > 1000 ) throw new ArgousFormsApiException( 400, "EXEMPLO_EXTENSO", "Um valor de exemplo excede 1000 caracteres." );
		return valor;
	}

	public JSONObject gerarFormularioDoModelo( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProtocolo, UUID idModelo, UUID idEtapa, JSONObject novaEtapa ) throws Exception {

		exigirCriador( usuario );
		if( ( idEtapa == null ) == ( novaEtapa == null ) ) throw new ArgousFormsApiException( 400, "ETAPA_INVALIDA", "Escolha uma etapa existente ou informe uma nova etapa." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				String tipo;
				UUID idVersao;
				UUID idArquivoWord = null;
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.TP_MODELO, v.ID_PROTOCOLO_DOCUMENTO_VERSAO, word.ID_ARQUIVO_MODELO_DOCX from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO left join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO where x.ID_PROTOCOLO_VERSAO = ? and x.ID_PROTOCOLO_DOCUMENTO = ? and v.TP_MODELO in ('P', 'W')" ) ) {
					consulta.setObject( 1, idRascunho );
					consulta.setObject( 2, idModelo );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo PDF ou Word não encontrado neste rascunho." );
						tipo = linha.getString( 1 );
						idVersao = linha.getObject( 2, UUID.class );
						idArquivoWord = linha.getObject( 3, UUID.class );
					}
				}
				List<UUID> variaveis = "P".equals( tipo ) ? variaveisDoPdf( conexao, idVersao ) : variaveisDoWord( conexao, contexto, idVersao, idArquivoWord );
				UUID idFormulario;
				JSONObject etapaCriada = null;
				if( novaEtapa == null ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_FORMULARIO from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? and TP_BLOCO = 'E' for update" ) ) {
						consulta.setObject( 1, idEtapa );
						consulta.setObject( 2, idRascunho );
						try ( ResultSet linha = consulta.executeQuery() ) {
							if( !linha.next() ) throw new ArgousFormsApiException( 404, "ETAPA_NAO_ENCONTRADA", "Etapa não encontrada neste rascunho." );
							idFormulario = linha.getObject( 1, UUID.class );
						}
					}
				} else {
					String titulo = novaEtapa.optString( "titulo", "" ).strip();
					if( titulo.isEmpty() || titulo.length() > 255 || !novaEtapa.has( "x" ) || !novaEtapa.has( "y" ) ) throw new ArgousFormsApiException( 400, "ETAPA_INVALIDA", "Informe título e posição da nova etapa." );
					Formulario formulario = new Formulario();
					formulario.setIdProtocoloVersao( idRascunho );
					formulario.setDsTitulo( ( "Formulário de " + titulo ).substring( 0, Math.min( 255, 14 + titulo.length() ) ) );
					formulario.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
					new FormularioNegocio( conexao, formulario ).insere();
					idFormulario = formulario.getIdFormulario();
					ProtocoloEtapa etapa = new ProtocoloEtapa();
					etapa.setIdProtocoloVersao( idRascunho );
					etapa.setTpBloco( "E" );
					etapa.setIdFormulario( idFormulario );
					etapa.setDsTitulo( titulo );
					etapa.setNrPosicaoX( novaEtapa.getInt( "x" ) );
					etapa.setNrPosicaoY( novaEtapa.getInt( "y" ) );
					new ProtocoloEtapaNegocio( conexao, etapa ).insere();
					idEtapa = etapa.getIdProtocoloEtapa();
					etapaCriada = new JSONObject().put( "id", idEtapa.toString() ).put( "titulo", titulo ).put( "x", etapa.getNrPosicaoX() ).put( "y", etapa.getNrPosicaoY() ).put( "formularioId", idFormulario.toString() ).put( "tipoBloco", "E" );
				}
				Set<UUID> existentes = new HashSet<>();
				int ordem = 0;
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_VARIAVEL, NR_ORDEM from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = ?" ) ) {
					consulta.setObject( 1, idFormulario );
					try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) { existentes.add( linhas.getObject( 1, UUID.class ) ); ordem = Math.max( ordem, linhas.getInt( 2 ) ); } }
				}
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select coalesce(max(NR_ORDEM), 0) from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?" ) ) {
					consulta.setObject( 1, idFormulario );
					try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) ordem = Math.max( ordem, linha.getInt( 1 ) ); }
				}
				JSONArray adicionados = new JSONArray();
				for( UUID idVariavel : variaveis ) {
					if( !existentes.add( idVariavel ) ) continue;
					if( ordem == Short.MAX_VALUE ) throw new ArgousFormsApiException( 409, "FORMULARIO_CHEIO", "O formulário atingiu o limite de campos." );
					FormularioVariavel campo = new FormularioVariavel();
					campo.setIdFormulario( idFormulario );
					campo.setIdVariavel( idVariavel );
					campo.setTpAcesso( "E" );
					campo.setTpApresentacao( "1" );
					campo.setSnObrigatoria( false );
					campo.setNrOrdem( ++ordem );
					new FormularioVariavelNegocio( conexao, campo ).insere();
					adicionados.put( new JSONObject().put( "idVariavel", idVariavel.toString() ).put( "ordem", ordem ).put( "acesso", "E" ).put( "obrigatorio", false ) );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idRascunho );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
				return new JSONObject().put( "idEtapa", idEtapa.toString() ).put( "idFormulario", idFormulario.toString() ).put( "etapaCriada", etapaCriada == null ? JSONObject.NULL : etapaCriada ).put( "camposAdicionados", adicionados );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
	}

	private List<UUID> variaveisDoPdf( Conexao conexao, UUID idVersao ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		Set<UUID> vistos = new HashSet<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_VARIAVEL from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and ID_VARIAVEL is not null order by NR_PAGINA, VL_POS_Y, VL_POS_X, ID_PDF_CAMPO" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) { UUID id = linhas.getObject( 1, UUID.class ); if( vistos.add( id ) ) ids.add( id ); } }
		}
		return ids;
	}

	private List<UUID> variaveisDoWord( Conexao conexao, ServletContext contexto, UUID idVersao, UUID idArquivo ) throws Exception {

		if( idArquivo == null ) throw new ArgousFormsApiException( 409, "WORD_INDISPONIVEL", "O arquivo Word não está disponível." );
		Map<String, UUID> ligacoes = new java.util.HashMap<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_MARCA, ID_VARIAVEL from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and ID_VARIAVEL is not null" ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) ligacoes.put( linhas.getString( 1 ), linhas.getObject( 2, UUID.class ) ); }
		}
		ByteArrayOutputStream conteudo = new ByteArrayOutputStream();
		try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) { mongo.baixar( idArquivo, conteudo ); }
		Path temporario = Files.createTempFile( "argous-form-word-", ".docx" );
		try {
			Files.write( temporario, conteudo.toByteArray() );
			List<UUID> ids = new ArrayList<>();
			Set<UUID> vistos = new HashSet<>();
			for( DocxMarcadores.Marca marca : new DocxMarcadores().ler( temporario ) ) {
				UUID id = ligacoes.get( marca.nome() );
				if( id != null && vistos.add( id ) ) ids.add( id );
			}
			return ids;
		} finally { Files.deleteIfExists( temporario ); }
	}

	public JSONObject mapearCamposPdf( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idModelo, JSONArray alteracoes, boolean criarTodos ) throws Exception {

		long inicio = System.nanoTime();
		exigirCriador( usuario );
		if( alteracoes == null && criarTodos ) alteracoes = new JSONArray();
		if( alteracoes == null || alteracoes.length() > 500 ) throw new ArgousFormsApiException( 400, "CAMPOS_INVALIDOS", "Envie até 500 alterações de campos PDF." );
		JSONArray resultado = new JSONArray();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idRascunho = UUID.fromString( exigirRascunho( conexao, usuario.idUsuario(), idProtocolo ) );
				UUID idVersaoModelo = exigirModeloPdfRascunho( conexao, idRascunho, idModelo );
				long preparado = System.nanoTime();
				Set<UUID> recebidos = new HashSet<>();
				for( int indice = 0; indice < alteracoes.length(); indice++ ) {
					JSONObject alteracao = alteracoes.optJSONObject( indice );
					if( alteracao == null ) throw new ArgousFormsApiException( 400, "CAMPO_INVALIDO", "Alteração de campo PDF inválida." );
					UUID idCampo = UUID.fromString( alteracao.getString( "idCampo" ) );
					if( !recebidos.add( idCampo ) ) throw new ArgousFormsApiException( 400, "CAMPO_REPETIDO", "Um espaço PDF foi informado mais de uma vez." );
					ProtocoloDocumentoPdfCampo campo = ProtocoloDocumentoPdfCampoLocalizador.buscaProtocoloDocumentoPdfCampo( conexao, idCampo );
					if( campo == null || !idVersaoModelo.equals( campo.getIdProtocoloDocumentoVersao() ) ) throw new ArgousFormsApiException( 404, "CAMPO_NAO_ENCONTRADO", "Espaço PDF não encontrado neste modelo." );
					mapearCampoPdf( conexao, idProtocolo, idRascunho, campo, alteracao, resultado );
				}
				long individuais = System.nanoTime();
				if( criarTodos ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PDF_CAMPO from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and ID_VARIAVEL is null and ID_ATRIBUTO is null order by NR_PAGINA, VL_POS_Y, VL_POS_X, ID_PDF_CAMPO" ) ) {
						consulta.setObject( 1, idVersaoModelo );
						try ( ResultSet linhas = consulta.executeQuery() ) {
							while( linhas.next() ) {
								UUID idCampo = linhas.getObject( 1, UUID.class );
								if( recebidos.contains( idCampo ) ) continue;
								ProtocoloDocumentoPdfCampo campo = ProtocoloDocumentoPdfCampoLocalizador.buscaProtocoloDocumentoPdfCampo( conexao, idCampo );
								mapearCampoPdf( conexao, idProtocolo, idRascunho, campo, new JSONObject().put( "criar", new JSONObject() ), resultado );
							}
						}
					}
				}
				long lote = System.nanoTime();
				conexao.commit();
				LOG.info( "MAPEAR_CAMPOS_MODELO_PDF: preparacao=" + ( preparado - inicio ) / 1_000_000
					+ " ms, individuais=" + ( individuais - preparado ) / 1_000_000
					+ " ms, criarTodos=" + ( lote - individuais ) / 1_000_000
					+ " ms, commit=" + ( System.nanoTime() - lote ) / 1_000_000
					+ " ms, recebidos=" + alteracoes.length() + ", gravados=" + resultado.length() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "campos", resultado );
	}

	private void mapearCampoPdf( Conexao conexao, UUID idProtocolo, UUID idRascunho, ProtocoloDocumentoPdfCampo campo, JSONObject alteracao, JSONArray resultado ) throws Exception {

		UUID idVariavel = alteracao.has( "idVariavel" ) && !alteracao.isNull( "idVariavel" ) ? UUID.fromString( alteracao.getString( "idVariavel" ) ) : null;
		Integer idAtributo = alteracao.has( "idAtributo" ) && !alteracao.isNull( "idAtributo" ) ? alteracao.getInt( "idAtributo" ) : null;
		JSONObject criar = alteracao.optJSONObject( "criar" );
		if( ( idVariavel == null ? 0 : 1 ) + ( idAtributo == null ? 0 : 1 ) + ( criar == null ? 0 : 1 ) > 1 ) throw new ArgousFormsApiException( 400, "REFERENCIA_INVALIDA", "Escolha apenas uma origem para o espaço PDF." );
		if( idVariavel != null && !variavelDaVersao( conexao, idRascunho.toString(), idVariavel ) ) throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "Campo não pertence ao Protocolo." );
		if( idAtributo != null && !variavelInstituicaoAtiva( conexao, idAtributo ) ) throw new ArgousFormsApiException( 400, "ATRIBUTO_INATIVO", "Dado da instituição indisponível." );
		if( criar != null ) idVariavel = criarVariavelDocumento( conexao, idProtocolo, idRascunho, campo, criar );
		campo.setIdVariavel( idVariavel );
		campo.setIdAtributo( idAtributo );
		validarConteudoCampoPdf( conexao, idRascunho, campo );
		new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).altera();
		resultado.put( new JSONObject().put( "idCampo", campo.getIdPdfCampo().toString() )
			.put( "idVariavel", idVariavel == null ? JSONObject.NULL : idVariavel.toString() )
			.put( "idAtributo", idAtributo == null ? JSONObject.NULL : idAtributo ) );
	}

	private UUID criarVariavelDocumento( Conexao conexao, UUID idProtocolo, UUID idRascunho, ProtocoloDocumentoPdfCampo campo, JSONObject criar ) throws Exception {

		JSONObject apresentacao = new JSONObject( campo.getJsApresentacao() );
		String origem = apresentacao.optString( "tipoOrigem", "TEXTO" );
		String tipo = criar.optString( "tipo", "SIM_NAO".equals( origem ) ? "B" : "LISTA".equals( origem ) ? "O" : "S" );
		if( !Set.of( "S", "B", "O", "D" ).contains( tipo ) ) throw new ArgousFormsApiException( 400, "TIPO_VARIAVEL_INVALIDO", "O campo PDF permite texto, data, sim/não ou lista." );
		String nomeSugerido = campo.getDsCampoPdf() == null ? "Campo PDF " + campo.getNrPagina() + " " + campo.getIdPdfCampo().toString().substring( 0, 8 ) : campo.getDsCampoPdf();
		String nome = criar.optString( "nome", nomeSugerido ).strip();
		if( nome.isEmpty() || nome.length() > 255 ) throw new ArgousFormsApiException( 400, "NOME_VARIAVEL_INVALIDO", "Informe um nome de até 255 caracteres." );
		String codigo = criar.optString( "codigo", "" ).strip();
		if( codigo.isEmpty() ) codigo = codigoDisponivel( conexao, idProtocolo, nome );
		if( codigo.length() > 100 || !codigo.matches( "[A-Za-z][A-Za-z0-9_]*" ) ) throw new ArgousFormsApiException( 400, "CODIGO_VARIAVEL_INVALIDO", "Informe um código técnico com letras, números ou sublinhado." );
		if( existeCodigoVariavel( conexao, idProtocolo, codigo ) ) throw new ArgousFormsApiException( 409, "CODIGO_VARIAVEL_EXISTENTE", "Já existe um campo com o código " + codigo + "." );
		JSONObject definicao = new JSONObject();
		if( "O".equals( tipo ) ) {
			JSONArray opcoes = criar.optJSONArray( "opcoes" );
			if( opcoes == null ) opcoes = opcoesSugeridas( apresentacao.optJSONArray( "opcoesOrigem" ) );
			definicao.put( "opcoes", opcoes );
			OpcoesVariavel.validar( definicao, null, false );
		}
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		ProtocoloVariavel variavel = new ProtocoloVariavel();
		variavel.setIdProtocolo( idProtocolo );
		variavel.setDtInclusao( agora );
		variavel.setCdVariavel( codigo );
		variavel.setTpDado( tipo );
		new ProtocoloVariavelNegocio( conexao, variavel ).insere();
		ProcotoloVariavelVersao versao = new ProcotoloVariavelVersao();
		versao.setIdVariavel( variavel.getIdVariavel() );
		versao.setNrVersao( 1 );
		versao.setDsNome( nome );
		versao.setJsDefinicao( definicao.toString() );
		versao.setDtInclusao( agora );
		new ProcotoloVariavelVersaoNegocio( conexao, versao ).insere();
		ProtocoloVersaoVariavel vinculo = new ProtocoloVersaoVariavel();
		vinculo.setIdProtocoloVersao( idRascunho );
		vinculo.setIdVariavel( variavel.getIdVariavel() );
		vinculo.setNrVersao( 1 );
		new ProtocoloVersaoVariavelNegocio( conexao, vinculo ).insere();
		return variavel.getIdVariavel();
	}

	private boolean existeCodigoVariavel( Conexao conexao, UUID idProtocolo, String codigo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_VARIAVEIS where ID_PROTOCOLO = ? and CD_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setString( 2, codigo );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private String codigoDisponivel( Conexao conexao, UUID idProtocolo, String nome ) throws Exception {

		String base = Normalizer.normalize( nome, Normalizer.Form.NFD ).replaceAll( "\\p{M}", "" ).replaceAll( "[^A-Za-z0-9]+", "_" ).replaceAll( "^_+|_+$", "" );
		if( base.isEmpty() || !Character.isLetter( base.charAt( 0 ) ) ) base = "Campo_" + base;
		base = base.substring( 0, Math.min( 90, base.length() ) );
		String codigo = base;
		for( int indice = 2; existeCodigoVariavel( conexao, idProtocolo, codigo ); indice++ ) codigo = base + "_" + indice;
		return codigo;
	}

	private JSONArray opcoesSugeridas( JSONArray originais ) throws Exception {

		JSONArray opcoes = new JSONArray();
		if( originais == null ) return opcoes;
		Set<String> codigos = new HashSet<>();
		for( int indice = 0; indice < originais.length(); indice++ ) {
			String rotulo = originais.optString( indice, "" ).strip();
			String base = Normalizer.normalize( rotulo, Normalizer.Form.NFD ).replaceAll( "\\p{M}", "" ).replaceAll( "[^A-Za-z0-9_-]+", "_" );
			if( base.isEmpty() ) base = "opcao";
			base = base.substring( 0, Math.min( 32, base.length() ) );
			String codigo = base;
			for( int numero = 2; !codigos.add( codigo ); numero++ ) codigo = base + "_" + numero;
			opcoes.put( new JSONObject().put( "codigo", codigo ).put( "rotulo", rotulo ).put( "ativa", true ) );
		}
		return opcoes;
	}

	private UUID exigirModeloPdfRascunho( Conexao conexao, UUID idRascunho, UUID idModelo ) throws Exception {

		String sql = "select x.ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x " +
			"join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO " +
			"where x.ID_PROTOCOLO_VERSAO = ? and x.ID_PROTOCOLO_DOCUMENTO = ? and v.TP_MODELO = 'P' for update of x";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idRascunho );
			consulta.setObject( 2, idModelo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				if( !resultado.next() ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo PDF não encontrado neste rascunho." );
				return resultado.getObject( 1, UUID.class );
			}
		}
	}

	private UUID assinaturaCampoPdf( Conexao conexao, UUID idVersaoModelo, Object informado ) throws Exception {

		if( informado == null || JSONObject.NULL.equals( informado ) ) return null;
		UUID idAssinatura;
		try { idAssinatura = UUID.fromString( informado.toString() ); }
		catch ( Exception e ) { throw new ArgousFormsApiException( 400, "ASSINATURA_INVALIDA", "Escolha uma assinatura válida do modelo." ); }
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS where ID_ASSINATURA = ? and ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idAssinatura );
			consulta.setObject( 2, idVersaoModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 400, "ASSINATURA_INVALIDA", "A assinatura não pertence a este modelo." );
			}
		}
		return idAssinatura;
	}

	private BigDecimal numeroCampoPdf( JSONObject informado, String nome, boolean positivo ) throws ArgousFormsApiException {

		try {
			BigDecimal valor = new BigDecimal( informado.get( nome ).toString() );
			if( valor.scale() > 2 || valor.precision() > 10 || valor.signum() < 0 || positivo && valor.signum() == 0 ) {
				throw new NumberFormatException();
			}
			return valor;
		} catch ( Exception e ) {
			throw new ArgousFormsApiException( 400, "DIMENSAO_INVALIDA", "Posição e dimensões do campo PDF devem ser valores válidos em pontos, com duas casas decimais." );
		}
	}

	private String apresentacaoCampoPdf( JSONObject informado ) throws Exception {

		if( !informado.has( "apresentacao" ) ) return "{}";
		JSONObject recebida = informado.optJSONObject( "apresentacao" );
		if( recebida == null ) throw new ArgousFormsApiException( 400, "APRESENTACAO_INVALIDA", "A apresentação do campo PDF deve ser um objeto." );
		JSONObject validada = new JSONObject();
		if( recebida.has( "fonte" ) ) {
			Object fonte = recebida.opt( "fonte" );
			if( !(fonte instanceof String valor) || !(valor.equals( "HELVETICA" ) || valor.equals( "TIMES" ) || valor.equals( "COURIER" )) ) {
				throw new ArgousFormsApiException( 400, "FONTE_INVALIDA", "Escolha uma fonte disponível para o campo PDF." );
			}
			validada.put( "fonte", fonte );
		}
		if( recebida.has( "cor" ) ) {
			Object cor = recebida.opt( "cor" );
			if( !(cor instanceof String valor) || !valor.matches( "#[0-9A-Fa-f]{6}" ) ) {
				throw new ArgousFormsApiException( 400, "COR_INVALIDA", "Informe a cor no formato #RRGGBB." );
			}
			validada.put( "cor", cor );
		}
		if( recebida.has( "tamanho" ) ) {
			Object tamanho = recebida.opt( "tamanho" );
			if( !(tamanho instanceof Number numero) || !Double.isFinite( numero.doubleValue() ) || numero.doubleValue() < 4 || numero.doubleValue() > 72 ) {
				throw new ArgousFormsApiException( 400, "TAMANHO_FONTE_INVALIDO", "O tamanho da fonte deve estar entre 4 e 72 pontos." );
			}
			validada.put( "tamanho", tamanho );
		}
		for( String nome : new String[] { "negrito", "italico", "sublinhado" } ) {
			if( !recebida.has( nome ) ) continue;
			Object valor = recebida.opt( nome );
			if( !(valor instanceof Boolean) ) throw new ArgousFormsApiException( 400, "ESTILO_INVALIDO", "As opções de estilo devem ser verdadeiras ou falsas." );
			validada.put( nome, valor );
		}
		for( String nome : new String[] { "alinhamento", "vertical", "excesso" } ) {
			if( !recebida.has( nome ) ) continue;
			Object valor = recebida.opt( nome );
			Set<String> permitidos = switch( nome ) {
				case "alinhamento" -> Set.of( "E", "C", "D" );
				case "vertical" -> Set.of( "T", "M", "B" );
				default -> Set.of( "REDUZIR", "QUEBRAR", "CORTAR" );
			};
			if( !( valor instanceof String texto ) || !permitidos.contains( texto ) ) throw new ArgousFormsApiException( 400, "ESTILO_INVALIDO", "A apresentação do campo PDF contém uma opção inválida." );
			validada.put( nome, valor );
		}
		if( recebida.has( "tipoOrigem" ) ) {
			String tipo = recebida.optString( "tipoOrigem", "" );
			if( !Set.of( "TEXTO", "SIM_NAO", "LISTA" ).contains( tipo ) ) throw new ArgousFormsApiException( 400, "TIPO_CAMPO_PDF_INVALIDO", "Tipo de campo PDF inválido." );
			validada.put( "tipoOrigem", tipo );
		}
		if( recebida.has( "opcoesOrigem" ) ) {
			JSONArray opcoes = recebida.optJSONArray( "opcoesOrigem" );
			if( opcoes == null || opcoes.length() > 100 ) throw new ArgousFormsApiException( 400, "OPCOES_CAMPO_PDF_INVALIDAS", "Opções do campo PDF inválidas." );
			for( int indice = 0; indice < opcoes.length(); indice++ ) if( !( opcoes.opt( indice ) instanceof String valor ) || valor.length() > 255 ) throw new ArgousFormsApiException( 400, "OPCOES_CAMPO_PDF_INVALIDAS", "Opções do campo PDF inválidas." );
			validada.put( "opcoesOrigem", opcoes );
		}
		if( recebida.has( "fundo" ) ) {
			Object fundo = recebida.opt( "fundo" );
			if( !( fundo instanceof String valor ) || !Set.of( "T", "O" ).contains( valor ) ) throw new ArgousFormsApiException( 400, "FUNDO_PDF_INVALIDO", "Escolha fundo transparente ou opaco." );
			validada.put( "fundo", fundo );
		}
		for( String nome : new String[] { "margemSuperior", "margemInferior", "margemEsquerda", "margemDireita" } ) {
			if( !recebida.has( nome ) ) continue;
			Object valor = recebida.opt( nome );
			try {
				if( !( valor instanceof Number ) ) throw new NumberFormatException();
				BigDecimal margem = new BigDecimal( valor.toString() );
				if( margem.scale() > 2 || margem.signum() < 0 || margem.compareTo( new BigDecimal( "100" ) ) > 0 ) throw new NumberFormatException();
				validada.put( nome, margem );
			} catch ( NumberFormatException e ) {
				throw new ArgousFormsApiException( 400, "MARGEM_PDF_INVALIDA", "A margem deve ser um número de 0 a 100 pontos, com até duas casas decimais." );
			}
		}
		if( recebida.has( "forma" ) ) {
			Object forma = recebida.opt( "forma" );
			if( !( forma instanceof String texto ) || !Set.of( "extenso", "rubrica" ).contains( texto ) ) {
				throw new ArgousFormsApiException( 400, "FORMA_ASSINATURA_INVALIDA", "Escolha assinatura por extenso ou rubrica." );
			}
			validada.put( "forma", forma );
		}
		for( String nome : new String[] { "data", "nome" } ) {
			if( !recebida.has( nome ) ) continue;
			Object valor = recebida.opt( nome );
			if( !( valor instanceof Boolean ) ) throw new ArgousFormsApiException( 400, "ESTILO_ASSINATURA_INVALIDO", "Data e nome devem ser verdadeiros ou falsos." );
			validada.put( nome, valor );
		}
		if( recebida.has( "conteudo" ) ) {
			JSONObject conteudo = recebida.optJSONObject( "conteudo" );
			if( conteudo == null ) throw new ArgousFormsApiException( 400, "CONTEUDO_PDF_INVALIDO", "A regra de conteúdo deve ser um objeto." );
			validada.put( "conteudo", conteudo );
		}
		return validada.toString();
	}

	private void validarMargensCampoPdf( ProtocoloDocumentoPdfCampo campo ) throws Exception {

		JSONObject estilo = new JSONObject( campo.getJsApresentacao() );
		BigDecimal horizontal = margemCampoPdf( estilo, "margemEsquerda" ).add( margemCampoPdf( estilo, "margemDireita" ) );
		BigDecimal vertical = margemCampoPdf( estilo, "margemSuperior" ).add( margemCampoPdf( estilo, "margemInferior" ) );
		if( campo.getVlLargura().compareTo( horizontal ) <= 0 || campo.getVlAltura().compareTo( vertical ) <= 0 ) {
			throw new ArgousFormsApiException( 400, "MARGENS_PDF_SEM_ESPACO", "As margens não deixam espaço para o texto." );
		}
	}

	private BigDecimal margemCampoPdf( JSONObject estilo, String nome ) {

		return estilo.has( nome ) ? new BigDecimal( estilo.opt( nome ).toString() ) : BigDecimal.ZERO;
	}

	private void validarConteudoCampoPdf( Conexao conexao, UUID idVersao, ProtocoloDocumentoPdfCampo campo ) throws Exception {

		JSONObject apresentacao = new JSONObject( campo.getJsApresentacao() );
		if( !apresentacao.has( "conteudo" ) ) return;
		if( campo.getIdVariavel() == null ) throw new ArgousFormsApiException( 400, "CONTEUDO_PDF_INVALIDO", "A marcação exige uma variável do Protocolo." );
		String sql = "select v.TP_DADO, vv.JS_DEFINICAO from Processos.PROTOCOLO_VERSAO_VARIAVEIS pv "
			+ "join Processos.PROTOCOLO_VARIAVEIS v on v.ID_VARIAVEL = pv.ID_VARIAVEL "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "where pv.ID_PROTOCOLO_VERSAO = ? and pv.ID_VARIAVEL = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, campo.getIdVariavel() );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 400, "VARIAVEL_INVALIDA", "A variável não pertence a esta versão do Protocolo." );
				ConteudoEspacoDocumento.validar( apresentacao, linha.getString( 1 ), new JSONObject( linha.getString( 2 ) ) );
			}
		}
	}

	private void validarDatasConclusaoPublicaveis( Conexao conexao, UUID idVersao ) throws Exception {

		String sql = "select vv.JS_DEFINICAO -> 'origem' ->> 'etapa' as CD_ETAPA from Processos.PROTOCOLO_VERSAO_VARIAVEIS pv "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = pv.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "where pv.ID_PROTOCOLO_VERSAO = ? and vv.JS_DEFINICAO -> 'origem' ->> 'base' = 'CONCLUSAO' "
			+ "and jsonb_exists(vv.JS_DEFINICAO -> 'origem', 'etapa') and not exists "
			+ "(select 1 from Processos.PROTOCOLOS_ETAPAS e where e.ID_PROTOCOLO_VERSAO = pv.ID_PROTOCOLO_VERSAO and e.CD_ETAPA = (vv.JS_DEFINICAO -> 'origem' ->> 'etapa')) limit 1";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( linha.next() ) throw new ArgousFormsApiException( 409, "ETAPA_DATA_AUSENTE", "A data automática aponta para a etapa '" + linha.getString( 1 ) + "', que não existe nesta versão." );
			}
		}
	}

	private void excluirCamposPdf( Conexao conexao, UUID idVersaoModelo ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_PDF_CAMPO from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersaoModelo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) ids.add( resultado.getObject( 1, UUID.class ) );
			}
		}
		for( UUID id : ids ) {
			ProtocoloDocumentoPdfCampo campo = new ProtocoloDocumentoPdfCampo();
			campo.setIdPdfCampo( id );
			new ProtocoloDocumentoPdfCampoNegocio( conexao, campo ).exclui();
		}
	}

	private void validarDiasVencimento( Integer diasVencimento ) throws ArgousFormsApiException {

		if( diasVencimento != null && ( diasVencimento < 1 || diasVencimento > Short.MAX_VALUE ) ) {
			throw new ArgousFormsApiException( 400, "VENCIMENTO_INVALIDO", "Informe um prazo de 1 a 32767 dias ou deixe sem vencimento." );
		}
	}

	private void excluirModeloPdf( Conexao conexao, UUID idVersaoProtocolo, UUID idModelo ) throws Exception {

		ProtocoloVersaoDocumento vinculo = ProtocoloVersaoDocumentoLocalizador.buscaProtocoloVersaoDocumento( conexao, idVersaoProtocolo, idModelo );
		if( vinculo == null ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo PDF não encontrado neste rascunho." );
		boolean publicado = existe( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = x.ID_PROTOCOLO_VERSAO where x.ID_PROTOCOLO_DOCUMENTO = :id and v.NR_VERSAO > 0", idModelo );
		UUID idVersaoModelo = vinculo.getIdProtocoloDocumentoVersao();
		if( modeloUsadoEmEtapa( conexao, idVersaoProtocolo, idVersaoModelo ) ) throw new ArgousFormsApiException( 409, "MODELO_EM_USO", "Retire o modelo das etapas antes de removê-lo do rascunho." );
		excluirCamposPdf( conexao, idVersaoModelo );
		ProtocoloDocumentoPDF pdf = ProtocoloDocumentoPDFLocalizador.buscaProtocoloDocumentoPDF( conexao, idVersaoModelo );
		if( pdf != null ) new ProtocoloDocumentoPDFNegocio( conexao, pdf ).exclui();
		new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).exclui();
		new ProtocoloDocumentoVersaoNegocio( conexao, ProtocoloDocumentoVersaoLocalizador.buscaProtocoloDocumentoVersao( conexao, idVersaoModelo ) ).exclui();
		if( !publicado ) new ProtocoloDocumentoNegocio( conexao, ProtocoloDocumentoLocalizador.buscaProtocoloDocumento( conexao, idModelo ) ).exclui();
	}

	private void excluirModeloHtml( Conexao conexao, UUID idVersaoProtocolo, UUID idModelo ) throws Exception {

		ProtocoloVersaoDocumento vinculo = ProtocoloVersaoDocumentoLocalizador.buscaProtocoloVersaoDocumento( conexao, idVersaoProtocolo, idModelo );
		if( vinculo == null ) throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo HTML não encontrado neste rascunho." );
		boolean publicado = existe( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = x.ID_PROTOCOLO_VERSAO where x.ID_PROTOCOLO_DOCUMENTO = :id and v.NR_VERSAO > 0", idModelo );
		UUID idVersaoModelo = vinculo.getIdProtocoloDocumentoVersao();
		if( modeloUsadoEmEtapa( conexao, idVersaoProtocolo, idVersaoModelo ) ) throw new ArgousFormsApiException( 409, "MODELO_EM_USO", "Retire o modelo das etapas antes de removê-lo do rascunho." );
		ProtocoloDocumentoVersao versaoModelo = ProtocoloDocumentoVersaoLocalizador.buscaProtocoloDocumentoVersao( conexao, idVersaoModelo );
		if( versaoModelo == null || !"H".equals( versaoModelo.getTpModelo() ) ) {
			throw new ArgousFormsApiException( 404, "MODELO_NAO_ENCONTRADO", "Modelo HTML não encontrado neste rascunho." );
		}
		List<UUID> idsPartes = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_DOCUMENTO_HTML_PARTE from Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idVersaoModelo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				while( resultado.next() ) idsPartes.add( resultado.getObject( 1, UUID.class ) );
			}
		}
		for( UUID idParte : idsPartes ) {
			ProtocoloDocumentoHtmlParte parte = new ProtocoloDocumentoHtmlParte();
			parte.setIdDocumentoHtmlParte( idParte );
			new ProtocoloDocumentoHtmlParteNegocio( conexao, parte ).exclui();
		}
		excluirEstilosHtml( conexao, idVersaoModelo );
		ProtocoloDocumentoHTML html = new ProtocoloDocumentoHTML();
		html.setIdProtocoloDocumentoVersao( idVersaoModelo );
		new ProtocoloDocumentoHTMLNegocio( conexao, html ).exclui();
		new ProtocoloVersaoDocumentoNegocio( conexao, vinculo ).exclui();
		new ProtocoloDocumentoVersaoNegocio( conexao, versaoModelo ).exclui();
		if( !publicado ) new ProtocoloDocumentoNegocio( conexao, ProtocoloDocumentoLocalizador.buscaProtocoloDocumento( conexao, idModelo ) ).exclui();
	}

	private boolean modeloUsadoEmEtapa( Conexao conexao, UUID idVersaoProtocolo, UUID idVersaoModelo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? and jsonb_exists(JS_GERACAO_DOCUMENTOS -> 'aoFinalizar', ?) limit 1" ) ) {
			consulta.setObject( 1, idVersaoProtocolo );
			consulta.setString( 2, idVersaoModelo.toString() );
			try ( ResultSet linhas = consulta.executeQuery() ) { return linhas.next(); }
		}
	}

	private boolean documentoPublicado( Conexao conexao, UUID idModelo ) throws Exception {

		return existe( conexao, "select 1 from Processos.PROTOCOLO_VERSAO_DOCUMENTOS x join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = x.ID_PROTOCOLO_VERSAO where x.ID_PROTOCOLO_DOCUMENTO = :id and v.NR_VERSAO > 0", idModelo );
	}

	public UUID prepararPastaModelos( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
		UUID idPasta;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_PASTA from Processos.PROTOCOLOS where ID_PROTOCOLO = ? for update" ) ) {
			consulta.setObject( 1, idProtocolo );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				resultado.next();
				idPasta = resultado.getObject( 1, UUID.class );
			}
		}
		if( idPasta == null ) throw new ArgousFormsApiException( 409, "PASTA_OBRIGATORIA", "Associe uma pasta ao Protocolo antes de enviar o PDF." );
		documentos.exigirPastaParaProtocolo( conexao, usuario, idPasta );

		UUID idModelos = null;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_PASTA from Docs.PASTAS where ID_PASTA_PAI = ? and upper(DS_NOME) = 'MODELOS' and DT_LIXEIRA is null and DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, idPasta );
			try ( ResultSet resultado = consulta.executeQuery() ) {
				if( resultado.next() ) idModelos = resultado.getObject( 1, UUID.class );
			}
		}
		if( idModelos == null ) {
			Pasta pasta = new Pasta();
			pasta.setIdPastaPai( idPasta );
			pasta.setDsNome( "MODELOS" );
			pasta.setIdUsuarioCriou( usuario.idUsuario() );
			QtData agora = new QtData( Instant.now().toEpochMilli() );
			pasta.setDtInclusao( agora );
			pasta.setDtAlteracao( agora );
			new PastaNegocio( conexao, pasta ).insere();
			idModelos = pasta.getIdPasta();
		}
		return idModelos;
	}

	public void exigirPastaModelos( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idPastaModelos ) throws Exception {

		exigirCriador( usuario );
		exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
		UUID idPastaProtocolo;
		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select p.ID_PASTA from Processos.PROTOCOLOS p join Docs.PASTAS modelos " +
				"on modelos.ID_PASTA_PAI = p.ID_PASTA where p.ID_PROTOCOLO = :protocolo " +
				"and modelos.ID_PASTA = :pasta and upper(modelos.DS_NOME) = 'MODELOS' " +
				"and modelos.DT_LIXEIRA is null and modelos.DT_EXCLUSAO is null" );
			query.setParameter( "protocolo", idProtocolo.toString() );
			query.setParameter( "pasta", idPastaModelos.toString() );
			query.executeQuery();
			if( query.isEmpty() ) throw new ArgousFormsApiException( 403, "PASTA_MODELOS_INVALIDA", "A pasta de modelos não pertence a este Protocolo." );
			idPastaProtocolo = UUID.fromString( query.getString( "ID_PASTA" ) );
		}
		documentos.exigirPastaParaProtocolo( conexao, usuario, idPastaProtocolo );
	}

	private void carregarVariaveis( Conexao conexao, JSONObject rascunho ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select x.ID_VARIAVEL, x.CD_VARIAVEL, x.TP_DADO, x.DS_DESCRICAO, vv.NR_VERSAO, vv.DS_NOME, vv.JS_DEFINICAO, "
				+ "exists (select 1 from Processos.PROTOCOLO_VERSAO_VARIAVEIS pub join Processos.PROTOCOLO_VERSOES vp on vp.ID_PROTOCOLO_VERSAO = pub.ID_PROTOCOLO_VERSAO where pub.ID_VARIAVEL = x.ID_VARIAVEL and vp.NR_VERSAO > 0) as PUBLICADA "
				+ "from Processos.PROTOCOLO_VERSAO_VARIAVEIS a "
				+ "join Processos.PROTOCOLO_VARIAVEIS x on x.ID_VARIAVEL = a.ID_VARIAVEL "
				+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = a.ID_VARIAVEL and vv.NR_VERSAO = a.NR_VERSAO "
				+ "where a.ID_PROTOCOLO_VERSAO = :versao order by vv.DS_NOME" );
			query.setParameter( "versao", rascunho.getString( "id" ) );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
						rascunho.getJSONArray( "variaveis" ).put( new JSONObject().put( "id", query.getString( "ID_VARIAVEL" ) )
						.put( "codigo", query.getString( "CD_VARIAVEL" ) ).put( "tipo", query.getString( "TP_DADO" ) )
						.put( "publicada", query.getBoolean( "PUBLICADA" ) )
						.put( "codigosPublicados", query.getBoolean( "PUBLICADA" ) ? codigosPublicados( conexao, UUID.fromString( query.getString( "ID_VARIAVEL" ) ) ) : new JSONArray() )
						.put( "nome", query.getString( "DS_NOME" ) ).put( "numeroVersaoVariavel", query.getInt( "NR_VERSAO" ) )
							.put( "definicao", new JSONObject( query.getString( "JS_DEFINICAO" ) ) )
						.put( "descricao", query.getString( "DS_DESCRICAO" ) == null ? "" : query.getString( "DS_DESCRICAO" ) ) );
				} while ( query.next() );
			}
		}
	}

	private void carregarFormularios( Conexao conexao, JSONObject rascunho ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select f.ID_FORMULARIO, f.DS_TITULO, f.DS_DESCRICAO, exists(select 1 from Processos.PROTOCOLOS_ETAPAS e where e.ID_FORMULARIO = f.ID_FORMULARIO) as EM_USO from Processos.FORMULARIOS f "
				+ "where f.ID_PROTOCOLO_VERSAO = :versao order by f.DT_INCLUSAO, f.ID_FORMULARIO" );
			query.setParameter( "versao", rascunho.getString( "id" ) );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					JSONObject formulario = new JSONObject().put( "id", query.getString( "ID_FORMULARIO" ) )
						.put( "titulo", query.getString( "DS_TITULO" ) )
						.put( "descricao", query.getString( "DS_DESCRICAO" ) == null ? "" : query.getString( "DS_DESCRICAO" ) )
						.put( "campos", new JSONArray() ).put( "itens", new JSONArray() ).put( "emUso", query.getBoolean( "EM_USO" ) );
					carregarCampos( conexao, formulario );
					carregarElementos( conexao, formulario );
					rascunho.getJSONArray( "formularios" ).put( formulario );
				} while ( query.next() );
			}
		}
	}

	private void carregarCampos( Conexao conexao, JSONObject formulario ) throws Exception {

		try ( Query query = new Query( conexao ) ) {
			query.setSQL( "select ID_VARIAVEL, TP_ACESSO, SN_OBRIGATORIA, TP_APRESENTACAO, DS_NOME_ALTERNATIVO, DS_TEXTO_AJUDA, NR_ORDEM, TX_SCRIPT_ON_FOCUS, TX_SCRIPT_ON_CHANGE, TX_SCRIPT_ON_BLUR, ID_ELEMENTO_PAI, TP_LADO, JS_CONDICAO "
				+ "from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = :formulario order by NR_ORDEM nulls last" );
			query.setParameter( "formulario", formulario.getString( "id" ) );
			query.executeQuery();
			if( !query.isEmpty() ) {
				do {
					String idElemento = query.getString( "ID_ELEMENTO_PAI" );
					String ordemTexto = query.getString( "NR_ORDEM" );
					int ordem = ordemTexto == null ? 0 : Integer.parseInt( ordemTexto );
					JSONObject campo = new JSONObject().put( "idVariavel", query.getString( "ID_VARIAVEL" ) )
						.put( "acesso", query.getString( "TP_ACESSO" ) ).put( "obrigatorio", query.getBoolean( "SN_OBRIGATORIA" ) )
						.put( "apresentacao", query.getString( "TP_APRESENTACAO" ) )
						.put( "nomeAlternativo", query.getString( "DS_NOME_ALTERNATIVO" ) == null ? "" : query.getString( "DS_NOME_ALTERNATIVO" ) )
						.put( "textoAjuda", query.getString( "DS_TEXTO_AJUDA" ) == null ? "" : query.getString( "DS_TEXTO_AJUDA" ) )
						.put( "ordem", ordemTexto == null ? JSONObject.NULL : ordem )
						.put( "idElemento", idElemento == null ? "" : idElemento )
						.put( "lado", query.getString( "TP_LADO" ) == null ? "" : query.getString( "TP_LADO" ) )
						.put( "scriptAoEntrar", query.getString( "TX_SCRIPT_ON_FOCUS" ) == null ? "" : query.getString( "TX_SCRIPT_ON_FOCUS" ) )
						.put( "scriptAoMudar", query.getString( "TX_SCRIPT_ON_CHANGE" ) == null ? "" : query.getString( "TX_SCRIPT_ON_CHANGE" ) )
						.put( "scriptAoSair", query.getString( "TX_SCRIPT_ON_BLUR" ) == null ? "" : query.getString( "TX_SCRIPT_ON_BLUR" ) )
						.put( "condicao", query.getString( "JS_CONDICAO" ) == null ? JSONObject.NULL : new JSONObject( query.getString( "JS_CONDICAO" ) ) );
					formulario.getJSONArray( "campos" ).put( campo );
					if( idElemento == null ) formulario.getJSONArray( "itens" ).put( new JSONObject().put( "tipo", "campo" ).put( "idVariavel", campo.getString( "idVariavel" ) ).put( "campo", campo ).put( "ordem", ordem ) );
				} while ( query.next() );
			}
		}
	}

	private void carregarElementos( Conexao conexao, JSONObject formulario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_ELEMENTO, TP_ELEMENTO, NR_ORDEM, DS_TITULO, TX_CONTEUDO, TP_DIVISAO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ? order by NR_ORDEM" ) ) {
			consulta.setObject( 1, UUID.fromString( formulario.getString( "id" ) ) );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while ( linhas.next() ) {
					JSONObject item = new JSONObject().put( "tipo", linhas.getString( 2 ) ).put( "id", linhas.getString( 1 ) )
						.put( "ordem", linhas.getInt( 3 ) ).put( "titulo", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
						.put( "conteudo", linhas.getString( 5 ) == null ? "" : linhas.getString( 5 ) );
					if( "C".equals( linhas.getString( 2 ) ) ) {
						item.put( "divisao", linhas.getString( 6 ) );
						for( int indice = 0; indice < formulario.getJSONArray( "campos" ).length(); indice++ ) {
							JSONObject campo = formulario.getJSONArray( "campos" ).getJSONObject( indice );
							if( !linhas.getString( 1 ).equals( campo.optString( "idElemento" ) ) ) continue;
							JSONObject aninhado = new JSONObject().put( "tipo", "campo" ).put( "idVariavel", campo.getString( "idVariavel" ) ).put( "campo", campo );
							item.put( "E".equals( campo.optString( "lado" ) ) ? "esquerda" : "direita", aninhado );
						}
					}
					formulario.getJSONArray( "itens" ).put( item );
				}
			}
		}
		JSONArray itens = formulario.getJSONArray( "itens" );
		List<JSONObject> ordenados = new ArrayList<>();
		for( int i = 0; i < itens.length(); i++ ) ordenados.add( itens.getJSONObject( i ) );
		ordenados.sort( ( a, b ) -> Integer.compare( a.optInt( "ordem" ), b.optInt( "ordem" ) ) );
		JSONArray resultado = new JSONArray();
		for( JSONObject item : ordenados ) resultado.put( item );
		formulario.put( "itens", resultado );
	}

	void exigirCriador( AutenticacaoLocalService.Usuario usuario ) throws ArgousFormsApiException {

		if( !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode criar Protocolos." );
		}
	}
}
