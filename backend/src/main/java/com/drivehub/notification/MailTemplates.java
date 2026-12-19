package com.drivehub.notification;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMultipart;
import org.springframework.mail.javamail.MimeMessagePreparator;
import static org.springframework.web.util.HtmlUtils.htmlEscape;

final class MailTemplates {
    private MailTemplates() {}

    static MimeMessagePreparator prepare(Delivery.Letter letter, String from, String name, String support) {
        return message -> {
            message.setFrom(new InternetAddress(from, name, "UTF-8"));
            var recipient = new InternetAddress(letter.email, true);
            recipient.validate();
            message.setRecipient(jakarta.mail.Message.RecipientType.TO, recipient);
            message.setSubject("DriveHub – " + letter.title, "UTF-8");
            var parts = new MimeMultipart("alternative");
            var plain = new MimeBodyPart();
            plain.setText("DriveHub\n\nHello,\n\n" + letter.message
                    + (letter.code == null ? "" : "\nYour verification code is " + letter.code + ".")
                    + (letter.link == null ? "" : "\n" + letter.link)
                    + "\n\n" + letter.guidance + "\nSupport: " + support, "UTF-8");
            parts.addBodyPart(plain);
            String action = letter.code == null ? "" :
                    "<div style=\"margin:22px 0;padding:18px 4px;background:#eff6ff;text-align:center;color:#144bd4;font:bold 30px monospace;letter-spacing:5px\">"
                    + htmlEscape(letter.code) + "</div>";
            if (letter.link != null) {
                action = "<p style=\"margin:26px 0\"><a style=\"display:inline-block;padding:13px 18px;color:white;background:#154be5;border-radius:8px;text-decoration:none\" href=\""
                        + htmlEscape(letter.link) + "\">" + (letter.link.contains("/reset-password#") ? "Reset password" : "Open DriveHub") + "</a></p>";
            }
            var html = new MimeBodyPart();
            html.setText("""
                <!doctype html><html lang="en"><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
                <body style="margin:0;background:#f1f5fb;font:16px/1.55 Arial,sans-serif;color:#10203c">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0"><tr><td align="center" style="padding:20px 10px">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:540px;background:white;text-align:left">
                <tr><td style="background:#154be5;padding:20px 24px;color:white;font-size:23px;font-weight:bold">DriveHub</td></tr>
                <tr><td style="padding:24px;overflow-wrap:anywhere"><h1 style="font-size:22px;margin:0 0 20px">%s</h1>
                <p>Hello,</p><p>%s</p>%s<p style="color:#415675;font-size:14px">%s</p>
                <p style="border-top:1px solid #dfebf7;padding-top:16px;font-size:14px">DriveHub support · %s</p>
                </td></tr></table></td></tr></table></body></html>
                """.formatted(htmlEscape(letter.title),htmlEscape(letter.message),action,htmlEscape(letter.guidance),htmlEscape(support)),
                    "UTF-8","html");
            parts.addBodyPart(html);
            message.setContent(parts);
        };
    }
}
