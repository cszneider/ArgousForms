package br.com.argousForms.protocolos;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import br.com.argousForms.api.ArgousFormsApiException;

/** Lê e preenche as marcas em partes OOXML sem reconstruir a formatação do Word. */
public final class DocxMarcadores {

	private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
	private static final Pattern TEXTO = Pattern.compile( "\\{\\{([A-Za-z][A-Za-z0-9_]*)\\}\\}" );
	private static final Pattern MALA_DIRETA = Pattern.compile( "(?i)\\bMERGEFIELD\\s+(?:\"([^\"]+)\"|([^\\s\\\\]+))" );

	public record Marca( String nome, String tipo, String tipoSugerido, List<String> opcoes ) {}

	public List<Marca> ler( Path arquivo ) throws Exception {

		byte[] bytes = Files.readAllBytes( arquivo );
		validar( bytes );
		Map<String, Marca> marcas = new LinkedHashMap<>();
		percorrer( bytes, ( nome, xml ) -> {
			if( !parteWord( nome ) ) return null;
			Document documento = analisarXml( xml );
			NodeList paragrafos = documento.getElementsByTagNameNS( WORD, "p" );
			for( int i = 0; i < paragrafos.getLength(); i++ ) {
				Element paragrafo = (Element) paragrafos.item( i );
				StringBuilder texto = new StringBuilder();
				StringBuilder instrucoes = new StringBuilder();
				int ultimoTexto = 0;
				NodeList elementos = paragrafo.getElementsByTagNameNS( WORD, "*" );
				for( int j = 0; j < elementos.getLength(); j++ ) {
					Element elemento = (Element) elementos.item( j );
					String tipo = elemento.getLocalName();
					if( "sdt".equals( tipo ) ) {
						Element propriedade = primeiro( elemento, "tag" );
						if( propriedade == null ) propriedade = primeiro( elemento, "alias" );
						if( propriedade != null ) adicionar( marcas, propriedade.getAttributeNS( WORD, "val" ), "C", tipoControle( elemento ), opcoesControle( elemento ) );
					} else if( "fldSimple".equals( tipo ) ) {
						Matcher encontrado = MALA_DIRETA.matcher( elemento.getAttributeNS( WORD, "instr" ) );
						if( encontrado.find() ) adicionar( marcas, encontrado.group( 1 ) == null ? encontrado.group( 2 ) : encontrado.group( 1 ), "M", "S", List.of() );
					} else if( "instrText".equals( tipo ) ) {
						instrucoes.append( elemento.getTextContent() );
						Matcher encontrado = MALA_DIRETA.matcher( instrucoes );
						if( encontrado.find() ) { adicionar( marcas, encontrado.group( 1 ) == null ? encontrado.group( 2 ) : encontrado.group( 1 ), "M", "S", List.of() ); instrucoes.setLength( 0 ); }
					} else if( "t".equals( tipo ) ) {
						texto.append( elemento.getTextContent() );
						Matcher encontrado = TEXTO.matcher( texto );
						while( encontrado.find( ultimoTexto ) ) { adicionar( marcas, encontrado.group( 1 ), "T", "S", List.of() ); ultimoTexto = encontrado.end(); }
					}
				}
			}
			return null;
		} );
		if( marcas.size() > 500 ) throw new ArgousFormsApiException( 400, "MARCAS_DEMAIS", "O Word contém mais de 500 marcas distintas." );
		return new ArrayList<>( marcas.values() );
	}

	public byte[] preencher( byte[] origem, Map<String, String> valores ) throws Exception {

		validar( origem );
		ByteArrayOutputStream destino = new ByteArrayOutputStream();
		try ( ZipInputStream entrada = new ZipInputStream( new ByteArrayInputStream( origem ) ); ZipOutputStream saida = new ZipOutputStream( destino ) ) {
			ZipEntry parte;
			long total = 0;
			while( ( parte = entrada.getNextEntry() ) != null ) {
				if( parte.isDirectory() ) { saida.putNextEntry( new ZipEntry( parte.getName() ) ); saida.closeEntry(); continue; }
				byte[] bytes = lerEntrada( entrada );
				total += bytes.length;
				if( total > 100_000_000 ) throw new ArgousFormsApiException( 400, "DOCX_EXTENSO", "O Word contém dados descompactados demais." );
				if( parteWord( parte.getName() ) ) {
					Document xml = analisarXml( bytes );
					NodeList paragrafos = xml.getElementsByTagNameNS( WORD, "p" );
					for( int i = 0; i < paragrafos.getLength(); i++ ) preencherParagrafo( (Element) paragrafos.item( i ), valores );
					bytes = escreverXml( xml );
				}
				saida.putNextEntry( new ZipEntry( parte.getName() ) );
				saida.write( bytes );
				saida.closeEntry();
			}
		}
		return destino.toByteArray();
	}

