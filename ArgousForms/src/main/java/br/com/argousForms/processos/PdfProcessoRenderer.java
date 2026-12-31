package br.com.argousForms.processos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDChoice;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;

/** Sobrepõe os valores do Processo aos campos de um modelo PDF publicado. */
public final class PdfProcessoRenderer {

	public record Campo( int pagina, float x, float y, float largura, float altura, String valor, JSONObject apresentacao, String campoPdf ) {}

	public byte[] gerar( byte[] origem, List<Campo> campos ) throws Exception {

		try ( PDDocument documento = Loader.loadPDF( origem ) ) {
			boolean preencherNativos = false;
			for( Campo campo : campos ) {
				if( campo.campoPdf() == null ) desenhar( documento, campo );
				else { preencherNativo( documento, campo ); preencherNativos = true; }
			}
			if( preencherNativos ) documento.getDocumentCatalog().getAcroForm().flatten();
			ByteArrayOutputStream destino = new ByteArrayOutputStream();
			documento.save( destino );
			return destino.toByteArray();
		}
	}

	private void preencherNativo( PDDocument documento, Campo campo ) throws Exception {

		PDAcroForm formulario = documento.getDocumentCatalog().getAcroForm();
		PDField destino = formulario == null ? null : formulario.getField( campo.campoPdf() );
		if( destino == null ) throw new ArgousFormsApiException( 409, "CAMPO_PDF_AUSENTE", "O campo " + campo.campoPdf() + " não existe no PDF de origem." );
		String valor = campo.valor() == null ? "" : campo.valor();
		if( destino instanceof PDCheckBox caixa ) {
			if( "true".equalsIgnoreCase( valor ) || "sim".equalsIgnoreCase( valor ) || "1".equals( valor ) ) caixa.check();
			else caixa.unCheck();
		} else if( destino instanceof PDChoice escolha ) {
			List<String> rotulos = escolha.getOptionsDisplayValues();
			List<String> codigos = escolha.getOptionsExportValues();
			int indice = rotulos.indexOf( valor );
			escolha.setValue( indice >= 0 && indice < codigos.size() ? codigos.get( indice ) : valor );
		} else destino.setValue( valor );
	}

