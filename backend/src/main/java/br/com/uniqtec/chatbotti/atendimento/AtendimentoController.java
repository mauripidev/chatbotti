package br.com.uniqtec.chatbotti.atendimento;

import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import br.com.uniqtec.chatbotti.atendimento.Atendimentos.*;

@RestController
@RequestMapping("/api/atendimentos/{id}")
class AtendimentoController {
    private final Atendimentos atendimentos;

    AtendimentoController(Atendimentos atendimentos) {
        this.atendimentos=atendimentos;
    }

    record Comando(@NotNull @PositiveOrZero Long revisao,@NotNull Acao acao) {}
    record Avaliacao(@NotNull @Digits(integer=1,fraction=0) @Min(1) @Max(5) java.math.BigDecimal nota) {}

    @PostMapping(value="/avaliacao",consumes="application/json")
    ResponseEntity<Retorno> avaliar(@PathVariable UUID id,@Valid @RequestBody Avaliacao avaliacao,HttpSession sessao) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(atendimentos.avaliar(sessao,id,avaliacao.nota().intValueExact()));
    }

    @GetMapping
    ResponseEntity<Retorno> consultar(@PathVariable UUID id,HttpSession sessao) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(atendimentos.consultar(sessao,id));
    }

    @PostMapping(value="/acoes",consumes="application/json")
    ResponseEntity<Retorno> agir(@PathVariable UUID id,@Valid @RequestBody Comando comando,HttpSession sessao) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(atendimentos.agir(sessao,id,comando.revisao(),comando.acao()));
    }
}
