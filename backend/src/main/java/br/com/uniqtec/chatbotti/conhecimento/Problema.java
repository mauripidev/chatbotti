package br.com.uniqtec.chatbotti.conhecimento;

import jakarta.persistence.*;

@Entity
@Table(name = "problemas")
class Problema {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name="id_origem", nullable=false, unique=true)
    private Long idOrigem;
    @Column(nullable=false, length=150)
    private String categoria;
    @Column(nullable=false, columnDefinition="text")
    private String descricao;
    @Column(name="solucao_original", nullable=false, columnDefinition="text")
    private String solucaoOriginal;
    @Column(nullable=false)
    private boolean revisado;
    private boolean ativo=true;
    private long versao;
    @ManyToOne(optional=false)
    @JoinColumn(name="categoria_id")
    private Categoria classificacao;

    boolean ativo(){return ativo;}
    String grupo(){return classificacao.grupo.nome;}

    protected Problema() {}
    Problema(long origem, String categoria, String descricao, String solucao) {
        this.idOrigem=origem; this.categoria=categoria; this.descricao=descricao;
        this.solucaoOriginal=solucao; this.revisado=false;
    }
    Long getIdOrigem(){return idOrigem;}
    String getCategoria(){return categoria;}
    String getDescricao(){return descricao;}
    String getSolucaoOriginal(){return solucaoOriginal;}
    boolean isRevisado(){return revisado;}
}