	private void desenhar( PDDocument documento, Campo campo ) throws Exception {

		if( campo.pagina() < 1 || campo.pagina() > documento.getNumberOfPages() ) {
			throw new ArgousFormsApiException( 409, "PAGINA_MODELO_INVALIDA", "Um campo do modelo aponta para uma página inexistente." );
		}
		PDPage pagina = documento.getPage( campo.pagina() - 1 );
		if( pagina.getRotation() != 0 ) {
			throw new ArgousFormsApiException( 409, "PAGINA_ROTACIONADA", "A geração ainda não aceita páginas PDF rotacionadas." );
		}
		PDRectangle area = pagina.getCropBox();
		JSONObject estilo = campo.apresentacao() == null ? new JSONObject() : campo.apresentacao();
		float margemSuperior = (float) estilo.optDouble( "margemSuperior", 0 );
		float margemInferior = (float) estilo.optDouble( "margemInferior", 0 );
		float margemEsquerda = (float) estilo.optDouble( "margemEsquerda", 0 );
		float margemDireita = (float) estilo.optDouble( "margemDireita", 0 );
		float larguraInterna = campo.largura() - margemEsquerda - margemDireita;
		float alturaInterna = campo.altura() - margemSuperior - margemInferior;
		if( !Float.isFinite( larguraInterna ) || !Float.isFinite( alturaInterna ) || margemSuperior < 0 || margemInferior < 0
			|| margemEsquerda < 0 || margemDireita < 0 || larguraInterna <= 0 || alturaInterna <= 0 ) {
			throw new ArgousFormsApiException( 409, "MARGENS_PDF_SEM_ESPACO", "As margens não deixam espaço para o texto." );
		}
		float tamanho = (float) estilo.optDouble( "tamanho", 12 );
		if( !Float.isFinite( tamanho ) || tamanho <= 0 || campo.largura() <= 0 || campo.altura() <= 0 || campo.x() < 0 || campo.y() < 0
			|| campo.x() + campo.largura() > area.getWidth() + 0.01f || campo.y() + campo.altura() > area.getHeight() + 0.01f ) {
			throw new ArgousFormsApiException( 409, "CAMPO_MODELO_INVALIDO", "Um campo do modelo não cabe na página PDF." );
		}
		String valor = campo.valor() == null ? "" : campo.valor();
		if( "O".equals( estilo.optString( "fundo", "T" ) ) ) {
			float xFundo = area.getLowerLeftX() + campo.x();
			float yFundo = area.getUpperRightY() - campo.y() - campo.altura();
			try ( PDPageContentStream fundo = new PDPageContentStream( documento, pagina, PDPageContentStream.AppendMode.APPEND, true, true ) ) {
				fundo.setNonStrokingColor( 1f, 1f, 1f );
				fundo.addRect( xFundo, yFundo, campo.largura(), campo.altura() );
				fundo.fill();
			}
		}
		if( valor.isEmpty() ) return;
		PDFont fonte = fonte( documento, estilo );
		String excesso = estilo.optString( "excesso", "REDUZIR" );
		List<String> linhas = estilo.optBoolean( "_fonteAssinatura" ) ? List.of( valor.split( "\\R", -1 ) )
			: "QUEBRAR".equals( excesso ) ? quebrar( valor, fonte, tamanho, larguraInterna ) : List.of( valor.replace( '\r', ' ' ).replace( '\n', ' ' ) );
		if( "REDUZIR".equals( excesso ) ) {
			float minimo = Math.min( tamanho, 6f );
			while( tamanho > minimo && ( excedeLargura( fonte, linhas, tamanho, larguraInterna ) || tamanho * ( 1 + ( linhas.size() - 1 ) * 1.2f ) > alturaInterna ) ) {
				tamanho = Math.max( minimo, tamanho - 0.25f );
			}
		}

		int[] cor = cor( estilo.optString( "cor", "#000000" ) );
		float x = area.getLowerLeftX() + campo.x() + margemEsquerda;
		float topo = area.getUpperRightY() - campo.y() - margemSuperior;
		float entreLinhas = tamanho * 1.2f;
		float alturaTexto = tamanho + ( linhas.size() - 1 ) * entreLinhas;
		float deslocamento = switch( estilo.optString( "vertical", "B" ) ) {
			case "T" -> 0;
			case "B" -> Math.max( 0, alturaInterna - alturaTexto );
			default -> Math.max( 0, ( alturaInterna - alturaTexto ) / 2f );
		};
		try ( PDPageContentStream conteudo = new PDPageContentStream( documento, pagina, PDPageContentStream.AppendMode.APPEND, true, true ) ) {
			conteudo.addRect( x, topo - alturaInterna, larguraInterna, alturaInterna );
			conteudo.clip();
			conteudo.setNonStrokingColor( cor[ 0 ] / 255f, cor[ 1 ] / 255f, cor[ 2 ] / 255f );
			for( int indice = 0; indice < linhas.size(); indice++ ) {
				String linha = linhas.get( indice );
				if( linha.isEmpty() ) continue;
				float largura = largura( fonte, linha, tamanho );
				float alinhamento = switch( estilo.optString( "alinhamento", "E" ) ) {
					case "C" -> ( larguraInterna - largura ) / 2f;
					case "D" -> larguraInterna - largura;
					default -> 0;
				};
				float inicio = x + Math.max( 0, alinhamento );
				float y = topo - deslocamento - tamanho - indice * entreLinhas;
				conteudo.beginText();
				conteudo.setFont( fonte, tamanho );
				conteudo.newLineAtOffset( inicio, y );
				conteudo.showText( linha );
				conteudo.endText();
				if( estilo.optBoolean( "sublinhado" ) ) {
					conteudo.setStrokingColor( cor[ 0 ] / 255f, cor[ 1 ] / 255f, cor[ 2 ] / 255f );
					conteudo.setLineWidth( Math.max( 0.5f, tamanho / 18f ) );
					conteudo.moveTo( inicio, y - 1.5f );
					conteudo.lineTo( inicio + largura, y - 1.5f );
					conteudo.stroke();
				}
			}
		}
	}

