package br.com.uniqtec.chatbotti.diagnostico;

import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas;
import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas.Candidato;
import br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya;
import br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;
import static br.com.uniqtec.chatbotti.diagnostico.MotorDiagnostico.Acao.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MotorDiagnosticoTest {
    private final BuscaProblemas busca=mock(BuscaProblemas.class);
    private final ClassificadorLaya laya=mock(ClassificadorLaya.class);
    private final MotorDiagnostico motor=new MotorDiagnostico(busca,laya);
    private final Candidato candidato=new Candidato(150,1,"Impressora offline");

    MotorDiagnosticoTest() {
        when(busca.selecionar("offline")).thenReturn(List.of(candidato));
    }

    @Test void exigeEvidenciaERevisao() {
        when(laya.classificar(anyString(),anyMap())).thenReturn(
            new Resultado(Situacao.CANDIDATO,150L,0.55,0.10),
            new Resultado(Situacao.CANDIDATO,150L,0.80,0.60));
        assertEquals(DETALHAR,motor.analisar("offline").acao());
        when(busca.verificar(150,1)).thenReturn(BuscaProblemas.Estado.TECNICO,
            BuscaProblemas.Estado.ALTERADO,BuscaProblemas.Estado.REVISADO);
        assertEquals(TECNICO,motor.analisar("offline").acao());
        assertEquals(DETALHAR,motor.analisar("offline").acao());
        assertEquals(IDENTIFICADO,motor.analisar("offline").acao());
    }

    @Test void confirmarNaMesmaSessaoUmaVez() {
        when(laya.classificar(anyString(),anyMap())).thenReturn(new Resultado(Situacao.CANDIDATO,150L,0.64,0.42));
        when(busca.verificar(150,1)).thenReturn(BuscaProblemas.Estado.TECNICO);
        var api=new DiagnosticoController(motor,mock(br.com.uniqtec.chatbotti.atendimento.Atendimentos.class));
        var sessao=new MockHttpSession();
        var entrada=new DiagnosticoController.Relato("offline");
        var proposta=api.analisar(entrada,sessao);
        assertEquals(CONFIRMAR,proposta.acao());
        var sim=new DiagnosticoController.Confirmacao(proposta.referencia(),true);
        assertThrows(ResponseStatusException.class,()->api.confirmar(sim,new MockHttpSession()));
        assertEquals(TECNICO,api.confirmar(sim,sessao).acao());
        assertThrows(ResponseStatusException.class,()->api.confirmar(sim,sessao));
        var outra=api.analisar(entrada,sessao);
        assertEquals(DETALHAR,api.confirmar(new DiagnosticoController.Confirmacao(outra.referencia(),false),sessao).acao());
    }

    @Test void semEvidenciaOuFalha() {
        assertEquals(DETALHAR,motor.analisar("ausente").acao());
        verifyNoInteractions(laya);
        for (var estado:List.of(Situacao.OUTRO,Situacao.INDISPONIVEL,Situacao.INVALIDO,Situacao.TRUNCADO)) {
            when(laya.classificar(anyString(),anyMap())).thenReturn(new Resultado(estado,null,null,null));
            assertEquals(TECNICO,motor.analisar("offline").acao());
        }
    }

    @Test void reduzUmaVezSeTruncado() {
        when(busca.selecionar("offline")).thenReturn(List.of(candidato,new Candidato(1,1,"a"),new Candidato(2,1,"b")));
        when(laya.classificar(anyString(),anyMap())).thenAnswer(i->{
            var opcoes=i.getArgument(1,java.util.Map.class);
            return opcoes.size()==3?new Resultado(Situacao.TRUNCADO,null,null,null):
                new Resultado(Situacao.CANDIDATO,150L,0.64,0.42);
        });
        assertEquals(CONFIRMAR,motor.analisar("offline").acao());
        verify(laya,times(2)).classificar(anyString(),anyMap());
    }
}
