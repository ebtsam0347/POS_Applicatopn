package com.pos.auth.jwt;

import com.pos.auth.config.AuthProperties;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JwtConfig {

    @Bean
    JwtParser jwtParser(AuthKeys keys, AuthProperties props) {
        return Jwts.parser()
                .verifyWith(keys.publicKey())
                .requireIssuer(props.jwt().issuer())
                .clockSkewSeconds(30)
                .build();
    }
}
