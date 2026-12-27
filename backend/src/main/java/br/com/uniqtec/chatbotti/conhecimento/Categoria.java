package br.com.uniqtec.chatbotti.conhecimento;

import jakarta.persistence.*;

@Entity @Table(name="categorias")
class Categoria {
    @Id Long id;
    String nome;
    @ManyToOne @JoinColumn(name="grupo_id") GrupoCategoria grupo;
}
