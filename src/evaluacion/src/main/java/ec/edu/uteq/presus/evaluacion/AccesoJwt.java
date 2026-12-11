package ec.edu.uteq.presus.evaluacion;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
class AccesoJwt implements WebMvcConfigurer, HandlerInterceptor {
    private final JwtParser parser;

    AccesoJwt(@Value("${JWT_SECRET}") String secreto) {
        byte[] clave = secreto.getBytes(StandardCharsets.UTF_8);
        if (clave.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET requiere al menos 32 bytes.");
        }
        parser = Jwts.parser()
                .verifyWith(new SecretKeySpec(clave, "HmacSHA256"))
                .build();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String cabecera = request.getHeader("Authorization");
        if (cabecera == null || !cabecera.regionMatches(true, 0, "Bearer ", 0, 7)
                || cabecera.substring(7).isBlank()) {
            throw new JwtException("Falta el token.");
        }
        var firmado = parser.parseSignedClaims(cabecera.substring(7));
        if (!"HS256".equals(firmado.getHeader().getAlgorithm())) {
            throw new JwtException("Se requiere HS256.");
        }
        Claims datos = firmado.getPayload();
        if (datos.getExpiration() == null || datos.getSubject() == null || datos.getSubject().length() != 36) {
            throw new JwtException("Faltan los datos del docente o la vigencia.");
        }
        try {
            request.setAttribute("docente", UUID.fromString(datos.getSubject()));
        } catch (IllegalArgumentException error) {
            throw new JwtException("Identificador de docente inválido.", error);
        }
        return true;
    }
}