	private void preencherParagrafo( Element paragrafo, Map<String, String> valores ) {

		for( Element controle : elementos( paragrafo, "sdt" ) ) {
			Element propriedade = primeiro( controle, "tag" );
			if( propriedade == null ) propriedade = primeiro( controle, "alias" );
			if( propriedade == null ) continue;
			String nome = propriedade.getAttributeNS( WORD, "val" );
			if( !valores.containsKey( nome ) ) continue;
			List<Element> partes = elementos( controle, "t" );
			for( int i = 0; i < partes.size(); i++ ) partes.get( i ).setTextContent( i == 0 ? valores.get( nome ) : "" );
		}
		for( Element simples : elementos( paragrafo, "fldSimple" ) ) {
			Matcher encontrado = MALA_DIRETA.matcher( simples.getAttributeNS( WORD, "instr" ) );
			if( !encontrado.find() ) continue;
			String nome = encontrado.group( 1 ) == null ? encontrado.group( 2 ) : encontrado.group( 1 );
			if( !valores.containsKey( nome ) ) continue;
			List<Element> partes = elementos( simples, "t" );
			for( int i = 0; i < partes.size(); i++ ) partes.get( i ).setTextContent( i == 0 ? valores.get( nome ) : "" );
		}
		StringBuilder instrucao = new StringBuilder();
		String nomeCampo = null;
		boolean resultado = false;
		boolean preenchido = false;
		NodeList filhos = paragrafo.getChildNodes();
		for( int i = 0; i < filhos.getLength(); i++ ) {
			if( !( filhos.item( i ) instanceof Element run ) ) continue;
			Element controle = primeiro( run, "fldChar" );
			if( controle != null ) {
				String estado = controle.getAttributeNS( WORD, "fldCharType" );
				if( "begin".equals( estado ) ) { instrucao.setLength( 0 ); nomeCampo = null; resultado = false; preenchido = false; }
				if( "separate".equals( estado ) ) {
					Matcher encontrado = MALA_DIRETA.matcher( instrucao );
					if( encontrado.find() ) nomeCampo = encontrado.group( 1 ) == null ? encontrado.group( 2 ) : encontrado.group( 1 );
					resultado = true;
				}
				if( "end".equals( estado ) ) { nomeCampo = null; resultado = false; }
			}
			if( !resultado ) for( Element parte : elementos( run, "instrText" ) ) instrucao.append( parte.getTextContent() );
			if( resultado && nomeCampo != null && valores.containsKey( nomeCampo ) ) for( Element parte : elementos( run, "t" ) ) {
				parte.setTextContent( preenchido ? "" : valores.get( nomeCampo ) );
				preenchido = true;
			}
		}
		List<Element> partes = elementos( paragrafo, "t" );
		StringBuilder completo = new StringBuilder();
		for( Element parte : partes ) completo.append( parte.getTextContent() );
		Matcher encontrado = TEXTO.matcher( completo );
		List<int[]> intervalos = new ArrayList<>();
		List<String> substituicoes = new ArrayList<>();
		while( encontrado.find() ) if( valores.containsKey( encontrado.group( 1 ) ) ) {
			intervalos.add( new int[] { encontrado.start(), encontrado.end() } );
			substituicoes.add( valores.get( encontrado.group( 1 ) ) );
		}
		for( int i = intervalos.size() - 1; i >= 0; i-- ) substituir( partes, intervalos.get( i )[ 0 ], intervalos.get( i )[ 1 ], substituicoes.get( i ) );
	}

	private void substituir( List<Element> partes, int inicio, int fim, String valor ) {

		int posicao = 0;
		boolean inserido = false;
		for( Element parte : partes ) {
			String texto = parte.getTextContent();
			int proximo = posicao + texto.length();
			if( proximo > inicio && posicao < fim ) {
				String antes = inicio > posicao ? texto.substring( 0, inicio - posicao ) : "";
				String depois = fim < proximo ? texto.substring( fim - posicao ) : "";
				parte.setTextContent( antes + ( inserido ? "" : valor ) + depois );
				inserido = true;
			}
			posicao = proximo;
		}
	}

	private String tipoControle( Element controle ) {

		if( controle.getElementsByTagNameNS( "*", "checkbox" ).getLength() > 0 ) return "B";
		if( primeiro( controle, "dropDownList" ) != null || primeiro( controle, "comboBox" ) != null ) return "O";
		if( primeiro( controle, "date" ) != null ) return "D";
		return "S";
	}

	private List<String> opcoesControle( Element controle ) {

		List<String> opcoes = new ArrayList<>();
		for( Element item : elementos( controle, "listItem" ) ) {
			String rotulo = item.getAttributeNS( WORD, "displayText" );
			if( rotulo.isBlank() ) rotulo = item.getAttributeNS( WORD, "value" );
			if( !rotulo.isBlank() ) opcoes.add( rotulo );
		}
		return opcoes;
	}

