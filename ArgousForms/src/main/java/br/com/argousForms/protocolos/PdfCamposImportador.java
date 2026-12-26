package br.com.argousForms.protocolos;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDChoice;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDRadioButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDTerminalField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.json.JSONArray;

import br.com.argousForms.api.ArgousFormsApiException;

public final class PdfCamposImportador {

	public record Campo( String nome, String tipo, int pagina, BigDecimal x, BigDecimal y, BigDecimal largura, BigDecimal altura, JSONArray opcoes ) {}

	public List<Campo> ler( Path arquivo ) throws Exception {

		List<Campo> campos = new ArrayList<>();
		try ( PDDocument documento = Loader.loadPDF( Files.readAllBytes( arquivo ) ) ) {
			PDAcroForm formulario = documento.getDocumentCatalog().getAcroForm();
			if( formulario == null ) return campos;
			for( PDField campo : formulario.getFieldTree() ) {
				if( !( campo instanceof PDTerminalField terminal ) ) continue;
				String nome = campo.getFullyQualifiedName();
				if( nome == null || nome.isBlank() || nome.length() > 255 ) throw new ArgousFormsApiException( 400, "CAMPO_PDF_INVALIDO", "O PDF contém um campo sem nome válido ou com nome longo demais." );
				String tipo = tipo( campo );
				JSONArray opcoes = opcoes( campo );
				for( PDAnnotationWidget marca : terminal.getWidgets() ) {
					int numeroPagina = pagina( documento, marca );
					if( numeroPagina < 1 ) throw new ArgousFormsApiException( 400, "CAMPO_PDF_INVALIDO", "Não foi possível identificar a página do campo " + nome + "." );
					PDPage pagina = documento.getPage( numeroPagina - 1 );
					if( pagina.getRotation() != 0 ) throw new ArgousFormsApiException( 400, "PAGINA_ROTACIONADA", "O modelo possui campo em página rotacionada." );
					PDRectangle area = pagina.getCropBox();
					PDRectangle retangulo = marca.getRectangle();
					if( retangulo == null || retangulo.getWidth() <= 0 || retangulo.getHeight() <= 0 ) throw new ArgousFormsApiException( 400, "CAMPO_PDF_INVALIDO", "O campo " + nome + " não possui área válida." );
					float x = retangulo.getLowerLeftX() - area.getLowerLeftX();
					float y = area.getUpperRightY() - retangulo.getUpperRightY();
					if( x < 0 || y < 0 || x + retangulo.getWidth() > area.getWidth() + 0.01f || y + retangulo.getHeight() > area.getHeight() + 0.01f ) {
						throw new ArgousFormsApiException( 400, "CAMPO_PDF_INVALIDO", "O campo " + nome + " está fora da área da página." );
					}
					campos.add( new Campo( nome, tipo, numeroPagina, decimal( x ), decimal( y ), decimal( retangulo.getWidth() ), decimal( retangulo.getHeight() ), opcoes ) );
					if( campos.size() > 500 ) throw new ArgousFormsApiException( 400, "CAMPOS_PDF_EXCEDIDOS", "O PDF possui mais de 500 espaços preenchíveis." );
					break;
				}
			}
		} catch ( java.io.IOException e ) {
			throw new ArgousFormsApiException( 400, "PDF_INVALIDO", "O arquivo PDF não pôde ser lido." );
		}
		return campos;
	}

	private int pagina( PDDocument documento, PDAnnotationWidget marca ) throws Exception {

		PDPage pagina = marca.getPage();
		for( int i = 0; i < documento.getNumberOfPages(); i++ ) {
			PDPage atual = documento.getPage( i );
			if( pagina != null && atual.getCOSObject() == pagina.getCOSObject() ) return i + 1;
			for( PDAnnotation anotacao : atual.getAnnotations() ) if( anotacao.getCOSObject() == marca.getCOSObject() ) return i + 1;
		}
		return 0;
	}

	private String tipo( PDField campo ) throws ArgousFormsApiException {

		if( campo instanceof PDTextField ) return "TEXTO";
		if( campo instanceof PDCheckBox ) return "SIM_NAO";
		if( campo instanceof PDChoice || campo instanceof PDRadioButton ) return "LISTA";
		throw new ArgousFormsApiException( 400, "TIPO_CAMPO_PDF_NAO_SUPORTADO", "O PDF contém um tipo de campo ainda não suportado: " + campo.getFullyQualifiedName() + "." );
	}

	private JSONArray opcoes( PDField campo ) {

		JSONArray opcoes = new JSONArray();
		if( campo instanceof PDChoice escolha ) for( String opcao : escolha.getOptionsDisplayValues() ) opcoes.put( opcao );
		if( campo instanceof PDRadioButton radio ) for( String opcao : radio.getOnValues() ) opcoes.put( opcao );
		return opcoes;
	}

	private BigDecimal decimal( float valor ) { return BigDecimal.valueOf( valor ).setScale( 2, java.math.RoundingMode.HALF_UP ); }
}
