package dev.tylermartin.nmf.email;

import dev.tylermartin.nmf.AppProperties;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Unsubscribe links from emails. GET only shows a confirmation, because mail scanners prefetch links; the POST does
 * the work and also serves RFC 8058 one-click requests from mail clients.
 */
@Hidden
@Controller
@RequestMapping("/unsubscribe")
public class UnsubscribeController {

	private final UserService userService;
	private final AppProperties app;

	public UnsubscribeController(UserService userService, AppProperties app) {
		this.userService = userService;
		this.app = app;
	}

	@GetMapping
	public String confirm(@RequestParam UUID token, Model model) {
		model.addAttribute("webUrl", app.webUrl());
		userService.findByUnsubscribeToken(token).ifPresentOrElse(user -> {
			model.addAttribute("state", user.isUnsubscribed() ? "done" : "confirm");
			model.addAttribute("email", user.getEmail());
			model.addAttribute("token", token);
		}, () -> model.addAttribute("state", "invalid"));
		return "unsubscribe";
	}

	@PostMapping
	public String unsubscribe(@RequestParam UUID token, Model model) {
		model.addAttribute("webUrl", app.webUrl());
		model.addAttribute("state", userService.unsubscribeFromEmails(token) ? "done" : "invalid");
		return "unsubscribe";
	}

}
