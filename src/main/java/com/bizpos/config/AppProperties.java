package com.bizpos.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;

/**
 * Strongly typed application settings (prefix "app" in application.properties).
 */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String businessName = "BizPOS Store";
    private String currency = "RWF";
    private String timezone = "UTC";
    private String jwtSecret;
    private int sessionHours = 8;
    private boolean cookieSecure = false;
    private int bcryptRounds = 10;
    private boolean allowNegativeStock = false;

    @PostConstruct
    void validate() {
        if (jwtSecret == null || jwtSecret.length() < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must be set to a random string of at least 32 characters. See .env.example.");
        }
        try {
            ZoneId.of(timezone);
        } catch (Exception ex) {
            throw new IllegalStateException("APP_TIMEZONE is not a valid timezone name: " + timezone);
        }
        if (sessionHours < 1 || sessionHours > 72) {
            throw new IllegalStateException("SESSION_HOURS must be between 1 and 72.");
        }
        if (bcryptRounds < 10 || bcryptRounds > 12) {
            throw new IllegalStateException("BCRYPT_ROUNDS must be between 10 and 12.");
        }
    }

    public ZoneId zone() {
        return ZoneId.of(timezone);
    }

    public String getBusinessName() {
        return businessName;
    }

    public void setBusinessName(String businessName) {
        this.businessName = businessName;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public int getSessionHours() {
        return sessionHours;
    }

    public void setSessionHours(int sessionHours) {
        this.sessionHours = sessionHours;
    }

    public boolean isCookieSecure() {
        return cookieSecure;
    }

    public void setCookieSecure(boolean cookieSecure) {
        this.cookieSecure = cookieSecure;
    }

    public int getBcryptRounds() {
        return bcryptRounds;
    }

    public void setBcryptRounds(int bcryptRounds) {
        this.bcryptRounds = bcryptRounds;
    }

    public boolean isAllowNegativeStock() {
        return allowNegativeStock;
    }

    public void setAllowNegativeStock(boolean allowNegativeStock) {
        this.allowNegativeStock = allowNegativeStock;
    }
}
