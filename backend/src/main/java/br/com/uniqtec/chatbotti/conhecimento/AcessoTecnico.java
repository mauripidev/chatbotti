package br.com.uniqtec.chatbotti.conhecimento;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
class AcessoTecnico implements WebMvcConfigurer, HandlerInterceptor {
    private final String chave;

    AcessoTecnico(@Value("${chatbotti.admin.token}") String chave) {
        this.chave=chave;
    }

    @Override public void addInterceptors(InterceptorRegistry registro) {
        registro.addInterceptor(this);
    }

    @Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler) {
        if (!(handler instanceof HandlerMethod metodo)
                || !AdministracaoController.class.isAssignableFrom(metodo.getBeanType())) return true;
        res.setHeader("Cache-Control","no-store");
        String recebido=req.getHeader("Authorization");
        if (chave.isBlank() || chave.length()<32) res.setStatus(403);
        else if (recebido==null || !MessageDigest.isEqual(("Bearer "+chave).getBytes(StandardCharsets.UTF_8),
                recebido.getBytes(StandardCharsets.UTF_8))) res.setStatus(401);
        else return true;
        return false;
    }
}