	private float largura( PDFont fonte, String valor, float tamanho ) throws Exception {

		try { return fonte.getStringWidth( valor ) * tamanho / 1000f; }
		catch ( IllegalArgumentException | IOException e ) {
			throw new ArgousFormsApiException( 409, "CARACTERE_PDF_INVALIDO", "Um valor contém caracteres não suportados pela fonte do modelo." );
		}
	}

	private boolean excedeLargura( PDFont fonte, List<String> linhas, float tamanho, float limite ) throws Exception {

		for( String linha : linhas ) if( largura( fonte, linha, tamanho ) > limite ) return true;
		return false;
	}

	private List<String> quebrar( String valor, PDFont fonte, float tamanho, float limite ) throws Exception {

		List<String> linhas = new ArrayList<>();
		for( String paragrafo : valor.replace( "\r\n", "\n" ).replace( '\r', '\n' ).split( "\n", -1 ) ) {
			String atual = "";
			for( String palavra : paragrafo.split( "\\s+" ) ) {
				if( palavra.isEmpty() ) continue;
				String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
				if( largura( fonte, tentativa, tamanho ) <= limite ) { atual = tentativa; continue; }
				if( !atual.isEmpty() ) { linhas.add( atual ); atual = ""; }
				for( int indice = 0; indice < palavra.length(); indice++ ) {
					String proxima = atual + palavra.charAt( indice );
					if( !atual.isEmpty() && largura( fonte, proxima, tamanho ) > limite ) { linhas.add( atual ); atual = ""; }
					atual += palavra.charAt( indice );
				}
			}
			linhas.add( atual );
		}
		return linhas;
	}

	private PDFont fonte( PDDocument documento, JSONObject estilo ) throws Exception {

		if( estilo.optBoolean( "_fonteAssinatura" ) ) {
			try ( InputStream arquivo = FontesAssinatura.abrir( estilo.optString( "_codigoFonteAssinatura", "CAVEAT_BRUSH" ) ) ) {
				return PDType0Font.load( documento, arquivo, true );
			}
		}

		String nome = estilo.optString( "fonte", "HELVETICA" ).toUpperCase( Locale.ROOT );
		boolean negrito = estilo.optBoolean( "negrito" );
		boolean italico = estilo.optBoolean( "italico" );
		Standard14Fonts.FontName tipo = switch( nome ) {
			case "HELVETICA" -> negrito ? italico ? Standard14Fonts.FontName.HELVETICA_BOLD_OBLIQUE : Standard14Fonts.FontName.HELVETICA_BOLD
				: italico ? Standard14Fonts.FontName.HELVETICA_OBLIQUE : Standard14Fonts.FontName.HELVETICA;
			case "TIMES" -> negrito ? italico ? Standard14Fonts.FontName.TIMES_BOLD_ITALIC : Standard14Fonts.FontName.TIMES_BOLD
				: italico ? Standard14Fonts.FontName.TIMES_ITALIC : Standard14Fonts.FontName.TIMES_ROMAN;
			case "COURIER" -> negrito ? italico ? Standard14Fonts.FontName.COURIER_BOLD_OBLIQUE : Standard14Fonts.FontName.COURIER_BOLD
				: italico ? Standard14Fonts.FontName.COURIER_OBLIQUE : Standard14Fonts.FontName.COURIER;
			default -> throw new ArgousFormsApiException( 409, "FONTE_PDF_INVALIDA", "A fonte do modelo não é suportada." );
		};
		return new PDType1Font( tipo );
	}

	private int[] cor( String codigo ) throws ArgousFormsApiException {

		if( !codigo.matches( "#[0-9A-Fa-f]{6}" ) ) throw new ArgousFormsApiException( 409, "COR_PDF_INVALIDA", "A cor de um campo do modelo é inválida." );
		return new int[] { Integer.parseInt( codigo.substring( 1, 3 ), 16 ), Integer.parseInt( codigo.substring( 3, 5 ), 16 ), Integer.parseInt( codigo.substring( 5, 7 ), 16 ) };
	}
}
