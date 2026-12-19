package com.drivehub.notification;

import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration(proxyBeanMethods = false)
class MailConfiguration {
    @Bean
    JavaMailSenderImpl mailSender(Environment env) {
        var sender = new JavaMailSenderImpl();
        boolean test = env.matchesProfiles("test");
        String mode = test ? "MAILPIT" : env.getProperty("MAIL_MODE", "MAILPIT");
        boolean smtp = "SMTP".equalsIgnoreCase(mode);
        if (!smtp && !"MAILPIT".equalsIgnoreCase(mode)) throw invalid();

        String host = test ? "127.0.0.1" : setting(env,"MAIL_HOST","SMTP_HOST",smtp ? "smtp.gmail.com" : "127.0.0.1");
        if (!smtp && !Set.of("localhost","127.0.0.1","::1","mailpit").contains(host)) throw invalid();
        int port;
        try {
            port = test ? env.getProperty("drivehub.test-mail-port",Integer.class,1)
                    : Integer.parseInt(setting(env,"MAIL_PORT","SMTP_PORT",smtp ? "587" : "1025"));
        } catch (NumberFormatException ex) { throw invalid(); }
        if (port < 1 || port > 65535 || host.isBlank()) throw invalid();
        sender.setHost(host);
        sender.setPort(port);
        sender.setDefaultEncoding("UTF-8");
        if (smtp) {
            String username = setting(env,"MAIL_USERNAME","SMTP_USERNAME","");
            String password = setting(env,"MAIL_PASSWORD","SMTP_PASSWORD","");
            if (username.isBlank() || password.isBlank() || env.getProperty("MAIL_FROM","").isBlank()
                    || !"true".equalsIgnoreCase(setting(env,"MAIL_SMTP_AUTH","SMTP_AUTH","true"))
                    || !"true".equalsIgnoreCase(setting(env,"MAIL_STARTTLS_ENABLE","SMTP_TLS","true"))
                    || !"true".equalsIgnoreCase(setting(env,"MAIL_STARTTLS_REQUIRED","SMTP_TLS","true"))) throw invalid();
            sender.setUsername(username);
            sender.setPassword(password);
        }
        var p = sender.getJavaMailProperties();
        p.setProperty("mail.smtp.auth",Boolean.toString(smtp));
        p.setProperty("mail.smtp.starttls.enable",Boolean.toString(smtp));
        p.setProperty("mail.smtp.starttls.required",Boolean.toString(smtp));
        p.setProperty("mail.smtp.ssl.checkserveridentity","true");
        p.setProperty("mail.smtp.connectiontimeout","5000");
        p.setProperty("mail.smtp.timeout","10000");
        p.setProperty("mail.smtp.writetimeout","10000");
        p.setProperty("mail.debug","false");
        return sender;
    }

    private static String setting(Environment env,String name,String legacy,String fallback) {
        String value = env.getProperty(name,"");
        return value.isBlank() ? env.getProperty(legacy,fallback) : value;
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("Check mail mode, host, port and sender. SMTP requires credentials, authentication and mandatory STARTTLS.");
    }
}
