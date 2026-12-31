package br.com.argousForms.processos;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import jakarta.servlet.ServletContext;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.util.Matrix;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.documentos.MongoArmazenamento;
import br.com.argousForms.documentos.DocumentosService;
import br.com.argousForms.model.negocio.docs.ArquivoNegocio;
import br.com.argousForms.model.negocio.docs.ArquivoVersaoNegocio;
import br.com.argousForms.model.negocio.docs.PastaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoDocumentoNegocio;
import br.com.argousForms.model.persistencia.docs.Arquivo;
import br.com.argousForms.model.persistencia.docs.ArquivoVersao;
import br.com.argousForms.model.persistencia.docs.Pasta;
import br.com.argousForms.model.persistencia.processos.ProcessoDocumento;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

/** Gera e registra os PDFs da etapa dentro da transação da finalização. */
public final class DocumentoPdfProcessoService {

	private record Modelo( UUID idVersao, UUID idDocumento, UUID idArquivoModelo, String tipo, String codigo, String titulo, String classificacao,
		long tamanhoOrigem, Integer diasVencimento ) {}
	private record AnexoJuntado( UUID idAnexo, UUID idArquivoVersao, int ordem, String hash, String tipo ) {}

	public byte[] previsualizar( AutenticacaoLocalService.Usuario usuario, ServletContext contexto, UUID idProcesso, UUID idModelo ) throws Exception {

		new ProcessosService().exigirParticipante( usuario, idProcesso );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idVersao;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_VERSAO from Processos.PROCESSOS where ID_PROCESSO = ?" ) ) {
				consulta.setObject( 1, idProcesso );
				try ( ResultSet linha = consulta.executeQuery() ) {
					if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROCESSO_NAO_ENCONTRADO", "Processo não encontrado." );
					idVersao = linha.getObject( 1, UUID.class );
				}
			}
			Modelo modelo = modelo( conexao, idVersao, idModelo );
			int limite = limiteBytes( conexao );
			if( modelo.tamanhoOrigem() > limite ) throw new ArgousFormsApiException( 409, "MODELO_PDF_EXTENSO", "O modelo excede o limite da instituição." );
			try ( MongoArmazenamento mongo = new MongoArmazenamento( contexto ) ) {
				ByteArrayOutputStream origem = new ByteArrayOutputStream();
				mongo.baixar( modelo.idArquivoModelo(), origem );
				if( origem.size() > limite ) throw new ArgousFormsApiException( 409, "MODELO_PDF_EXTENSO", "O modelo excede o limite da instituição." );
				byte[] pdf = "W".equals( modelo.tipo() )
					? new WordPdfConversor().converter( new br.com.argousForms.protocolos.DocxMarcadores().preencher( origem.toByteArray(), marcasWord( conexao, idProcesso, idVersao, idModelo ) ), conexao, mongo )
					: new PdfProcessoRenderer().gerar( origem.toByteArray(), campos( conexao, idProcesso, idVersao, idModelo ) );
				return marcarPrevia( juntarAnexos( conexao, mongo, idProcesso, modelo.idDocumento(), pdf, limite, null ), limite );
			}
		}
	}

	private byte[] marcarPrevia( byte[] pdf, int limite ) throws Exception {

		if( pdf.length > limite ) throw new ArgousFormsApiException( 409, "PDF_EXTENSO", "A prévia excede o limite da instituição." );
		try ( PDDocument documento = Loader.loadPDF( pdf ) ) {
			PDType1Font fonte = new PDType1Font( Standard14Fonts.FontName.HELVETICA_BOLD );
			for( PDPage pagina : documento.getPages() ) {
				float largura = pagina.getCropBox().getWidth();
				float altura = pagina.getCropBox().getHeight();
				try ( PDPageContentStream conteudo = new PDPageContentStream( documento, pagina, PDPageContentStream.AppendMode.APPEND, true, true ) ) {
					conteudo.setNonStrokingColor( 0.75f, 0.75f, 0.75f );
					conteudo.beginText();
					conteudo.setFont( fonte, 24 );
					conteudo.setTextMatrix( Matrix.getRotateInstance( Math.toRadians( 35 ), largura * 0.18f, altura * 0.35f ) );
					conteudo.showText( "Via provisória" );
					conteudo.endText();
				}
			}
			ByteArrayOutputStream destino = new ByteArrayOutputStream();
			documento.save( destino );
			if( destino.size() > limite ) throw new ArgousFormsApiException( 409, "PDF_EXTENSO", "A prévia excede o limite da instituição." );
			return destino.toByteArray();
		}
	}

	public void gerar( Conexao conexao, MongoArmazenamento mongo, ServletContext contexto, UUID idUsuario, UUID idProcesso, UUID idEtapa,
		UUID idVersaoProtocolo, JSONArray documentos, List<UUID> enviados ) throws Exception {

		if( documentos.length() == 0 ) return;
		UUID pasta = pastaProcesso( conexao, idProcesso, idVersaoProtocolo, idUsuario );
		int limite = limiteBytes( conexao );
		PdfProcessoRenderer renderer = new PdfProcessoRenderer();
		for( int i = 0; i < documentos.length(); i++ ) {
			UUID idModelo = UUID.fromString( documentos.getString( i ) );
			Modelo modelo = modelo( conexao, idVersaoProtocolo, idModelo );
			if( modelo.tamanhoOrigem() > limite ) throw new ArgousFormsApiException( 409, "MODELO_PDF_EXTENSO", "O PDF de origem excede o limite de arquivos da instituição." );
			ByteArrayOutputStream origem = new ByteArrayOutputStream();
			mongo.baixar( modelo.idArquivoModelo(), origem );
			if( origem.size() > limite ) throw new ArgousFormsApiException( 409, "MODELO_PDF_EXTENSO", "O PDF de origem excede o limite de arquivos da instituição." );
			byte[] conteudo = "W".equals( modelo.tipo() )
				? new WordPdfConversor().converter( new br.com.argousForms.protocolos.DocxMarcadores().preencher( origem.toByteArray(), marcasWord( conexao, idProcesso, idVersaoProtocolo, idModelo ) ), conexao, mongo )
				: renderer.gerar( origem.toByteArray(), campos( conexao, idProcesso, idVersaoProtocolo, idModelo ) );
			JSONArray juntados = new JSONArray();
			conteudo = juntarAnexos( conexao, mongo, idProcesso, modelo.idDocumento(), conteudo, limite, juntados );
			String verificacao = null;
			if( temAssinaturas( conexao, modelo.idVersao() ) ) {
				verificacao = UUID.randomUUID().toString().replace( "-", "" );
				conteudo = new PaginaRegistroAssinaturas().anexar( conexao, conteudo, idProcesso, modelo.idVersao(), verificacao,
					(String) contexto.getAttribute( "argousforms.urlBasePublica" ) );
			}
			if( conteudo.length > limite ) throw new ArgousFormsApiException( 409, "PDF_EXTENSO", "O PDF gerado excede o limite de arquivos da instituição." );
			registrar( conexao, mongo, idUsuario, idProcesso, idEtapa, pasta, modelo, conteudo, juntados, enviados, verificacao );
		}
	}

	private boolean temAssinaturas( Conexao conexao, UUID idModelo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? limit 1" ) ) {
			consulta.setObject( 1, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) { return linha.next(); }
		}
	}

	private Modelo modelo( Conexao conexao, UUID idVersaoProtocolo, UUID idModelo ) throws Exception {

		String sql = "select coalesce(pdf.ID_ARQUIVO_MODELO_PDF, word.ID_ARQUIVO_MODELO_DOCX), v.TP_MODELO, d.CD_DOCUMENTO, d.DS_TITULO, a.TP_CLASSIFICACAO, av.NR_TAMANHO_BYTES, v.NR_DIAS_VENCIMENTO, d.ID_PROTOCOLO_DOCUMENTO "
			+ "from Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd "
			+ "join Processos.PROTOCOLO_DOCUMENTO_VERSOES v on v.ID_PROTOCOLO_DOCUMENTO_VERSAO = vd.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Processos.PROTOCOLO_DOCUMENTOS d on d.ID_PROTOCOLO_DOCUMENTO = vd.ID_PROTOCOLO_DOCUMENTO "
			+ "left join Processos.PROTOCOLO_DOCUMENTO_PDF pdf on pdf.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "left join Processos.PROTOCOLO_DOCUMENTO_DOCX word on word.ID_PROTOCOLO_DOCUMENTO_VERSAO = v.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = coalesce(pdf.ID_ARQUIVO_MODELO_PDF, word.ID_ARQUIVO_MODELO_DOCX) "
			+ "join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO "
			+ "where vd.ID_PROTOCOLO_VERSAO = ? and vd.ID_PROTOCOLO_DOCUMENTO_VERSAO = ? and v.TP_MODELO in ('P', 'W')";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersaoProtocolo );
			consulta.setObject( 2, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "MODELO_PDF_INVALIDO", "O documento configurado não é um PDF desta versão do Protocolo." );
				return new Modelo( idModelo, linha.getObject( 8, UUID.class ), linha.getObject( 1, UUID.class ), linha.getString( 2 ), linha.getString( 3 ), linha.getString( 4 ), linha.getString( 5 ),
					linha.getLong( 6 ), linha.getObject( 7 ) == null ? null : linha.getInt( 7 ) );
			}
		}
	}

	String dadosAssinatura( Conexao conexao, UUID idProcesso, UUID idVersao, UUID idModelo ) throws Exception {

		TreeMap<String, String> valores = new TreeMap<>();
		String formato = FormatoDataInstituicao.consultar( conexao );
		String sqlPdf = "select ID_PDF_CAMPO, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by ID_PDF_CAMPO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sqlPdf ) ) {
			consulta.setObject( 1, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					UUID idVariavel = linha.getObject( 2, UUID.class );
					Integer idAtributo = (Integer) linha.getObject( 3 );
					String valor = idVariavel != null ? valorVariavel( conexao, idProcesso, idVersao, idVariavel, null, formato )
						: idAtributo == null ? "" : valorInstituicao( conexao, idAtributo );
					valores.put( "pdf:" + linha.getObject( 1, UUID.class ), valor );
				}
			}
		}
		String sqlWord = "select DS_MARCA, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by DS_MARCA";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sqlWord ) ) {
			consulta.setObject( 1, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					UUID idVariavel = linha.getObject( 2, UUID.class );
					Integer idAtributo = (Integer) linha.getObject( 3 );
					String valor = idVariavel != null ? valorVariavel( conexao, idProcesso, idVersao, idVariavel, null, formato )
						: idAtributo == null ? "" : valorInstituicao( conexao, idAtributo );
					valores.put( "word:" + linha.getString( 1 ), valor );
				}
			}
		}
		StringBuilder json = new StringBuilder( "{\"versao\":1,\"aceiteAviso\":\"v1\",\"campos\":{" );
		boolean primeiro = true;
		for( Map.Entry<String, String> item : valores.entrySet() ) {
			if( !primeiro ) json.append( ',' );
			json.append( textoJson( item.getKey() ) ).append( ':' ).append( textoJson( item.getValue() ) );
			primeiro = false;
		}
		return json.append( "}}" ).toString();
	}

	private String textoJson( String valor ) {

		if( valor == null ) valor = "";
		StringBuilder json = new StringBuilder( "\"" );
		for( int indice = 0; indice < valor.length(); indice++ ) {
			char letra = valor.charAt( indice );
			switch( letra ) {
				case '"' -> json.append( "\\\"" );
				case '\\' -> json.append( "\\\\" );
				case '\n' -> json.append( "\\n" );
				case '\r' -> json.append( "\\r" );
				case '\t' -> json.append( "\\t" );
				default -> {
					if( letra < 0x20 ) json.append( String.format( "\\u%04x", (int) letra ) );
					else json.append( letra );
				}
			}
		}
		return json.append( '"' ).toString();
	}

	private List<PdfProcessoRenderer.Campo> campos( Conexao conexao, UUID idProcesso, UUID idVersao, UUID idModelo ) throws Exception {

		List<PdfProcessoRenderer.Campo> campos = new ArrayList<>();
		String formatoData = FormatoDataInstituicao.consultar( conexao );
		String sql = "select ID_VARIAVEL, ID_ATRIBUTO, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO, DS_CAMPO_PDF, ID_ASSINATURA "
			+ "from Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by NR_PAGINA, ID_PDF_CAMPO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					UUID idVariavel = linha.getObject( "ID_VARIAVEL", UUID.class );
					UUID idAssinatura = linha.getObject( "ID_ASSINATURA", UUID.class );
					if( idVariavel == null && linha.getObject( "ID_ATRIBUTO" ) == null && idAssinatura == null ) throw new ArgousFormsApiException( 409, "CAMPO_PDF_SEM_ORIGEM", "O modelo PDF possui um espaço sem campo ligado." );
					JSONObject apresentacao = new JSONObject( linha.getString( "JS_APRESENTACAO" ) );
					String valor = idAssinatura != null ? valorAssinatura( conexao, idProcesso, idAssinatura, apresentacao, formatoData )
						: idVariavel == null ? valorInstituicao( conexao, linha.getInt( "ID_ATRIBUTO" ) )
						: valorVariavel( conexao, idProcesso, idVersao, idVariavel, apresentacao, formatoData );
					if( idAssinatura != null ) apresentacao.put( "_fonteAssinatura", true );
					campos.add( new PdfProcessoRenderer.Campo( linha.getInt( "NR_PAGINA" ), linha.getFloat( "VL_POS_X" ),
						linha.getFloat( "VL_POS_Y" ), linha.getFloat( "VL_LARGURA" ), linha.getFloat( "VL_ALTURA" ),
						valor, apresentacao, linha.getString( "DS_CAMPO_PDF" ) ) );
				}
			}
		}
		return campos;
	}

	private Map<String, String> marcasWord( Conexao conexao, UUID idProcesso, UUID idVersao, UUID idModelo ) throws Exception {

		Map<String, String> valores = new LinkedHashMap<>();
		String formatoData = FormatoDataInstituicao.consultar( conexao );
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DS_MARCA, ID_VARIAVEL, ID_ATRIBUTO from Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS where ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idModelo );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) {
					UUID idVariavel = linhas.getObject( "ID_VARIAVEL", UUID.class );
					Integer idAtributo = linhas.getObject( "ID_ATRIBUTO", Integer.class );
					if( idVariavel == null && idAtributo == null ) throw new ArgousFormsApiException( 409, "MARCA_WORD_SEM_ORIGEM", "O Word possui marca sem campo ligado: " + linhas.getString( "DS_MARCA" ) );
					String valor = idVariavel == null ? valorInstituicao( conexao, idAtributo ) : valorVariavel( conexao, idProcesso, idVersao, idVariavel, null, formatoData );
					valores.put( linhas.getString( "DS_MARCA" ), valor );
				}
			}
		}
		return valores;
	}

	String valorInstituicao( Conexao conexao, int idAtributo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select VL_ATRIBUTO from Cadastro.VARIAVEIS_INSTITUICAO where ID_ATRIBUTO = ? and TP_ATRIBUTO = 'V' and DT_INVALIDACAO is null" ) ) {
			consulta.setInt( 1, idAtributo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "VARIAVEL_INSTITUICAO_AUSENTE", "Uma variável da instituição usada pelo PDF não está disponível." );
				return linha.getString( 1 );
			}
		}
	}

	String valorVariavel( Conexao conexao, UUID idProcesso, UUID idVersao, UUID idVariavel, JSONObject apresentacao, String formatoData ) throws Exception {

		String sql = "select x.TP_DADO, vv.JS_DEFINICAO, atual.ID_PROCESSO_ETAPA, valor.VL_TEXTO, valor.VL_INTEIRO, valor.VL_DECIMAL, "
			+ "valor.CD_MOEDA, valor.CD_VALOR_MONETARIO, valor.VL_BOOLEANO, valor.CD_OPCAO, valor.VL_DATA, valor.VL_HORA, valor.VL_DATA_HORA "
			+ "from Processos.PROTOCOLO_VARIAVEIS x join Processos.PROTOCOLO_VERSAO_VARIAVEIS pv "
			+ "on pv.ID_VARIAVEL = x.ID_VARIAVEL and pv.ID_PROTOCOLO_VERSAO = ? "
			+ "join Processos.PROTOCOLO_VARIAVEL_VERSOES vv on vv.ID_VARIAVEL = x.ID_VARIAVEL and vv.NR_VERSAO = pv.NR_VERSAO "
			+ "left join Processos.PROCESSO_VARIAVEIS_ATUAIS atual on atual.ID_PROCESSO = ? and atual.ID_VARIAVEL = x.ID_VARIAVEL "
			+ "left join Processos.PROCESSO_VARIAVEL_VALORES valor on valor.ID_PROCESSO_ETAPA = atual.ID_PROCESSO_ETAPA "
			+ "and valor.ID_VARIAVEL = x.ID_VARIAVEL where x.ID_VARIAVEL = ?";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			consulta.setObject( 2, idProcesso );
			consulta.setObject( 3, idVariavel );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "VARIAVEL_MODELO_INVALIDA", "Uma variável do PDF não pertence à versão do Protocolo." );
				String tipo = linha.getString( "TP_DADO" );
				String valor = switch( tipo ) {
					case "S" -> linha.getString( "VL_TEXTO" );
					case "I" -> linha.getString( "VL_INTEIRO" );
					case "R" -> linha.getString( "VL_DECIMAL" );
					case "M" -> linha.getString( "CD_MOEDA" );
					case "V" -> linha.getString( "CD_MOEDA" ) == null ? null : linha.getString( "CD_MOEDA" ) + " " + linha.getString( "CD_VALOR_MONETARIO" );
					case "B" -> linha.getObject( "VL_BOOLEANO" ) == null ? null : linha.getBoolean( "VL_BOOLEANO" ) ? "Sim" : "Não";
					case "O" -> linha.getString( "CD_OPCAO" ) == null ? null :
						br.com.argousForms.protocolos.OpcoesVariavel.rotulo( new JSONObject( linha.getString( "JS_DEFINICAO" ) ), linha.getString( "CD_OPCAO" ) );
					case "C" -> br.com.argousForms.protocolos.OpcoesVariavel.rotulos( new JSONObject( linha.getString( "JS_DEFINICAO" ) ),
						opcoesVariavel( conexao, linha.getObject( "ID_PROCESSO_ETAPA", UUID.class ), idVariavel ) );
					case "D" -> FormatoDataInstituicao.formatar( linha.getString( "VL_DATA" ), formatoData );
					case "H" -> linha.getString( "VL_HORA" );
					case "T" -> linha.getString( "VL_DATA_HORA" );
					default -> null;
				};
				if( apresentacao != null && apresentacao.has( "conteudo" ) ) {
					Object bruto = switch( tipo ) {
						case "B" -> linha.getObject( "VL_BOOLEANO" ) == null ? null : linha.getBoolean( "VL_BOOLEANO" ) ? "S" : "N";
						case "O" -> linha.getString( "CD_OPCAO" );
						case "C" -> opcoesVariavel( conexao, linha.getObject( "ID_PROCESSO_ETAPA", UUID.class ), idVariavel );
						default -> null;
					};
					return ConteudoEspacoDocumento.apresentar( valor, bruto, apresentacao );
				}
				if( valor == null ) return "";
				if( "S".equals( tipo ) ) {
					JSONObject definicao = new JSONObject( linha.getString( "JS_DEFINICAO" ) );
					valor = formatarMascara( valor, definicao.optJSONObject( "texto" ) );
				}
				return valor;
			}
		}
	}

	private String valorAssinatura( Conexao conexao, UUID idProcesso, UUID idAssinatura, JSONObject apresentacao, String formatoData ) throws Exception {

		String sql = "select DS_EXTENSO, DS_RUBRICA, DS_NOME_ASSINANTE, DT_ASSINATURA, CD_FONTE "
			+ "from Processos.PROCESSO_ASSINATURAS where ID_PROCESSO = ? and ID_ASSINATURA = ? and DT_INVALIDACAO is null";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idAssinatura );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) return "";
				String fonte = linha.getString( "CD_FONTE" );
				FontesAssinatura.exigir( fonte );
				apresentacao.put( "_codigoFonteAssinatura", fonte );
				LocalDate data = linha.getTimestamp( "DT_ASSINATURA" ).toInstant().atZone( java.time.ZoneOffset.UTC ).toLocalDate();
				return montarValorAssinatura( linha.getString( "DS_EXTENSO" ), linha.getString( "DS_RUBRICA" ),
					linha.getString( "DS_NOME_ASSINANTE" ), data, apresentacao, formatoData );
			}
		}
	}

	public static String montarValorAssinatura( String extenso, String rubrica, String nome, LocalDate data, JSONObject apresentacao, String formatoData ) throws Exception {

		StringBuilder valor = new StringBuilder( "rubrica".equals( apresentacao.optString( "forma", "extenso" ) ) ? rubrica : extenso );
		if( apresentacao.optBoolean( "data" ) ) valor.append( '\n' ).append( FormatoDataInstituicao.formatar( data.toString(), formatoData ) );
		if( apresentacao.optBoolean( "nome" ) ) valor.append( '\n' ).append( nome );
		return valor.toString();
	}

	private List<String> opcoesVariavel( Conexao conexao, UUID idEtapa, UUID idVariavel ) throws Exception {

		List<String> opcoes = new ArrayList<>();
		if( idEtapa == null ) return opcoes;
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_OPCAO from Processos.PROCESSO_VARIAVEL_OPCOES where ID_PROCESSO_ETAPA = ? and ID_VARIAVEL = ?" ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVariavel );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) opcoes.add( linhas.getString( 1 ) ); }
		}
		return opcoes;
	}

	public static String formatarMascara( String valor, JSONObject texto ) {

		String mascara = texto == null ? "" : texto.optString( "mascara", "" );
		if( mascara.isEmpty() ) return valor;
		StringBuilder resultado = new StringBuilder();
		int indice = 0;
		boolean escape = false;
		for( int i = 0; i < mascara.length() && indice < valor.length(); i++ ) {
			char atual = mascara.charAt( i );
			if( escape ) { resultado.append( atual ); escape = false; }
			else if( atual == '\\' ) escape = true;
			else if( "aAdD09#*".indexOf( atual ) >= 0 ) resultado.append( valor.charAt( indice++ ) );
			else resultado.append( atual );
		}
		return resultado.toString();
	}

	UUID pastaProcesso( Conexao conexao, UUID idProcesso, UUID idVersao, UUID idUsuario ) throws Exception {

		UUID pastaProtocolo;
		String sql = "select p.ID_PASTA from Processos.PROTOCOLOS p join Processos.PROTOCOLO_VERSOES v "
			+ "on v.ID_PROTOCOLO = p.ID_PROTOCOLO where v.ID_PROTOCOLO_VERSAO = ? for update of p";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() || (pastaProtocolo = linha.getObject( 1, UUID.class )) == null ) {
					throw new ArgousFormsApiException( 409, "PASTA_PROTOCOLO_AUSENTE", "O Protocolo não possui pasta de documentos." );
				}
			}
		}
		UUID pastaProcessos = subpasta( conexao, pastaProtocolo, "Processos", idUsuario );
		return subpasta( conexao, pastaProcessos, idProcesso.toString(), idUsuario );
	}

	UUID subpasta( Conexao conexao, UUID pai, String nome, UUID idUsuario ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select ID_PASTA from Docs.PASTAS where ID_PASTA_PAI = ? and DS_NOME = ? and DT_LIXEIRA is null and DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, pai );
			consulta.setString( 2, nome );
			try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) return linha.getObject( 1, UUID.class ); }
		}
		Pasta pasta = new Pasta();
		pasta.setIdPastaPai( pai );
		pasta.setDsNome( nome );
		pasta.setIdUsuarioCriou( idUsuario );
		QtData agora = new QtData( Instant.now().toEpochMilli() );
		pasta.setDtInclusao( agora );
		pasta.setDtAlteracao( agora );
		new PastaNegocio( conexao, pasta ).insere();
		return pasta.getIdPasta();
	}

	private int limiteBytes( Conexao conexao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select NR_TAMANHO_MAXIMO_ARQUIVO_BYTES from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" );
			ResultSet linha = consulta.executeQuery() ) {
			if( !linha.next() ) throw new ArgousFormsApiException( 503, "INSTITUICAO_AUSENTE", "A instituição não está configurada." );
			return ( int ) Math.min( linha.getLong( 1 ), Integer.MAX_VALUE );
		}
	}

	private void registrar( Conexao conexao, MongoArmazenamento mongo, UUID idUsuario, UUID idProcesso, UUID idEtapa,
		UUID idPasta, Modelo modelo, byte[] conteudo, JSONArray juntados, List<UUID> enviados, String verificacao ) throws Exception {

		int numero = proximaGeracao( conexao, idProcesso, modelo.idVersao() );
		String nome = modelo.codigo() + "-" + numero + ".pdf";
		Arquivo arquivo = new Arquivo();
		arquivo.setIdPasta( idPasta );
		arquivo.setDsNomeArquivo( nome );
		arquivo.setDsTitulo( modelo.titulo() );
		arquivo.setTpClassificacao( modelo.classificacao() );
		arquivo.setCdContentType( "application/pdf" );
		Instant instanteCriacao = Instant.now();
		QtData agora = new QtData( instanteCriacao.toEpochMilli() );
		arquivo.setDtInclusao( agora );
		arquivo.setDtAlteracao( agora );
		if( modelo.diasVencimento() != null ) {
			arquivo.setDtVencimento( new QtData( instanteCriacao.plus( modelo.diasVencimento(), ChronoUnit.DAYS ).toEpochMilli() ) );
		}
		new ArquivoNegocio( conexao, arquivo ).insere();

		ArquivoVersao versao = new ArquivoVersao();
		versao.setIdArquivo( arquivo.getIdArquivo() );
		versao.setIdUsuarioIncluiu( idUsuario );
		versao.setNrVersao( 1 );
		versao.setNrTamanhoBytes( (long) conteudo.length );
		versao.setCdHashSha256( sha256( conteudo ) );
		versao.setTpOrigem( "P" );
		versao.setDtInclusao( agora );
		new ArquivoVersaoNegocio( conexao, versao ).insere();

		ProcessoDocumento documento = new ProcessoDocumento();
		documento.setIdProcesso( idProcesso );
		documento.setIdProtocoloDocumentoVersao( modelo.idVersao() );
		documento.setIdProcessoEtapa( idEtapa );
		documento.setIdArquivoVersao( versao.getIdArquivoVersao() );
		documento.setNrGeracao( numero );
		documento.setTpSituacao( "P" );
		documento.setDtGeracao( agora );
		documento.setDtPublicacao( agora );
		if( verificacao != null ) documento.setCdVerificacao( verificacao );
		if( juntados.length() > 0 ) documento.setJsAnexosJuntados( juntados.toString() );
		new ProcessoDocumentoNegocio( conexao, documento ).insere();

		mongo.enviar( arquivo.getIdArquivo(), versao.getIdArquivoVersao(), nome, modelo.titulo(), "application/pdf", new ByteArrayInputStream( conteudo ) );
		enviados.add( versao.getIdArquivoVersao() );
	}

	private int proximaGeracao( Conexao conexao, UUID idProcesso, UUID idModelo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement(
			"select coalesce(max(NR_GERACAO), 0) + 1 from Processos.PROCESSO_DOCUMENTO where ID_PROCESSO = ? and ID_PROTOCOLO_DOCUMENTO_VERSAO = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) { linha.next(); return linha.getInt( 1 ); }
		}
	}

	private byte[] juntarAnexos( Conexao conexao, MongoArmazenamento mongo, UUID idProcesso, UUID idDocumento,
		byte[] original, int limite, JSONArray historico ) throws Exception {

		String sql = "select da.ID_PROCESSO_ANEXO, pa.ID_ARQUIVO_VERSAO, da.NR_ORDEM, av.CD_HASH_SHA256, a.CD_CONTENT_TYPE "
			+ "from Processos.PROCESSO_DOCUMENTO_ANEXOS da join Processos.PROCESSO_ANEXOS pa on pa.ID_PROCESSO_ANEXO = da.ID_PROCESSO_ANEXO "
			+ "join Processos.PROCESSO_FORUM m on m.ID_MENSAGEM = pa.ID_MENSAGEM "
			+ "join Docs.ARQUIVO_VERSOES av on av.ID_ARQUIVO_VERSAO = pa.ID_ARQUIVO_VERSAO "
			+ "join Docs.ARQUIVOS a on a.ID_ARQUIVO = av.ID_ARQUIVO "
			+ "where m.ID_PROCESSO = ? and da.ID_PROTOCOLO_DOCUMENTO = ? order by da.NR_ORDEM";
		List<AnexoJuntado> anexos = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idDocumento );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) anexos.add( new AnexoJuntado( linhas.getObject( 1, UUID.class ), linhas.getObject( 2, UUID.class ),
					linhas.getInt( 3 ), linhas.getString( 4 ), linhas.getString( 5 ) ) );
			}
		}
		if( anexos.isEmpty() ) return original;
		try ( PDDocument documento = Loader.loadPDF( original ) ) {
			for( AnexoJuntado anexo : anexos ) {
				if( !List.of( "application/pdf", "image/png", "image/jpeg" ).contains( anexo.tipo() ) ) throw new ArgousFormsApiException( 409, "ANEXO_INVALIDO", "Um anexo selecionado não é PDF ou imagem." );
				ByteArrayOutputStream bytes = new ByteArrayOutputStream();
				mongo.baixar( anexo.idArquivoVersao(), bytes );
				if( bytes.size() > limite || !sha256( bytes.toByteArray() ).equalsIgnoreCase( anexo.hash() ) ) throw new ArgousFormsApiException( 409, "ANEXO_INVALIDO", "O anexo não corresponde ao arquivo registrado." );
				if( "application/pdf".equals( anexo.tipo() ) ) {
					try ( PDDocument pdf = Loader.loadPDF( bytes.toByteArray() ) ) {
						for( PDPage pagina : pdf.getPages() ) documento.importPage( pagina );
					}
				} else {
					PDImageXObject imagem = PDImageXObject.createFromByteArray( documento, bytes.toByteArray(), "anexo" );
					PDPage pagina = new PDPage( PDRectangle.A4 );
					documento.addPage( pagina );
					float escala = Math.min( ( PDRectangle.A4.getWidth() - 48 ) / imagem.getWidth(), ( PDRectangle.A4.getHeight() - 48 ) / imagem.getHeight() );
					try ( PDPageContentStream conteudo = new PDPageContentStream( documento, pagina ) ) {
						conteudo.drawImage( imagem, ( PDRectangle.A4.getWidth() - imagem.getWidth() * escala ) / 2,
							( PDRectangle.A4.getHeight() - imagem.getHeight() * escala ) / 2, imagem.getWidth() * escala, imagem.getHeight() * escala );
					}
				}
				if( historico != null ) historico.put( new JSONObject().put( "idAnexo", anexo.idAnexo().toString() ).put( "ordem", anexo.ordem() ).put( "hash", anexo.hash() ) );
			}
			ByteArrayOutputStream saida = new ByteArrayOutputStream();
			documento.save( saida );
			if( saida.size() > limite ) throw new ArgousFormsApiException( 409, "PDF_EXTENSO", "O documento com anexos excede o limite da instituição." );
			return saida.toByteArray();
		}
	}

	private String sha256( byte[] conteudo ) throws Exception {

		byte[] hash = MessageDigest.getInstance( "SHA-256" ).digest( conteudo );
		StringBuilder resultado = new StringBuilder( hash.length * 2 );
		for( byte valor : hash ) resultado.append( String.format( "%02x", valor & 0xff ) );
		return resultado.toString();
	}
}
