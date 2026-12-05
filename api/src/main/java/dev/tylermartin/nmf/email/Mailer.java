package dev.tylermartin.nmf.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Service
public class Mailer {

	private final JavaMailSender mailSender;
	private final EmailProperties properties;

	public Mailer(JavaMailSender mailSender, EmailProperties properties) {
		this.mailSender = mailSender;
		this.properties = properties;
	}

	/**
	 * @param unsubscribeUrl when set, adds RFC 8058 one-click unsubscribe headers (Gmail and Yahoo require them for
	 * bulk mail)
	 */
	public record Message(String to, String subject, String html, String text, String unsubscribeUrl) {
	}

	public void send(Message message) {
		MimeMessage mime = mailSender.createMimeMessage();
		try {
			var helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
			helper.setFrom(properties.from(), properties.fromName());
			helper.setTo(message.to());
			helper.setSubject(message.subject());
			helper.setText(message.text(), message.html());
			if (message.unsubscribeUrl() != null) {
				mime.addHeader("List-Unsubscribe", "<" + message.unsubscribeUrl() + ">");
				mime.addHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
			}
		}
		catch (MessagingException | UnsupportedEncodingException e) {
			throw new MailPreparationException("Could not build email to " + message.to(), e);
		}
		mailSender.send(mime);
	}

	public void sendToAdmin(String subject, String text) {
		String html = "<pre style=\"font-family:ui-monospace,monospace;white-space:pre-wrap\">" + HtmlUtils.htmlEscape(text)
				+ "</pre>";
		send(new Message(properties.adminEmail(), subject, html, text, null));
	}

}
