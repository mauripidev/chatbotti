package br.com.uniqtec.chatbotti.conhecimento;

import jakarta.persistence.*;

@Entity @Table(name="grupos_categoria")
class GrupoCategoria {
    @Id Long id;
    String nome;
}
