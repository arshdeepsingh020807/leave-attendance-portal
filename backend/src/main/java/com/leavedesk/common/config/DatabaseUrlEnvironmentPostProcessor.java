package com.leavedesk.common.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * Render (and most PaaS hosts) inject {@code DATABASE_URL=postgresql://user:pass@host:port/db}, which the JDBC
 * driver cannot use directly. This converts it into the {@code JDBC_DATABASE_*} values that application.yml reads,
 * without overriding any value that was set explicitly.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = environment.getProperty("DATABASE_URL");
        if (StringUtils.hasText(url) && !environment.containsProperty("JDBC_DATABASE_URL")) {
            environment.getPropertySources().addLast(new MapPropertySource("databaseUrl", toJdbcProperties(url)));
        }
    }

    static Map<String, Object> toJdbcProperties(String databaseUrl) {
        URI uri = URI.create(databaseUrl.trim());
        if (!"postgres".equals(uri.getScheme()) && !"postgresql".equals(uri.getScheme())) {
            throw new IllegalArgumentException("DATABASE_URL must use the postgres:// or postgresql:// scheme");
        }
        if (uri.getHost() == null || uri.getPath() == null || uri.getPath().length() < 2) {
            throw new IllegalArgumentException("DATABASE_URL must include a host and a database name");
        }
        String jdbcUrl = "jdbc:postgresql://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "")
                + uri.getRawPath() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
        String userInfo = uri.getRawUserInfo();
        if (userInfo == null) {
            return Map.of("JDBC_DATABASE_URL", jdbcUrl);
        }
        int colon = userInfo.indexOf(':');
        String user = colon < 0 ? userInfo : userInfo.substring(0, colon);
        String password = colon < 0 ? "" : userInfo.substring(colon + 1);
        return Map.of("JDBC_DATABASE_URL", jdbcUrl,
                "JDBC_DATABASE_USERNAME", percentDecode(user),
                "JDBC_DATABASE_PASSWORD", percentDecode(password));
    }

    // URLDecoder treats '+' as a space (form encoding); in a URI's user-info '+' is a literal character.
    private static String percentDecode(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
