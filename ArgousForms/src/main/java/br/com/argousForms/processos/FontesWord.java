package br.com.argousForms.processos;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.documentos.MongoArmazenamento;
import quatro.sql.Conexao;

/** Fontes efetivamente referenciadas pelo Word e fontes da instituição usadas pelo conversor. */
public final class FontesWord {

	private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
	private static final int LIMITE_XML = 16_000_000;

	public String validarFonte( Path arquivo, String nome ) throws Exception {

		String minusculo = nome.toLowerCase( Locale.ROOT );
		if( !minusculo.endsWith( ".ttf" ) && !minusculo.endsWith( ".otf" ) ) throw new ArgousFormsApiException( 400, "FONTE_INVALIDA", "Escolha uma fonte TTF ou OTF." );
		try ( var entrada = Files.newInputStream( arquivo ) ) {
			byte[] cabecalho = entrada.readNBytes( 4 );
			if( cabecalho.length != 4 ) throw new IllegalArgumentException();
			boolean ttf = cabecalho[ 0 ] == 0 && cabecalho[ 1 ] == 1 && cabecalho[ 2 ] == 0 && cabecalho[ 3 ] == 0;
			boolean otf = cabecalho[ 0 ] == 'O' && cabecalho[ 1 ] == 'T' && cabecalho[ 2 ] == 'T' && cabecalho[ 3 ] == 'O';
			if( !( minusculo.endsWith( ".ttf" ) && ttf || minusculo.endsWith( ".otf" ) && otf ) ) throw new IllegalArgumentException();
		}
		try ( var entrada = Files.newInputStream( arquivo ) ) {
			Font fonte = Font.createFont( Font.TRUETYPE_FONT, entrada );
			return fonte.getFamily( Locale.ROOT );
		} catch ( Exception e ) { throw new ArgousFormsApiException( 400, "FONTE_INVALIDA", "O arquivo não contém uma fonte TTF ou OTF válida." ); }
	}

	public List<String> ausentes( byte[] docx, Conexao conexao, MongoArmazenamento mongo ) throws Exception {

		Set<String> disponiveis = new HashSet<>();
		for( String familia : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames( Locale.ROOT ) ) disponiveis.add( chave( familia ) );
		for( UUID id : idsInstituicao( conexao ) ) {
			ByteArrayOutputStream conteudo = new ByteArrayOutputStream();
			mongo.baixar( id, conteudo );
			try ( var entrada = new ByteArrayInputStream( conteudo.toByteArray() ) ) {
				disponiveis.add( chave( Font.createFont( Font.TRUETYPE_FONT, entrada ).getFamily( Locale.ROOT ) ) );
			}
		}
		return usadas( docx ).stream().filter( nome -> !disponiveis.contains( chave( nome ) ) ).sorted( String.CASE_INSENSITIVE_ORDER ).toList();
	}

