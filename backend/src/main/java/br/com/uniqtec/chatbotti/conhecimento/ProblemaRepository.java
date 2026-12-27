package br.com.uniqtec.chatbotti.conhecimento;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface ProblemaRepository extends JpaRepository<Problema, Long> {
    List<Problema> findAllByOrderByIdOrigemAsc();
}
