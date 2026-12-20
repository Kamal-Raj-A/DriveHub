package com.drivehub.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mail.*;
import org.springframework.mail.javamail.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

class MailDeliveryTest {
    @Test void smtpCannotBypassQuotaDuringRedisOutage(){
        var transport=mock(JavaMailSender.class);
        var budget=mock(MailQuota.class);
        when(budget.permit(anyString(),nullable(String.class),nullable(Long.class)))
                .thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("fixture"));
        var delivery=new Delivery(mock(ApplicationEventPublisher.class),mock(JdbcTemplate.class),transport,budget,
                "from@example.invalid","DriveHub","https://example.invalid","support@example.invalid","");
        delivery.deliver(new Delivery.Letter("one@example.invalid","Update","Recovery",null,null,""));
        verifyNoInteractions(transport);
    }
    private final MailConfiguration config=new MailConfiguration();

    private MockEnvironment smtp(){
        return new MockEnvironment().withProperty("MAIL_MODE","SMTP")
                .withProperty("MAIL_USERNAME","demo@example.invalid")
                .withProperty("MAIL_PASSWORD",java.util.UUID.randomUUID().toString())
                .withProperty("MAIL_FROM","demo@example.invalid");
    }

    @Test void mandatoryTlsAndCredentialIsolation(){
        var env=smtp();
        var sender=config.mailSender(env);
        assertThat(sender.getHost()).isEqualTo("smtp.gmail.com");
        assertThat(sender.getPort()).isEqualTo(587);
        var props=sender.getJavaMailProperties();
        for(String key:java.util.List.of("auth","starttls.enable","starttls.required","ssl.checkserveridentity"))
            assertThat(props.getProperty("mail.smtp."+key)).isEqualTo("true");
        assertThat(props.containsKey("mail.smtp.ssl.trust")).isFalse();
        for(String key:java.util.List.of("MAIL_SMTP_AUTH","MAIL_STARTTLS_ENABLE","MAIL_STARTTLS_REQUIRED"))
            assertThatThrownBy(()->config.mailSender(smtp().withProperty(key,"false"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->config.mailSender(smtp().withProperty("MAIL_PASSWORD",""))).isInstanceOf(IllegalStateException.class);
        env.setActiveProfiles("test");
        var local=config.mailSender(env);
        assertThat(local.getHost()).isEqualTo("127.0.0.1");
        assertThat(local.getUsername()==null && local.getPassword()==null).isTrue();
        assertThatThrownBy(()->config.mailSender(new MockEnvironment().withProperty("MAIL_HOST","smtp.gmail.com")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test void emptySenderPlaceholderUsesLocalAddressInMailpit() throws Exception {
        var sender=mock(JavaMailSender.class);
        var delivery=new Delivery(mock(ApplicationEventPublisher.class),mock(JdbcTemplate.class),sender,new MailQuota(null,new MockEnvironment()),
                "","DriveHub","http://127.0.0.1:5173","support@example.invalid","");
        delivery.deliver(new Delivery.Letter("demo@example.invalid","Account update","Test",null,null,""));
        var prepared=org.mockito.ArgumentCaptor.forClass(MimeMessagePreparator.class);
        verify(sender).send(prepared.capture());
        var message=new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new Properties()));
        prepared.getValue().prepare(message);
        assertThat(message.getFrom()[0].toString()).contains("noreply@drivehub.invalid");
    }

    @Test void markupAndSensitiveValuesAreIsolated() throws Exception {
        var letter=new Delivery.Letter("demo@example.invalid","Account update","Workshop <b>demo</b>",null,null,"Review");
        var message=new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new Properties()));
        MailTemplates.prepare(letter,"from@example.invalid","DriveHub","support@example.invalid").prepare(message);
        var parts=(jakarta.mail.Multipart)message.getContent();
        assertThat(parts.getCount()).isEqualTo(2);
        assertThat(parts.getBodyPart(1).getContent().toString()).contains("&lt;b&gt;demo").doesNotContain("<b>demo</b>");
        assertThat(letter.toString()).doesNotContain("example.invalid","Workshop");
    }

    @Test void connectionAndAuthenticationFailuresPermitNextRequestWithoutFallback(){
        var transport=mock(JavaMailSender.class);
        doThrow(new MailSendException("connection refused"))
                .doThrow(new MailAuthenticationException("authentication failed")).doNothing()
                .when(transport).send(any(MimeMessagePreparator.class));
        var service=new Delivery(mock(ApplicationEventPublisher.class),mock(JdbcTemplate.class),transport,new MailQuota(null,new MockEnvironment()),
                "from@example.invalid","DriveHub","https://example.invalid","support@example.invalid","one@example.invalid");
        service.deliver(new Delivery.Letter("other@example.invalid","Update","Ignored",null,null,""));
        verifyNoInteractions(transport);
        for(int attempt=0;attempt<3;attempt++)
            service.deliver(new Delivery.Letter("one@example.invalid","Update","Recovery",null,null,""));
        verify(transport,times(3)).send(any(MimeMessagePreparator.class));
    }
}