	public void preparar( Conexao conexao, MongoArmazenamento mongo, Path pasta ) throws Exception {

		Files.createDirectories( pasta );
		int numero = 0;
		String sql = "select r.ID_ARQUIVO_VERSAO, a.CD_CONTENT_TYPE from Cadastro.RECURSOS_INSTITUICAO r join Docs.ARQUIVO_VERSOES v on v.ID_ARQUIVO_VERSAO = r.ID_ARQUIVO_VERSAO join Docs.ARQUIVOS a on a.ID_ARQUIVO = v.ID_ARQUIVO where r.ID_INSTITUICAO = 1 and a.CD_CONTENT_TYPE in ('font/ttf', 'font/otf')";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ); ResultSet linhas = consulta.executeQuery() ) {
			while( linhas.next() ) {
				Path destino = pasta.resolve( "fonte-" + ++numero + ( "font/otf".equals( linhas.getString( 2 ) ) ? ".otf" : ".ttf" ) );
				try ( var saida = Files.newOutputStream( destino ) ) { mongo.baixar( linhas.getObject( 1, UUID.class ), saida ); }
			}
		}
	}

	private List<UUID> idsInstituicao( Conexao conexao ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		String sql = "select r.ID_ARQUIVO_VERSAO from Cadastro.RECURSOS_INSTITUICAO r join Docs.ARQUIVO_VERSOES v on v.ID_ARQUIVO_VERSAO = r.ID_ARQUIVO_VERSAO join Docs.ARQUIVOS a on a.ID_ARQUIVO = v.ID_ARQUIVO where r.ID_INSTITUICAO = 1 and a.CD_CONTENT_TYPE in ('font/ttf', 'font/otf')";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ); ResultSet linhas = consulta.executeQuery() ) {
			while( linhas.next() ) ids.add( linhas.getObject( 1, UUID.class ) );
		}
		return ids;
	}

	private Set<String> usadas( byte[] docx ) throws Exception {

		Map<String, byte[]> partes = new HashMap<>();
		try ( ZipInputStream entrada = new ZipInputStream( new ByteArrayInputStream( docx ) ) ) {
			ZipEntry item;
			while( ( item = entrada.getNextEntry() ) != null ) {
				String nome = item.getName();
				if( !( nome.equals( "word/document.xml" ) || nome.equals( "word/styles.xml" ) || nome.equals( "word/theme/theme1.xml" ) || nome.matches( "word/(header|footer)[0-9]+\\.xml" ) ) ) continue;
				byte[] conteudo = entrada.readNBytes( LIMITE_XML + 1 );
				if( conteudo.length > LIMITE_XML ) throw new ArgousFormsApiException( 400, "DOCX_EXTENSO", "Parte XML do Word excede o limite." );
				partes.put( nome, conteudo );
			}
		}
		Set<String> nomes = new HashSet<>();
		Set<String> estilos = new HashSet<>();
		Map<String, String> tema = new HashMap<>();
		byte[] temaXml = partes.get( "word/theme/theme1.xml" );
		if( temaXml != null ) {
			Document xml = xml( temaXml );
			for( String grupo : List.of( "majorFont", "minorFont" ) ) {
				NodeList grupos = xml.getElementsByTagNameNS( "*", grupo );
				if( grupos.getLength() == 0 ) continue;
				NodeList latin = ( (Element) grupos.item( 0 ) ).getElementsByTagNameNS( "*", "latin" );
				if( latin.getLength() > 0 ) tema.put( grupo.equals( "majorFont" ) ? "major" : "minor", ( (Element) latin.item( 0 ) ).getAttribute( "typeface" ) );
			}
		}
		for( var parte : partes.entrySet() ) {
			if( parte.getKey().equals( "word/styles.xml" ) || parte.getKey().startsWith( "word/theme/" ) ) continue;
			Document xml = xml( parte.getValue() );
			fontes( xml.getDocumentElement(), nomes, tema );
			NodeList referencias = xml.getElementsByTagNameNS( WORD, "pStyle" );
			for( int i = 0; i < referencias.getLength(); i++ ) estilos.add( ( (Element) referencias.item( i ) ).getAttributeNS( WORD, "val" ) );
			referencias = xml.getElementsByTagNameNS( WORD, "rStyle" );
			for( int i = 0; i < referencias.getLength(); i++ ) estilos.add( ( (Element) referencias.item( i ) ).getAttributeNS( WORD, "val" ) );
		}
		byte[] estilosXml = partes.get( "word/styles.xml" );
		if( estilosXml != null ) {
			Document xml = xml( estilosXml );
			NodeList padroes = xml.getElementsByTagNameNS( WORD, "docDefaults" );
			for( int i = 0; i < padroes.getLength(); i++ ) fontes( (Element) padroes.item( i ), nomes, tema );
			Map<String, Element> porId = new HashMap<>();
			NodeList definidos = xml.getElementsByTagNameNS( WORD, "style" );
			for( int i = 0; i < definidos.getLength(); i++ ) {
				Element estilo = (Element) definidos.item( i );
				porId.put( estilo.getAttributeNS( WORD, "styleId" ), estilo );
			}
			for( String id : estilos ) {
				Set<String> visitados = new HashSet<>();
				while( id != null && visitados.add( id ) ) {
					Element estilo = porId.get( id );
					if( estilo == null ) break;
					fontes( estilo, nomes, tema );
					NodeList pais = estilo.getElementsByTagNameNS( WORD, "basedOn" );
					id = pais.getLength() == 0 ? null : ( (Element) pais.item( 0 ) ).getAttributeNS( WORD, "val" );
				}
			}
		}
		nomes.removeIf( String::isBlank );
		return nomes;
	}

	private void fontes( Element raiz, Set<String> nomes, Map<String, String> tema ) {

		NodeList referencias = raiz.getElementsByTagNameNS( WORD, "rFonts" );
		for( int i = 0; i < referencias.getLength(); i++ ) {
			Element fonte = (Element) referencias.item( i );
			for( String atributo : List.of( "ascii", "hAnsi", "cs", "eastAsia" ) ) {
				String nome = fonte.getAttributeNS( WORD, atributo );
				if( !nome.isBlank() ) nomes.add( nome );
			}
			for( String atributo : List.of( "asciiTheme", "hAnsiTheme", "cstheme", "eastAsiaTheme" ) ) {
				String referencia = fonte.getAttributeNS( WORD, atributo );
				String grupo = referencia.startsWith( "major" ) ? "major" : referencia.startsWith( "minor" ) ? "minor" : "";
				String nome = tema.get( grupo );
				if( nome != null && !nome.isBlank() ) nomes.add( nome );
			}
		}
	}

	private Document xml( byte[] conteudo ) throws Exception {

		DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
		fabrica.setNamespaceAware( true );
		fabrica.setFeature( "http://apache.org/xml/features/disallow-doctype-decl", true );
		fabrica.setFeature( XMLConstants.FEATURE_SECURE_PROCESSING, true );
		fabrica.setExpandEntityReferences( false );
		return fabrica.newDocumentBuilder().parse( new ByteArrayInputStream( conteudo ) );
	}

	private String chave( String nome ) { return nome.strip().toLowerCase( Locale.ROOT ).replaceAll( "\\s+", " " ); }
}
