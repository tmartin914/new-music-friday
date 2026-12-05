package dev.tylermartin.nmf.email;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/** Short transactional emails: a few paragraphs and an optional button. */
@Service
public class NoticeEmails {

	private static final String FONT = "Inter,system-ui,-apple-system,'Segoe UI',Helvetica,Arial,sans-serif";

	private final Mailer mailer;
	private final ITemplateEngine templates;
	private final EmailProperties properties;

	public NoticeEmails(Mailer mailer, ITemplateEngine templates, EmailProperties properties) {
		this.mailer = mailer;
		this.templates = templates;
		this.properties = properties;
	}

	public void send(String to, String subject, List<String> paragraphs, String buttonLabel, String buttonUrl) {
		var context = new Context(Locale.US);
		context.setVariable("font", FONT);
		context.setVariable("subject", subject);
		context.setVariable("paragraphs", paragraphs);
		context.setVariable("buttonLabel", buttonLabel);
		context.setVariable("buttonUrl", buttonUrl);
		String html = templates.process("email/notice", context);
		String text = String.join("\n\n", paragraphs) + (buttonUrl == null ? "" : "\n\n" + buttonLabel + ": " + buttonUrl);
		mailer.send(new Mailer.Message(to, subject, html, text, null));
	}

	public void sendToAdmin(String subject, List<String> paragraphs, String buttonLabel, String buttonUrl) {
		send(properties.adminEmail(), subject, paragraphs, buttonLabel, buttonUrl);
	}

}
