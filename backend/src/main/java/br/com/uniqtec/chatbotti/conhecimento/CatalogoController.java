package br.com.uniqtec.chatbotti.conhecimento;

import java.text.Normalizer;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/conhecimento")
class CatalogoController {
    private final ProblemaRepository repo;
    CatalogoController(ProblemaRepository repo){this.repo=repo;}

    @GetMapping
    Catalogo catalogo(@RequestParam(required=false, defaultValue="") String busca,
                      @RequestParam(defaultValue="") String categoria,
                      @RequestParam(defaultValue="") String grupo,
                      @RequestParam(required=false) Boolean revisado) {
        var todos=repo.findAllByOrderByIdOrigemAsc().stream().filter(Problema::ativo).toList();
        var categorias=new TreeMap<String,Long>();
        todos.forEach(p -> categorias.merge(p.getCategoria(),1L,Long::sum));
        String termo=normalizar(busca);
        var itens=todos.stream().filter(p -> categoria.isBlank() || p.getCategoria().equals(categoria))
            .filter(p -> normalizar(p.getDescricao()+" "+p.getCategoria()+" "+p.getIdOrigem()).contains(termo))
            .filter(p -> grupo.isBlank() || grupo.equals(p.grupo()))
            .filter(p -> revisado==null || p.isRevisado()==revisado)
            .map(p -> new Item(p.getIdOrigem(),p.getCategoria(),p.getDescricao(),p.isRevisado(),p.grupo())).toList();
        return new Catalogo(todos.size(),categorias,itens);
    }
    private static String normalizar(String texto) {
        return Normalizer.normalize(texto,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).strip();
    }
    record Item(Long id,String categoria,String problema,boolean revisado,String grupo){}
    record Catalogo(int total,Map<String,Long> categorias,List<Item> itens){}
}
