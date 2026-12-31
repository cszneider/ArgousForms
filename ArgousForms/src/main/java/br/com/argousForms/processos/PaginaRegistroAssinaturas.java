package br.com.argousForms.processos;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import br.com.argousForms.api.ArgousFormsApiException;
import quatro.sql.Conexao;

final class PaginaRegistroAssinaturas {

	static final String TEXTO_LEGAL = "Assinado eletronicamente no ArgousForms, sem certificado ICP-Brasil, por meio aceito pelas partes (MP nº 2.200-2/2001, art. 10, § 2º). Integridade verificável pelo QR code ou URL. Data e hora registradas via OpenTimestamps, que não equivale ao carimbo do tempo da ICP-Brasil, não comprova autoria e depende da aceitação das partes.";
	private record Assinatura( String rotulo, String nome, String cpf, String extenso, String rubrica, String fonte,
		String nivel, String carimbo, java.time.Instant data, java.time.Instant confirmacao ) {}

	private static boolean urlBaseValida( String urlBase ) {

		if( urlBase == null ) return false;
		if( urlBase.startsWith( "https://" ) ) return true;
		if( !urlBase.startsWith( "http://" ) ) return false;

		try {
			String host = URI.create( urlBase ).getHost();
			return "localhost".equalsIgnoreCase( host ) || "127.0.0.1".equals( host );
		} catch ( IllegalArgumentException e ) {
			return false;
		}
	}

	byte[] anexar( Conexao conexao, byte[] original, UUID idProcesso, UUID idModelo, String verificacao, String urlBase ) throws Exception {

		List<Assinatura> assinaturas = consultar( conexao, idProcesso, idModelo );
		if( assinaturas.isEmpty() ) return original;
		if( !urlBaseValida( urlBase ) ) {
			throw new ArgousFormsApiException( 409, "URL_PUBLICA_AUSENTE", "Configure a URL pública HTTPS da instalação para emitir documentos assinados." );
		}
		String url = urlBase.replaceAll( "/+$", "" ) + "/verificar/" + verificacao;
		String hashOriginal = HexFormat.of().formatHex( MessageDigest.getInstance( "SHA-256" ).digest( original ) );
		ZoneId fuso = fuso( conexao );
		try ( PDDocument pdf = Loader.loadPDF( original ) ) {
			Map<String, PDFont> manuscritas = new HashMap<>();
			PDType1Font texto = new PDType1Font( Standard14Fonts.FontName.HELVETICA );
			PDType1Font titulo = new PDType1Font( Standard14Fonts.FontName.HELVETICA_BOLD );
			PDPage pagina = new PDPage( PDRectangle.A4 );
			pdf.addPage( pagina );
			int totalPaginas = pdf.getNumberOfPages();
			try ( PDPageContentStream conteudo = new PDPageContentStream( pdf, pagina ) ) {
				float y = 792;
				linha( conteudo, titulo, 17, 42, y, "Registro de assinaturas" );
				linha( conteudo, texto, 9, 450, y, "pág. " + totalPaginas + " de " + totalPaginas );
				y -= 24;
				linha( conteudo, texto, 10, 42, y, "Código de verificação: " + verificacao );
				y -= 20;
				linha( conteudo, texto, 9, 42, y, "URL: " + url );
				y -= 18;
				linha( conteudo, texto, 8, 42, y, "SHA-256 do documento sem esta página: " + hashOriginal );
				desenharQr( conteudo, url, 42, y - 124, 108 );
				y -= 148;
				linha( conteudo, titulo, 11, 42, y, "Assinaturas concluídas: " + assinaturas.size() + " de " + assinaturas.size() );
				y -= 24;
				for( Assinatura assinatura : assinaturas ) {
					if( y < 255 ) throw new ArgousFormsApiException( 409, "REGISTRO_EXTENSO", "Há assinaturas demais para a página de registro." );
					linha( conteudo, titulo, 10, 42, y, assinatura.rotulo() + " — " + assinatura.nome() + " (" + assinatura.cpf() + ")" );
					y -= 24;
					linha( conteudo, fonteManuscrita( pdf, manuscritas, assinatura.fonte() ), 21, 48, y, assinatura.extenso() );
					y -= 18;
					linha( conteudo, texto, 9, 48, y, data( assinatura.data(), fuso ) + " | nível " + assinatura.nivel()
						+ ( "T".equals( assinatura.nivel() ) ? " | carimbo: " + ( "C".equals( assinatura.carimbo() ) ? "confirmado " + data( assinatura.confirmacao(), fuso ) : "pendente" ) : "" ) );
					y -= 28;
				}
				y -= 4;
				linha( conteudo, titulo, 10, 42, y, "Como validar" );
				y -= 15;
				linha( conteudo, texto, 9, 42, y, "A via impressa pode ser alterada. Confira o arquivo original pela URL acima." );
				y -= 23;
				linha( conteudo, titulo, 10, 42, y, "Trilha resumida" );
				for( String evento : eventos( conexao, idProcesso, fuso ) ) {
					y -= 14;
					if( y < 120 ) break;
					linha( conteudo, texto, 8, 42, y, evento );
				}
				float legalY = 95;
				for( String parte : quebrar( texto, TEXTO_LEGAL, 8, 510 ) ) {
					linha( conteudo, texto, 8, 42, legalY, parte );
					legalY -= 11;
				}
			}
			ByteArrayOutputStream destino = new ByteArrayOutputStream();
			pdf.save( destino );
			return destino.toByteArray();
		}
	}

