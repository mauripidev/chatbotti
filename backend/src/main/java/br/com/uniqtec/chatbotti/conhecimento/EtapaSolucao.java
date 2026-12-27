package br.com.uniqtec.chatbotti.conhecimento;

import jakarta.persistence.*;

@Entity @Table(name="etapas_solucao")
@IdClass(EtapaSolucao.Chave.class)
class EtapaSolucao {
    record Chave(Long problemaId, Integer ordem) implements java.io.Serializable {}
    @Id Long problemaId;
    @Id Integer ordem;
    String instrucao;
    String risco;
    boolean revisado;
}
