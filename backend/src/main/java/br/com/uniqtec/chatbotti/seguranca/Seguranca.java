package br.com.uniqtec.chatbotti.seguranca;

import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;

@Configuration
class Seguranca {
    @Bean
    PasswordEncoder encoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    UserDetailsService usuarios(JdbcTemplate db) {
        return login -> db.query("select * from usuarios where login=?",(rs,n)->
            User.withUsername(rs.getString("login")).password(rs.getString("senha_hash"))
                .disabled(!rs.getBoolean("ativo"))
                .authorities("ROLE_"+rs.getString("perfil"),"VERSAO_"+rs.getLong("versao")).build(),
            login).stream().findFirst().orElseThrow(()->new UsernameNotFoundException("Conta indisponível"));
    }

    @Bean
    SecurityFilterChain painel(HttpSecurity http,JdbcTemplate db) throws Exception {
        return http.securityMatcher("/api/admin","/api/admin/**")
            .requestCache(c->c.disable())
            .authorizeHttpRequests(r->r
                .requestMatchers(HttpMethod.GET,"/api/admin/sessao").permitAll()
                .requestMatchers(HttpMethod.GET,"/api/admin/atendimentos/**","/api/admin/importacoes/**","/api/admin/relatorios")
                    .hasAnyRole("ADMIN","TECNICO","AUDITOR")
                .requestMatchers(HttpMethod.GET,"/api/admin/problemas/**","/api/admin/categorias")
                    .hasAnyRole("ADMIN","TECNICO")
                .requestMatchers(HttpMethod.PUT,"/api/admin/problemas/*/etapas/*").hasAnyRole("ADMIN","TECNICO")
                .anyRequest().hasRole("ADMIN"))
            .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->res.setStatus(401)))
            .formLogin(f->f.loginProcessingUrl("/api/admin/entrar")
                .successHandler((req,res,auth)->{
                    db.update("insert into eventos_acesso(responsavel,acao,alvo) values(?,'ENTRAR',?)",auth.getName(),auth.getName());
                    res.setStatus(204);
                }).failureHandler((req,res,ex)->res.setStatus(401)))
            .logout(l->l.logoutUrl("/api/admin/sair").invalidateHttpSession(false)
                .logoutSuccessHandler((req,res,auth)->{
                    if (auth!=null) db.update("insert into eventos_acesso(responsavel,acao,alvo) values(?,'SAIR',?)",
                        auth.getName(),auth.getName());
                    res.setStatus(204);
                }))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
                        throws IOException, ServletException {
                    res.setHeader("Cache-Control","no-store");
                    if (req.getUserPrincipal() instanceof org.springframework.security.core.Authentication auth) {
                        boolean vigente=db.query("select versao from usuarios where login=? and ativo",
                            (rs,n)->rs.getLong(1),auth.getName()).stream().anyMatch(v->
                            auth.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("VERSAO_"+v)));
                        if (!vigente) {
                            req.logout();
                            res.setStatus(401);
                            return;
                        }
                    }
                    chain.doFilter(req,res);
                }
            },AuthorizationFilter.class)
            .build();
    }
}
