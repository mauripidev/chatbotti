package br.com.uniqtec.chatbotti.diagnostico;

import java.time.Instant;
import java.util.UUID;
import br.com.uniqtec.chatbotti.atendimento.Atendimentos;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas.Candidato;
import br.com.uniqtec.chatbotti.diagnostico.MotorDiagnostico.*;

@RestController
@RequestMapping(value="/api/diagnostico",consumes="application/json")
class DiagnosticoController {
    private static final String PENDENCIA="diagnostico.pendente";
    private final MotorDiagnostico motor;

    private final Atendimentos atendimentos;

    DiagnosticoController(MotorDiagnostico motor,Atendimentos atendimentos) {
        this.motor=motor;
        this.atendimentos=atendimentos;
    }

    record Relato(@NotBlank @Size(max=500) @Pattern(regexp="[^\\x00]*") String relato) {}
    record Confirmacao(@NotNull UUID referencia,@NotNull Boolean confirmado) {}
    record Resposta(Acao acao,String mensagem,Long idOrigem,String problema,UUID referencia,UUID atendimentoId) {}
    private record Pendencia(UUID referencia,Candidato candidato,Instant expira) {}

    @PostMapping
    Resposta analisar(@Valid @RequestBody Relato entrada,HttpSession sessao) {
        synchronized (sessao) {
            sessao.removeAttribute(PENDENCIA);
        }
        var decisao=motor.analisar(entrada.relato().strip());
        if (decisao.acao()!=Acao.CONFIRMAR) return resposta(decisao,null,sessao);
        var ref=UUID.randomUUID();
        synchronized (sessao) {
            sessao.setAttribute(PENDENCIA,new Pendencia(ref,decisao.candidato(),Instant.now().plusSeconds(300)));
        }
        return resposta(decisao,ref,sessao);
    }

    @PostMapping("/confirmacao")
    Resposta confirmar(@Valid @RequestBody Confirmacao entrada,HttpSession sessao) {
        Pendencia atual;
        synchronized (sessao) {
            atual=(Pendencia)sessao.getAttribute(PENDENCIA);
            if (atual==null || !atual.referencia().equals(entrada.referencia()))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            sessao.removeAttribute(PENDENCIA);
        }
        if (!Instant.now().isBefore(atual.expira())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return resposta(entrada.confirmado()?motor.concluir(atual.candidato()):new Decisao(Acao.DETALHAR,null),null,sessao);
    }

    private Resposta resposta(Decisao decisao,UUID referencia,HttpSession sessao) {
        String mensagem=switch(decisao.acao()) {
            case DETALHAR -> "Qual equipamento ou programa apresentou o problema e o que aconteceu? Não informe dados confidenciais.";
            case CONFIRMAR -> "Este problema corresponde ao que aconteceu?";
            case IDENTIFICADO -> "Problema identificado.";
            case TECNICO -> "Procure o atendimento técnico para continuar.";
        };
        boolean tecnico=decisao.acao()==Acao.TECNICO;
        UUID id=tecnico || decisao.acao()==Acao.IDENTIFICADO
            ?atendimentos.abrir(sessao,decisao.candidato(),tecnico):null;
        var c=tecnico?null:decisao.candidato();
        return new Resposta(decisao.acao(),mensagem,c==null?null:c.idOrigem(),c==null?null:c.descricao(),referencia,id);
    }
}