	private PDFont fonteManuscrita( PDDocument pdf, Map<String, PDFont> fontes, String codigo ) throws Exception {

		PDFont carregada = fontes.get( codigo );
		if( carregada != null ) return carregada;
		try ( InputStream arquivo = FontesAssinatura.abrir( codigo ) ) {
			PDFont fonte = PDType0Font.load( pdf, arquivo, true );
			fontes.put( codigo, fonte );
			return fonte;
		}
	}

	private List<Assinatura> consultar( Conexao conexao, UUID idProcesso, UUID idModelo ) throws Exception {

		List<Assinatura> itens = new ArrayList<>();
		String sql = "select a.DS_ROTULO, a.TP_NIVEL, pa.DS_NOME_ASSINANTE, pa.DS_EXTENSO, pa.DS_RUBRICA, pa.CD_FONTE, "
			+ "pa.DT_ASSINATURA, pa.TP_SITUACAO_CARIMBO, pa.DT_CONFIRMACAO_CARIMBO, ident.CD_IDENTIFICACAO "
			+ "from Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a "
			+ "left join Processos.PROCESSO_ASSINATURAS pa on pa.ID_ASSINATURA = a.ID_ASSINATURA and pa.ID_PROCESSO = ? and pa.DT_INVALIDACAO is null "
			+ "left join Cadastro.PESSOA_IDENTIFICACOES ident on ident.ID_PESSOA = pa.ID_PESSOA "
			+ "and ident.ID_TIPO_IDENTIFICACAO in (select ID_TIPO_IDENTIFICACAO from Cadastro.TIPOS_IDENTIFICACAO where CD_TIPO = 'CPF') "
			+ "where a.ID_PROTOCOLO_DOCUMENTO_VERSAO = ? order by a.NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			consulta.setObject( 2, idModelo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					if( linha.getString( "DS_NOME_ASSINANTE" ) == null ) throw new ArgousFormsApiException( 409, "ASSINATURA_PENDENTE", "O documento ainda possui uma assinatura pendente." );
					itens.add( new Assinatura( linha.getString( "DS_ROTULO" ), linha.getString( "DS_NOME_ASSINANTE" ), mascararCpf( linha.getString( "CD_IDENTIFICACAO" ) ),
						linha.getString( "DS_EXTENSO" ), linha.getString( "DS_RUBRICA" ), linha.getString( "CD_FONTE" ), linha.getString( "TP_NIVEL" ),
						linha.getString( "TP_SITUACAO_CARIMBO" ), linha.getTimestamp( "DT_ASSINATURA" ).toInstant(),
						linha.getTimestamp( "DT_CONFIRMACAO_CARIMBO" ) == null ? null : linha.getTimestamp( "DT_CONFIRMACAO_CARIMBO" ).toInstant() ) );
				}
			}
		}
		return itens;
	}

	private String mascararCpf( String cpf ) {

		String digitos = cpf == null ? "" : cpf.replaceAll( "\\D", "" );
		return digitos.length() == 11 ? "***." + digitos.substring( 3, 6 ) + "." + digitos.substring( 6, 9 ) + "-**" : "***.***.***-**";
	}

	private ZoneId fuso( Conexao conexao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_FUSO_HORARIO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
			return ZoneId.of( linha.next() ? linha.getString( 1 ) : "UTC" );
		}
	}

	private String data( java.time.Instant instante, ZoneId fuso ) {

		return instante == null ? "" : DateTimeFormatter.ofPattern( "dd/MM/yyyy HH:mm" ).format( instante.atZone( fuso ) );
	}

	private List<String> eventos( Conexao conexao, UUID idProcesso, ZoneId fuso ) throws Exception {

		List<String> trilha = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select DT_INICIO from Processos.PROCESSOS where ID_PROCESSO = ?" ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( linha.next() ) trilha.add( data( linha.getTimestamp( 1 ).toInstant(), fuso ) + " — processo iniciado" );
			}
		}
		String sql = "select pe.DT_FINALIZACAO, e.DS_TITULO from Processos.PROCESSO_ETAPAS pe "
			+ "join Processos.PROTOCOLOS_ETAPAS e on e.ID_PROTOCOLO_ETAPA = pe.ID_PROTOCOLO_ETAPA "
			+ "where pe.ID_PROCESSO = ? and pe.DT_FINALIZACAO is not null order by pe.DT_FINALIZACAO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idProcesso );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) trilha.add( data( linha.getTimestamp( 1 ).toInstant(), fuso ) + " — etapa concluída: " + linha.getString( 2 ) );
			}
		}
		return trilha;
	}

	private void linha( PDPageContentStream conteudo, org.apache.pdfbox.pdmodel.font.PDFont fonte, int tamanho, float x, float y, String texto ) throws Exception {

		conteudo.beginText();
		conteudo.setFont( fonte, tamanho );
		conteudo.newLineAtOffset( x, y );
		conteudo.showText( texto );
		conteudo.endText();
	}

	private List<String> quebrar( org.apache.pdfbox.pdmodel.font.PDFont fonte, String texto, int tamanho, float largura ) throws Exception {

		List<String> linhas = new ArrayList<>();
		String atual = "";
		for( String palavra : texto.split( " " ) ) {
			String candidata = atual.isEmpty() ? palavra : atual + " " + palavra;
			if( !atual.isEmpty() && fonte.getStringWidth( candidata ) * tamanho / 1000f > largura ) {
				linhas.add( atual );
				atual = palavra;
			} else atual = candidata;
		}
		if( !atual.isEmpty() ) linhas.add( atual );
		return linhas;
	}

	private void desenharQr( PDPageContentStream conteudo, String url, float x, float y, float tamanho ) throws Exception {

		BitMatrix matriz = new QRCodeWriter().encode( url, BarcodeFormat.QR_CODE, 45, 45 );
		float modulo = tamanho / matriz.getWidth();
		conteudo.setNonStrokingColor( 0f, 0f, 0f );
		for( int linha = 0; linha < matriz.getHeight(); linha++ ) {
			for( int coluna = 0; coluna < matriz.getWidth(); coluna++ ) {
				if( matriz.get( coluna, linha ) ) conteudo.addRect( x + coluna * modulo, y + ( matriz.getHeight() - 1 - linha ) * modulo, modulo, modulo );
			}
		}
		conteudo.fill();
	}
}
