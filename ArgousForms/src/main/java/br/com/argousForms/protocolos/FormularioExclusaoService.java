package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.model.negocio.processos.FormularioElementoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioNegocio;
import br.com.argousForms.model.negocio.processos.FormularioVariavelNegocio;
import br.com.argousForms.model.persistencia.processos.FormularioElementoLocalizador;
import br.com.argousForms.model.persistencia.processos.FormularioLocalizador;
import br.com.argousForms.model.persistencia.processos.FormularioVariavelLocalizador;
import quatro.sql.Conexao;

/** Exclui a montagem de um formulário sem apagar as variáveis do Protocolo. */
final class FormularioExclusaoService {

	boolean excluirSeOrfao( Conexao conexao, UUID idFormulario ) throws Exception {

		if( idFormulario == null ) return false;
		try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_FORMULARIO from Processos.FORMULARIOS where ID_FORMULARIO = ? for update" ) ) {
			bloqueio.setObject( 1, idFormulario );
			try ( ResultSet linha = bloqueio.executeQuery() ) { if( !linha.next() ) return false; }
		}
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select 1 from Processos.PROTOCOLOS_ETAPAS where ID_FORMULARIO = ? limit 1" ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) return false; }
		}
		for( UUID id : ids( conexao, "select ID_VARIAVEL from Processos.FORMULARIO_VARIAVEIS where ID_FORMULARIO = ?", idFormulario ) ) {
			new FormularioVariavelNegocio( conexao, FormularioVariavelLocalizador.buscaFormularioVariavel( conexao, idFormulario, id ) ).exclui();
		}
		for( UUID id : ids( conexao, "select ID_ELEMENTO from Processos.FORMULARIO_ELEMENTOS where ID_FORMULARIO = ?", idFormulario ) ) {
			new FormularioElementoNegocio( conexao, FormularioElementoLocalizador.buscaFormularioElemento( conexao, id ) ).exclui();
		}
		new FormularioNegocio( conexao, FormularioLocalizador.buscaFormulario( conexao, idFormulario ) ).exclui();
		return true;
	}

	void exigirExclusao( Conexao conexao, UUID idFormulario ) throws Exception {

		if( !excluirSeOrfao( conexao, idFormulario ) ) throw new ArgousFormsApiException( 409, "FORMULARIO_EM_USO", "Em uso numa etapa: exclua a etapa ou troque o formulário dela antes." );
	}

	private List<UUID> ids( Conexao conexao, String sql, UUID idFormulario ) throws Exception {

		List<UUID> ids = new ArrayList<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idFormulario );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) ids.add( linhas.getObject( 1, UUID.class ) ); }
		}
		return ids;
	}
}