	private void adicionar( Map<String, Marca> marcas, String nome, String tipo, String tipoSugerido, List<String> opcoes ) throws ArgousFormsApiException {

		if( nome == null || nome.isBlank() || nome.length() > 255 ) throw new ArgousFormsApiException( 400, "MARCA_INVALIDA", "O Word contém uma marca sem nome válido." );
		String codigo = nome.strip();
		Marca existente = marcas.putIfAbsent( codigo, new Marca( codigo, tipo, tipoSugerido, List.copyOf( opcoes ) ) );
		if( existente != null && !existente.tipo().equals( tipo ) ) throw new ArgousFormsApiException( 400, "MARCA_AMBIGUA", "A marca " + codigo + " é usada em formatos diferentes no Word." );
	}

	private void validar( byte[] bytes ) throws Exception {

		try ( XWPFDocument ignorado = new XWPFDocument( new ByteArrayInputStream( bytes ) ) ) {
			if( ignorado.getParagraphs().isEmpty() && ignorado.getTables().isEmpty() ) throw new ArgousFormsApiException( 400, "DOCX_VAZIO", "O Word não possui conteúdo." );
		} catch ( ArgousFormsApiException e ) { throw e; }
		catch ( Exception e ) { throw new ArgousFormsApiException( 400, "DOCX_INVALIDO", "O arquivo Word não é um .docx válido." ); }
		percorrer( bytes, ( nome, conteudo ) -> {
			if( !nome.endsWith( ".rels" ) ) return null;
			Document relacoes = analisarXml( conteudo );
			NodeList itens = relacoes.getElementsByTagNameNS( "*", "Relationship" );
			for( int i = 0; i < itens.getLength(); i++ ) {
				Element item = (Element) itens.item( i );
				if( "External".equalsIgnoreCase( item.getAttribute( "TargetMode" ) ) && !item.getAttribute( "Type" ).endsWith( "/hyperlink" ) ) {
					throw new ArgousFormsApiException( 400, "DOCX_VINCULO_EXTERNO", "O Word contém um recurso externo que não pode ser carregado pelo servidor." );
				}
			}
			return null;
		} );
	}

	private boolean parteWord( String nome ) { return nome.matches( "word/(document|header[0-9]+|footer[0-9]+)\\.xml" ); }

	private Document analisarXml( byte[] bytes ) throws Exception {

		DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
		fabrica.setNamespaceAware( true );
		fabrica.setFeature( "http://apache.org/xml/features/disallow-doctype-decl", true );
		fabrica.setFeature( "http://xml.org/sax/features/external-general-entities", false );
		fabrica.setFeature( "http://xml.org/sax/features/external-parameter-entities", false );
		fabrica.setFeature( XMLConstants.FEATURE_SECURE_PROCESSING, true );
		return fabrica.newDocumentBuilder().parse( new ByteArrayInputStream( bytes ) );
	}

	private byte[] escreverXml( Document xml ) throws Exception {

		TransformerFactory fabrica = TransformerFactory.newInstance();
		fabrica.setFeature( XMLConstants.FEATURE_SECURE_PROCESSING, true );
		Transformer transformador = fabrica.newTransformer();
		transformador.setOutputProperty( OutputKeys.ENCODING, "UTF-8" );
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		transformador.transform( new DOMSource( xml ), new StreamResult( saida ) );
		return saida.toByteArray();
	}

	private List<Element> elementos( Element pai, String nome ) {

		List<Element> encontrados = new ArrayList<>();
		NodeList lista = pai.getElementsByTagNameNS( WORD, nome );
		for( int i = 0; i < lista.getLength(); i++ ) encontrados.add( (Element) lista.item( i ) );
		return encontrados;
	}

	private Element primeiro( Element pai, String nome ) {

		NodeList lista = pai.getElementsByTagNameNS( WORD, nome );
		return lista.getLength() == 0 ? null : (Element) lista.item( 0 );
	}

	private interface Parte { Object ler( String nome, byte[] bytes ) throws Exception; }

	private byte[] lerEntrada( InputStream entrada ) throws Exception {

		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		byte[] bloco = new byte[ 8192 ];
		int tamanho;
		while( ( tamanho = entrada.read( bloco ) ) != -1 ) {
			if( saida.size() + tamanho > 32_000_000 ) throw new ArgousFormsApiException( 400, "DOCX_EXTENSO", "Uma parte do Word excede o tamanho permitido." );
			saida.write( bloco, 0, tamanho );
		}
		return saida.toByteArray();
	}

	private void percorrer( byte[] arquivo, Parte consumidor ) throws Exception {

		try ( ZipInputStream entrada = new ZipInputStream( new ByteArrayInputStream( arquivo ) ) ) {
			ZipEntry parte;
			long total = 0;
			while( ( parte = entrada.getNextEntry() ) != null ) {
				if( parte.isDirectory() ) continue;
				byte[] bytes = lerEntrada( entrada );
				total += bytes.length;
				if( total > 100_000_000 ) throw new ArgousFormsApiException( 400, "DOCX_EXTENSO", "O Word contém dados descompactados demais." );
				consumidor.ler( parte.getName(), bytes );
			}
		}
	}
}
