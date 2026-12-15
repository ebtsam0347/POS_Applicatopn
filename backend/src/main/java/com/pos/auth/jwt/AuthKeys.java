package com.pos.auth.jwt;

import com.pos.auth.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

/** RS256 key pair, read from PEM files; generated in memory when none are configured (development only). */
@Slf4j
@Component
public class AuthKeys {

    private final RSAPublicKey publicKey;
    private final PrivateKey privateKey;
    private final String keyId;

    public AuthKeys(AuthProperties props, ResourceLoader loader) {
        try {
            String priv = read(loader, props.jwt().privateKeyLocation());
            String pub = read(loader, props.jwt().publicKeyLocation());
            if (priv == null || pub == null) {
                log.warn("No JWT key files configured: generating a temporary key pair. "
                        + "Everyone is signed out on every restart. Set POS_JWT_PRIVATE_KEY_LOCATION and "
                        + "POS_JWT_PUBLIC_KEY_LOCATION in production.");
                KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
                g.initialize(2048);
                KeyPair kp = g.generateKeyPair();
                privateKey = kp.getPrivate();
                publicKey = (RSAPublicKey) kp.getPublic();
            } else {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(decode(priv)));
                publicKey = (RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(decode(pub)));
            }
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded());
            keyId = HexFormat.of().formatHex(digest, 0, 8);
        } catch (Exception e) {
            throw new IllegalStateException("Could not load the JWT signing keys", e);
        }
    }

    public RSAPublicKey publicKey() {
        return publicKey;
    }

    public PrivateKey privateKey() {
        return privateKey;
    }

    public String keyId() {
        return keyId;
    }

    private static String read(ResourceLoader loader, String location) throws Exception {
        if (location == null || location.isBlank()) {
            return null;
        }
        Resource r = loader.getResource(location);
        if (!r.exists()) {
            throw new IllegalStateException("JWT key file not found: " + location);
        }
        return StreamUtils.copyToString(r.getInputStream(), StandardCharsets.UTF_8);
    }

    private static byte[] decode(String pem) {
        String body = pem.replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s+", "");
        return Base64.getDecoder().decode(body);
    }
}
